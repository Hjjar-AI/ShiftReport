#!/usr/bin/env python3
"""Explicit, version-preserving hosted Android operations; never a local build shortcut."""

import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from threading import Event, Thread
from time import monotonic, sleep

ROOT = Path(__file__).resolve().parents[2]
ANDROID = ROOT / 'android'
COMPILE_OPERATIONS = {'compile-debug', 'compile-release'}
COMPILE_HEAP_MIB = 4096
OPERATIONS = {
    'compile-debug': [':app:compileDebugSources', ':app:hiltJavaCompileDebug'],
    'compile-release': [':app:compileReleaseSources', ':app:hiltJavaCompileRelease'],
    'jvm': [':app:testDebugUnitTest'],
    'coverage': ['-Pshiftreport.coverage=true', ':app:testDebugUnitTest', ':app:jvmCoverageReport'],
    'all': [':app:compileDebugSources', ':app:hiltJavaCompileDebug',
            ':app:compileReleaseSources', ':app:hiltJavaCompileRelease', ':app:testDebugUnitTest'],
    'lint': ['-I', str(ROOT / '.github/production-lint.init.gradle'), ':app:lintDebug'],
    'debug-apk': [':app:assembleDebug'],
    'debug-update-apk': ['-Pshiftreport.debugUpdate=true', '-Pshiftreport.unsignedDebugUpdate=true',
                         ':app:assembleDebugUpdate'],
    'demo-apk': [':app:assembleDemo'],
    'instrumentation-apk': [':app:assembleDebugAndroidTest'],
    'release-apk': [':app:assembleRelease'],
    'dependencies': ['-I', str(ROOT / '.github/dependency-inventory.init.gradle'), ':app:ciDependencyInventory'],
    'codeql': ['--no-build-cache', '--rerun-tasks', ':app:compileDebugSources', ':app:hiltJavaCompileDebug'],
}


class HostedPreflightError(ValueError):
    """A preflight failure with a message safe for the workflow log."""


def require_hosted():
    if (os.environ.get('GITHUB_ACTIONS') != 'true' or sys.platform != 'linux'
            or os.environ.get('RUNNER_ENVIRONMENT') != 'github-hosted'):
        raise ValueError('Explicit GitHub-hosted Linux job required')
    return Path(os.environ['RUNNER_TEMP']).resolve()


def prepare():
    temporary = require_hosted()
    wrapper = (ANDROID / 'gradle/wrapper/gradle-wrapper.properties').read_text()
    app = (ANDROID / 'app/build.gradle.kts').read_text()
    settings = (ANDROID / 'settings.gradle.kts').read_text()
    properties = (ANDROID / 'gradle.properties').read_text()
    if ('gradle-8.14.8-bin.zip' not in wrapper
            or not re.search(r'^distributionSha256Sum=[0-9a-f]{64}$', wrapper, re.M)
            or not re.search(r'compileSdk\s*=\s*34\b', app)
            or not re.search(r'minSdk\s*=\s*23\b', app)
            or not re.search(r'targetSdk\s*=\s*34\b', app)
            or not re.search(r'buildToolsVersion\s*=\s*"35\.0\.0"', app)
            or 'val roomVersion = "2.7.2"' not in app
            or 'val composeBomVersion = "2025.02.00"' not in app
            or 'ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.21")' not in app
            or 'id("com.android.application") version "8.13.2"' not in settings
            or 'id("org.jetbrains.kotlin.android") version "2.4.21"' not in settings
            or 'id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"' not in settings
            or 'id("com.google.devtools.ksp") version "2.3.14"' not in settings
            or 'id("com.google.dagger.hilt.android") version "2.58"' not in settings
            or 'classpath("com.android.tools:r8:9.1.57")' not in settings
            or not re.search(r'^android\.r8\.optimizedResourceShrinking=true$', properties, re.M)):
        raise ValueError('Review hosted setup after a toolchain pin change')
    mode = subprocess.run(['git', 'ls-files', '-s', '--', 'android/gradlew'], cwd=ROOT,
                          capture_output=True, text=True, check=True).stdout
    if not mode.startswith('100755 ') or not os.access(ANDROID / 'gradlew', os.X_OK):
        raise ValueError('Tracked wrapper must be executable')
    namespace = temporary / 'shiftreport-hosted'
    namespace.mkdir(exist_ok=True)
    with Path(os.environ['GITHUB_ENV']).open('a', encoding='utf-8') as stream:
        stream.write(f'CI_PROJECT_CACHE={namespace / "project-cache"}\n')
        stream.write(f'CI_APP_BUILD={namespace / "build/app"}\n')
        stream.write('ANDROID_SHARED_DISABLE=1\n')
        stream.write('SHIFTREPORT_LIVE_BOOTSTRAP_CONFIG=\n')


def memory_status():
    memory = Path('/proc/meminfo').read_text()
    fields = dict(re.findall(r'^(MemAvailable|SwapFree):\s+(\d+)', memory, re.M))
    return int(fields['MemAvailable']) // 1024, int(fields['SwapFree']) // 1024


def preflight(workers=1, *, compile_only=False):
    require_hosted()
    available, swap_free = memory_status()
    cpus = len(os.sched_getaffinity(0))
    minimum = 4096
    if compile_only:
        minimum = 10240 if workers == 2 else 8192
    print(f'Hosted preflight: {cpus} logical CPUs, {available} MiB RAM available, '
          f'{swap_free} MiB swap free, Gradle worker limit {workers}.', flush=True)
    if available < minimum:
        raise HostedPreflightError(f'{workers} Gradle workers require at least {minimum} MiB available RAM')
    if workers == 2 and cpus < 4:
        raise HostedPreflightError('Two Gradle workers require at least four available logical CPUs')
    for entry in Path('/proc').iterdir():
        if not entry.name.isdecimal():
            continue
        try:
            command = (entry / 'cmdline').read_bytes().replace(b'\0', b' ')
        except FileNotFoundError:
            continue
        except PermissionError as error:
            raise HostedPreflightError('Process visibility is insufficient for build preflight') from error
        if any(marker in command for marker in (
            b'org.gradle.launcher.GradleMain', b'GradleWrapperMain', b'GradleWorkerMain',
            b'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', b'com.intellij.idea.Main',
        )):
            raise HostedPreflightError('Competing build/compiler/IDE observed; defer this operation')
    return cpus, available, swap_free


def base_command(workers=1, verification_scope=None):
    temporary = require_hosted()
    namespace = temporary / 'shiftreport-hosted'
    if verification_scope is not None:
        if not re.fullmatch(r'[a-z][a-z0-9-]{0,40}', verification_scope):
            raise ValueError('Invalid owned verification scope')
        namespace = namespace / 'mutations' / verification_scope
        namespace.mkdir(parents=True, exist_ok=True)
    elif (Path(os.environ['CI_PROJECT_CACHE']).resolve() != namespace / 'project-cache'
            or Path(os.environ['CI_APP_BUILD']).resolve() != namespace / 'build/app'):
        raise ValueError('Unexpected hosted output namespace')
    return [str(ANDROID / 'gradlew'), '--project-cache-dir', str(namespace / 'project-cache'),
            '--no-daemon', '--no-parallel', f'--max-workers={workers}', '--console=plain', '--stacktrace', '--info',
            '-Pshiftreport.autoVersion=false', f'-Pshiftreport.buildRoot={namespace / "build"}',
            f'-Pshiftreport.apkExportDir={namespace / "exports"}',
            '-Pkotlin.compiler.execution.strategy=in-process',
            '-I', str(ROOT / '.github/hosted.init.gradle')]


def provision_wrapper():
    command = base_command()
    preflight()
    subprocess.run([*command, '--version'], cwd=ANDROID, check=True, timeout=300)


def run_compile(command, options, directory, workers, resources):
    cpus, available, swap_free = resources
    stats = dict(gradleHeapMiB=COMPILE_HEAP_MIB, gradleWorkerLimit=workers,
                 runnerLogicalCpus=cpus, startAvailableRamMiB=available,
                 startFreeSwapMiB=swap_free, minimumSampledAvailableRamMiB=available,
                 minimumSampledFreeSwapMiB=swap_free, memorySampleCount=1, samplingInterrupted=False)
    stop = Event()

    def sample_memory():
        while not stop.wait(1):
            try:
                available, swap_free = memory_status()
            except (KeyError, OSError, ValueError):
                stats['samplingInterrupted'] = True
                return
            stats['minimumSampledAvailableRamMiB'] = min(stats['minimumSampledAvailableRamMiB'], available)
            stats['minimumSampledFreeSwapMiB'] = min(stats['minimumSampledFreeSwapMiB'], swap_free)
            stats['memorySampleCount'] += 1

    started = monotonic()
    sampler = Thread(target=sample_memory)
    sampler.start()
    try:
        return subprocess.run(command, **options)
    finally:
        elapsed = monotonic() - started
        stop.set()
        sampler.join()
        stats['gradleElapsedSeconds'] = round(elapsed, 2)
        (directory / 'runner-resources.json').write_text(json.dumps(stats, indent=2) + '\n', encoding='utf-8')
        print(f'Gradle elapsed {elapsed:.2f} s with worker limit {workers}. '
              f'Lowest sampled available runner RAM: {stats["minimumSampledAvailableRamMiB"]} MiB.', flush=True)


def dependency_rate_limited(output):
    sections = re.findall(r'^\* What went wrong:\n(.*?)(?=^\* (?:Try|Exception is)|^={5,}|\Z)',
                          output, re.M | re.S)
    if not sections or re.search(r'^e: |error: |There were failing tests', output, re.M):
        return False
    for section in sections:
        lines = [line for line in section.splitlines() if line.strip()]
        if len(lines) < 2 or not lines[0].startswith('Execution failed for task '):
            return False
        causes = [re.fullmatch(r'( *)> (.+)', line) for line in lines[1:]]
        if any(cause is None for cause in causes) or causes[0][1]:
            return False
        for index, cause in enumerate(causes):
            indent, message = cause.groups()
            if not indent and not message.startswith('Could not resolve '):
                return False
            has_child = index + 1 < len(causes) and len(causes[index + 1][1]) > len(indent)
            if not has_child and 'Received status code 429 from server:' not in message:
                return False
    return True


def run(operation):
    compile_only = operation in COMPILE_OPERATIONS
    requested_workers = os.environ.get('CI_COMPILE_WORKERS', '1')
    if requested_workers not in ('1', '2') or (requested_workers == '2' and not compile_only):
        raise HostedPreflightError('Select 1 worker, or 2 workers with compile-debug or compile-release')
    workers = int(requested_workers)
    command = base_command(workers)
    demo_mode = os.environ.get('CI_DEMO_MINIFICATION', 'enabled')
    if demo_mode not in ('enabled', 'disabled'):
        raise ValueError('Unknown Demo minification mode')
    if operation == 'demo-apk' and demo_mode == 'disabled':
        command.append('-Pshiftreport.demoUnminified=true')
    if compile_only:
        command.append(f'-Dorg.gradle.jvmargs=-Xmx{COMPILE_HEAP_MIB}m -Dfile.encoding=UTF-8')
    command.extend(['--no-configuration-cache', *OPERATIONS[operation]])
    directory = ROOT / 'ci-output' / operation
    directory.mkdir(parents=True, exist_ok=True)
    version = ANDROID / 'gradle/app-version.properties'
    before = version.read_bytes()
    build = Path(os.environ['CI_APP_BUILD'])
    environment = {key: value for key, value in os.environ.items()
                   if not key.startswith(('SHIFTREPORT_SIGN_', 'SHIFTREPORT_LIVE_'))}
    deadline = monotonic() + (2100 if compile_only else 3000)
    attempt_limit = 3 if compile_only else 1
    log = directory / 'gradle.log'
    try:
        for attempt in range(1, attempt_limit + 1):
            resources = preflight(workers, compile_only=compile_only)
            if version.read_bytes() != before:
                raise ValueError('Stored version changed before Gradle')
            remaining = deadline - monotonic()
            if remaining <= 0:
                raise HostedPreflightError('Gradle time budget elapsed before the next attempt')
            with log.open('w', encoding='utf-8') as stream:
                options = dict(cwd=ANDROID, env=environment, stdout=stream,
                               stderr=subprocess.STDOUT, timeout=remaining)
                if compile_only:
                    result = run_compile(command, options, directory, workers, resources)
                else:
                    result = subprocess.run(command, **options)
            if version.read_bytes() != before:
                raise ValueError('Stored version changed unexpectedly; preserve evidence and investigate')
            delay = 120 * attempt
            if (result.returncode <= 0 or attempt == attempt_limit or monotonic() + delay >= deadline
                    or not dependency_rate_limited(log.read_text(encoding='utf-8', errors='replace'))):
                break
            log.rename(directory / f'gradle.attempt-{attempt}.log')
            (directory / 'runner-resources.json').rename(directory / f'runner-resources.attempt-{attempt}.json')
            print(f'Dependency HTTP 429; attempt {attempt + 1}/{attempt_limit} starts in {delay} s.', flush=True)
            sleep(delay)
    finally:
        for name in ('reports', 'test-results'):
            if name == 'test-results' and operation not in ('jvm', 'all', 'coverage'):
                continue
            if (build / name).is_dir():
                shutil.copytree(build / name, directory / name, dirs_exist_ok=True)
        if version.read_bytes() != before:
            raise ValueError('Stored version changed unexpectedly; preserve evidence and investigate')
    if result.returncode:
        print(f'Operation {operation} failed; see retained gradle.log.', file=sys.stderr)
        return result.returncode
    if operation in ('jvm', 'all', 'coverage'):
        import xml.etree.ElementTree as ET
        results = sorted((build / 'test-results/testDebugUnitTest').glob('TEST-*.xml'))
        if not results or sum(int(ET.parse(path).getroot().get('tests', '0')) for path in results) == 0:
            raise ValueError('Missing/empty JVM results; no pass claimed')
    if operation == 'coverage':
        import xml.etree.ElementTree as ET
        report = build / 'reports/jacoco/jvmCoverageReport/jvmCoverageReport.xml'
        if not report.is_file():
            raise ValueError('Coverage report missing')
        tree = ET.parse(report).getroot()
        counters = {node.get('type'): dict(missed=int(node.get('missed')), covered=int(node.get('covered')))
                    for node in tree.findall('counter') if node.get('type') in ('LINE', 'BRANCH')}
        if not {'LINE', 'BRANCH'} <= counters.keys() or not all(sum(c.values()) for c in counters.values()):
            raise ValueError('Empty line/branch coverage report')
        (directory / 'coverage-summary.json').write_text(json.dumps(dict(
            source=os.environ['GITHUB_SHA'], scope='JVM-exercised production code; not device coverage',
            policy='measurement only; no percentage threshold', counters=counters,
            generatedExclusions=['R', 'BuildConfig', 'Hilt/Dagger/Room generated', 'serialization generated']), indent=2) + '\n')
    if operation in ('debug-apk', 'debug-update-apk', 'demo-apk', 'release-apk', 'instrumentation-apk'):
        variant = 'debugUpdate' if operation == 'debug-update-apk' else operation.removesuffix('-apk')
        location = 'outputs/apk/androidTest/debug' if operation == 'instrumentation-apk' else f'outputs/apk/{variant}'
        packages = sorted((build / location).glob('*.apk'))
        if len(packages) != 1:
            raise ValueError('Expected exactly one fresh universal APK')
        package = packages[0]
        if variant == 'release':
            subprocess.run([sys.executable, str(ROOT / '.github/scripts/inspect-release.py'), str(package)], cwd=ROOT, check=True)
        shutil.copy2(package, directory / package.name)
        checksum = hashlib.sha256(package.read_bytes()).hexdigest()
        (directory / 'SHA256SUMS.txt').write_text(f'{checksum}  {package.name}\n')
        (directory / 'build-info.json').write_text(json.dumps(dict(
            operation=operation, sourceCommit=os.environ['GITHUB_SHA'], run=os.environ['GITHUB_RUN_ID'],
            attempt=os.environ['GITHUB_RUN_ATTEMPT'], apk=package.name, sha256=checksum,
            versionProperties=before.decode().strip(),
            demoMinified=demo_mode == 'enabled' if variant == 'demo' else None), indent=2) + '\n')
        mapping = build / f'outputs/mapping/{variant}'
        if variant == 'demo' and demo_mode == 'enabled' and not (mapping / 'mapping.txt').is_file():
            raise ValueError('Minified Demo mapping is required for crash diagnosis')
        if variant in ('release', 'debugUpdate', 'demo') and mapping.is_dir():
            shutil.copytree(mapping, directory / 'mapping', dirs_exist_ok=True)
    text = (f'## {operation}\n\nGradle completed; stored version unchanged.\n\n'
            'Results establish this selected operation only; no physical device, production signing, publication or live Telegram acceptance.\n')
    if operation in ('debug-apk', 'demo-apk'):
        text += 'Preview uses an ephemeral runner signer and cannot update an existing differently signed installation.\n'
    if operation == 'release-apk':
        text += 'Unsigned release inspection artifact; not a production distribution.\n'
    if operation == 'debug-update-apk':
        text += 'Unsigned optimized APK for the isolated debug signing job.\n'
    (directory / 'result.md').write_text(text)
    with Path(os.environ['GITHUB_STEP_SUMMARY']).open('a') as stream:
        stream.write(text)
    return 0


if __name__ == '__main__':
    try:
        selected = sys.argv[1]
        if selected == 'prepare':
            prepare()
        elif selected == 'provision-wrapper':
            provision_wrapper()
        elif selected in OPERATIONS:
            sys.exit(run(selected))
        else:
            raise ValueError('Unknown hosted operation')
    except HostedPreflightError as error:
        sys.exit(f'Hosted preflight stopped: {error}.')
    except Exception:
        sys.exit('Hosted operation incomplete; see scoped diagnostics. No pass claimed.')

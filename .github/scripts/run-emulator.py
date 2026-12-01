"""Run separately selected visual capture/offline instrumentation on an owned AVD."""

import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / 'ci-output/instrumentation'


def load_capture():
    spec = importlib.util.spec_from_file_location('capture', ROOT / '.github/scripts/capture-emulator.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def record_instrumentation(stdout, stderr, expected, transcript):
    current = {}
    outcomes = {}
    valid = True
    finished = False
    for label, output in (('stdout', stdout), ('stderr', stderr)):
        transcript.write(f'{label}: {len(output)} bytes\n')
        for line in output.decode('utf-8', errors='replace').splitlines():
            if line.startswith('INSTRUMENTATION_STATUS: '):
                key, sep, value = line.removeprefix('INSTRUMENTATION_STATUS: ').partition('=')
                if sep and key in ('class', 'test'):
                    current[key] = value
            elif re.fullmatch(r'\s*at com\.hos\.rushdpatients\.[A-Za-z0-9_.$]+\([A-Za-z0-9_]+\.kt:\d+\)', line):
                # Repository frame locations diagnose assertions without copying
                # arbitrary exception messages, UI trees, credentials or fixture keys.
                transcript.write(line.strip() + '\n')
            elif match := re.fullmatch(r'INSTRUMENTATION_STATUS_CODE: (-?\d{1,4})', line):
                code = int(match[1])
                case = (current.get('class'), current.get('test'))
                if case in expected:
                    transcript.write(f'{case[0]}#{case[1]} status={code}\n')
                if code in (0, -1, -2, -3, -4) and all(case):
                    if case in outcomes or case not in expected:
                        valid = False
                    else:
                        outcomes[case] = code
                current = {}
            elif line == 'INSTRUMENTATION_CODE: -1':
                transcript.write(line + '\n')
                finished = True
            elif line.startswith('INSTRUMENTATION_FAILED'):
                transcript.write('INSTRUMENTATION_FAILED (details withheld)\n')
                valid = False
            elif line.startswith('INSTRUMENTATION_RESULT: shortMsg='):
                # Preserve only known runner outcomes; never copy arbitrary test
                # messages/stack payloads containing credentials or dummy keys.
                message = line.partition('shortMsg=')[2]
                reason = message if message in ('Process crashed.', 'Process crashed',
                                                'Test run failed to complete') else 'details withheld'
                transcript.write('INSTRUMENTATION_RESULT: shortMsg=' + reason + '\n')
                valid = False
            elif line.startswith('INSTRUMENTATION_CODE: '):
                code = line.partition(': ')[2]
                if re.fullmatch(r'-?\d{1,4}', code):
                    transcript.write('INSTRUMENTATION_CODE: ' + code + '\n')
                valid = False
        current = {}
    return outcomes, valid and finished


def run_instrumentation(capture, selection, target, report):
    legacy = report['api'] == '23'
    cases = [(cls, method) for cls, methods in selection.items() for method in methods]
    # A fresh process per API 23 method avoids the incomplete multi-method
    # crypto batch and the old shell-service command limit. Keep every selected
    # method and require its terminal result; never retry away a failed case.
    batches = [[case] for case in cases] if legacy else [cases]
    report['batches'] = []
    outcomes = {}
    deadline = time.monotonic() + 1800
    with (OUTPUT / 'instrumentation.txt').open('w', encoding='utf-8') as transcript:
        for number, batch in enumerate(batches, 1):
            command = ['am', 'instrument', '-w', '-r', '-e', 'class',
                       ','.join(f'{cls}#{method}' for cls, method in batch), target]
            if legacy and len(' '.join(command).encode('ascii')) > 768:
                raise capture.EvidenceError('API 23 instrumentation selector exceeds the reviewed command budget')
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                raise capture.EvidenceError('Instrumentation time budget exhausted before the next batch')
            transcript.write(f'Batch {number}/{len(batches)}, selected={len(batch)}\n')
            transcript.flush()
            timed_out = False
            try:
                result = capture.adb('shell', *command, check=False,
                                     timeout=min(240, remaining) if legacy else remaining)
                stdout, stderr, exit_code = result.stdout, result.stderr, result.returncode
            except subprocess.TimeoutExpired as error:
                stdout, stderr, exit_code = error.stdout or b'', error.stderr or b'', None
                timed_out = True
            found, finished = record_instrumentation(stdout, stderr, set(batch), transcript)
            outcomes.update(found)
            report['results'] = [dict(className=cls, method=method, status=code)
                                 for (cls, method), code in sorted(outcomes.items())]
            complete = not timed_out and exit_code == 0 and finished and found.keys() == set(batch)
            report['batches'].append(dict(number=number, selected=len(batch), observed=len(found),
                                          timedOut=timed_out, completed=complete, exitCode=exit_code))
            if timed_out:
                raise capture.EvidenceError(f'Instrumentation batch {number} timed out; partial results retained')
            if not complete:
                raise capture.EvidenceError(f'Instrumentation batch {number} failed or returned incomplete results')
    if any(code != 0 for code in outcomes.values()):
        raise capture.EvidenceError('Instrumentation reported failed or skipped cases')


def instrument(capture):
    OUTPUT.mkdir(parents=True, exist_ok=True)
    selection = json.loads((ROOT / '.github/instrumentation-selection.json').read_text())
    allowed = {
        'com.hos.rushdpatients.config.ProjectDataCipherTest',
        'com.hos.rushdpatients.config.ProjectProvisioningManagerTest',
        'com.hos.rushdpatients.data.db.EncryptedDatabasePersistenceTest',
        'com.hos.rushdpatients.domain.auth.PasswordHasherTest',
        'com.hos.rushdpatients.ui.demo.DemoWorkspaceInteractionTest',
        'com.hos.rushdpatients.ui.demo.DemoWorkflowDeviceTest',
        'com.hos.rushdpatients.util.Pbkdf2CompatibilityTest',
        'com.hos.rushdpatients.ui.report.ReportSelectionInteractionTest',
        'com.hos.rushdpatients.pdf.PdfRenderingTest',
        'com.hos.rushdpatients.pdf.PdfTextWrappingTest',
        'com.hos.rushdpatients.pdf.A5FooterNavigationTest',
        'com.hos.rushdpatients.ui.ward.PatientCardActionsTest',
        'com.hos.rushdpatients.ui.ward.PatientCardExpansionTest',
        'com.hos.rushdpatients.ui.ward.ProductionAdaptiveScreensTest',
        'com.hos.rushdpatients.ui.ward.WardPresentationRegressionTest',
        'com.hos.rushdpatients.ui.components.ReportSendConfirmationTest',
        'com.hos.rushdpatients.ui.ProductionNavigationJourneyTest',
    }
    if not isinstance(selection, dict) or set(selection) != allowed:
        raise capture.EvidenceError('Only the reviewed offline instrumentation classes are selectable')
    if any(not isinstance(methods, list) or not methods or len(set(methods)) != len(methods)
           or any(not isinstance(method, str) or not re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]*', method)
                  for method in methods) for methods in selection.values()):
        raise capture.EvidenceError('A nonempty explicit method inventory is required')
    expected = {(cls, method) for cls, methods in selection.items() for method in methods}
    requested = os.environ.get('CI_INSTRUMENTATION_CASES', '').strip()
    if requested:
        cases = requested.split(',')
        selected = {tuple(case.split('#')) for case in cases}
        if len(selected) != len(cases) or not selected <= expected:
            raise capture.EvidenceError('Requested cases must be distinct reviewed offline methods')
        selection = {cls: [method for method in methods if (cls, method) in selected]
                     for cls, methods in selection.items()}
        selection = {cls: methods for cls, methods in selection.items() if methods}
        expected = selected
    tools = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0'
    analyzer = Path(os.environ['ANDROID_HOME']) / 'cmdline-tools/latest/bin/apkanalyzer'
    installed = {}
    report = dict(source=os.environ['GITHUB_SHA'], run=os.environ['GITHUB_RUN_ID'],
                  attempt=os.environ['GITHUB_RUN_ATTEMPT'], api=os.environ['CI_EXPECTED_API'],
                  expected=len(expected), results=[], cleanupErrors=[], phase='owned AVD verification')
    ownership_verified = False
    started = None
    try:
        capture.owned_device()
        ownership_verified = True
        report['phase'] = 'verify APK inputs and instrumentation manifest'
        application = [capture.verified_build_apk('debug')]
        tests = [capture.verified_build_apk('instrumentation')]
        manifest = subprocess.run([str(analyzer), 'manifest', 'print', str(tests[0])],
                                  capture_output=True, text=True, check=True, timeout=60).stdout
        tree = ET.fromstring(manifest)
        ns = '{http://schemas.android.com/apk/res/android}'
        runner = tree.find('instrumentation')
        test_package = tree.get('package')
        if (test_package != capture.PACKAGE + '.test' or runner is None
                or runner.get(ns + 'targetPackage') != capture.PACKAGE
                or runner.get(ns + 'name') != 'androidx.test.runner.AndroidJUnitRunner'):
            raise capture.EvidenceError('Unexpected instrumentation identity/target/runner')
        certificates = []
        report['artifacts'] = []
        for apk, package in ((application[0], capture.PACKAGE), (tests[0], test_package)):
            if apk.is_symlink():
                raise capture.EvidenceError('APK symlink refused')
            manifest_sum = (apk.parent / 'SHA256SUMS.txt').read_text().splitlines()
            digest = hashlib.sha256(apk.read_bytes()).hexdigest()
            if manifest_sum != [f'{digest}  {apk.name}']:
                raise capture.EvidenceError('Build checksum mismatch')
            badging = subprocess.run([str(tools / 'aapt'), 'dump', 'badging', str(apk)],
                                     capture_output=True, text=True, check=True, timeout=30).stdout
            if not badging.startswith(f"package: name='{package}' "):
                raise capture.EvidenceError('Unexpected APK identity')
            inspection = subprocess.run([str(tools / 'apksigner'), 'verify', '--print-certs', str(apk)],
                                        capture_output=True, text=True, check=True, timeout=30).stdout
            fingerprints = re.findall(r'certificate SHA-256 digest: ([a-fA-F0-9]+)', inspection)
            if len(fingerprints) != 1:
                raise capture.EvidenceError('Ambiguous APK signer')
            certificates.append(fingerprints)
            report['artifacts'].append(dict(package=package, sha256=digest, certificate=fingerprints[0]))
        if certificates[0] != certificates[1]:
            raise capture.EvidenceError('App/instrumentation signer mismatch')
        for apk, package in ((application[0], capture.PACKAGE), (tests[0], test_package)):
            probe = capture.adb('shell', 'pm', 'path', package, check=False)
            if probe.returncode not in (0, 1) or probe.stdout.strip() or probe.stderr.strip():
                raise capture.EvidenceError('Existing package or ambiguous probe; refusing replacement')
            started = package
            report['phase'] = 'install verified APK: ' + package
            capture.adb('install', '-t', str(apk), timeout=90)
            report['phase'] = 'inspect installed package identity: ' + package
            installed[package] = capture.identity(package)
            report['phase'] = 'read installed APK path: ' + package
            path = capture.adb('shell', 'pm', 'path', package).stdout.decode().strip()
            if not path.startswith('package:/data/app/') or '\n' in path:
                raise capture.EvidenceError('Unexpected installed APK path')
            copy = Path(os.environ['RUNNER_TEMP']) / (package + '.installed.apk')
            report['phase'] = 'verify installed APK bytes: ' + package
            capture.adb('pull', path.removeprefix('package:'), str(copy))
            if hashlib.sha256(copy.read_bytes()).digest() != hashlib.sha256(apk.read_bytes()).digest():
                raise capture.EvidenceError('Installed APK bytes differ')
            started = None
        report['phase'] = 'disable network radios'
        capture.disable_network_radios(report)
        report['phase'] = 'set normal font configuration'
        capture.set_font_scale('1.0', report)
        report['phase'] = 'instrumentation'
        # No UiAutomator process competes with this instrumentation invocation.
        run_instrumentation(capture, selection, test_package + '/' + runner.get(ns + 'name'), report)
    except Exception as error:
        report['failure'] = capture.failure_reason(error)
        # Screenshot/logcat do not use UiAutomator while instrumentation may still be active.
        if ownership_verified:
            try:
                (OUTPUT / 'failure.png').write_bytes(capture.adb('exec-out', 'screencap', '-p').stdout)
                (OUTPUT / 'failure-logcat.txt').write_bytes(capture.adb('logcat', '-d', '-t', '1000', check=False).stdout)
            except Exception:
                report['cleanupErrors'].append('Failure capture unavailable')
        raise
    finally:
        if started:
            report['cleanupErrors'].append('Ambiguous install outcome; unowned uninstall refused')
        for package, installation in reversed(list(installed.items())):
            try:
                capture.owned_device()
                if capture.identity(package) != installation:
                    raise capture.EvidenceError('Install identity changed')
                capture.adb('shell', 'am', 'force-stop', package)
                capture.adb('uninstall', package)
                if capture.adb('shell', 'pm', 'path', package, check=False).stdout.strip():
                    raise capture.EvidenceError('Owned package absence unconfirmed')
            except Exception:
                report['cleanupErrors'].append('Owned package cleanup unconfirmed: ' + package)
        (OUTPUT / 'results.json').write_text(json.dumps(report, indent=2) + '\n')
        passed = sum(case['status'] == 0 for case in report['results'])
        failed = sum(case['status'] in (-1, -2) for case in report['results'])
        skipped = sum(case['status'] in (-3, -4) for case in report['results'])
        text = (f'## Offline instrumentation\n\nAPI {report["api"]}; expected {len(expected)}; '
                f'observed {len(report["results"])}; passed {passed}; failed {failed}; skipped {skipped}; '
                f'unobserved {len(expected) - len(report["results"])}.\n'
                f'Last phase: {report["phase"]}. Failure: {report.get("failure", "none")}. '
                f'Cleanup limitations: {len(report["cleanupErrors"])}.\n'
                'No live Telegram, physical device or human acceptance.\n')
        (OUTPUT / 'results.md').write_text(text)
        with Path(os.environ['GITHUB_STEP_SUMMARY']).open('a') as stream:
            stream.write(text)
    if report['cleanupErrors']:
        raise capture.EvidenceError('Instrumentation cleanup incomplete')


def main(capture):
    mode = os.environ['CI_EMULATOR_OPERATION']
    if mode not in ('capture', 'instrumentation', 'both'):
        raise capture.EvidenceError('Unknown emulator operation')
    failures = []
    reasons = {}
    if mode in ('capture', 'both'):
        for kind in ('debug', 'demo'):
            phase = kind + '-capture'
            try:
                capture.main(kind)
            except Exception as error:
                failures.append(phase)
                reasons[phase] = capture.failure_reason(error)
    if mode in ('instrumentation', 'both'):
        try:
            instrument(capture)
        except Exception as error:
            failures.append('instrumentation')
            reasons['instrumentation'] = capture.failure_reason(error)
    capture.OUTPUT.mkdir(parents=True, exist_ok=True)
    (capture.OUTPUT / 'phase-errors.json').write_text(json.dumps(reasons, indent=2) + '\n')
    if failures:
        raise capture.EvidenceError('Incomplete selected phases: ' + ', '.join(failures))


if __name__ == '__main__':
    capture = None
    try:
        capture = load_capture()
        if sys.argv[1:] == ['verify-inputs']:
            mode = os.environ['CI_EMULATOR_OPERATION']
            if mode not in ('capture', 'instrumentation', 'both'):
                raise ValueError('Unknown emulator input selection')
            kinds = ['debug']
            if mode != 'instrumentation':
                kinds.append('demo')
            if mode != 'capture':
                kinds.append('instrumentation')
            report = dict(phase='APK input provenance', selected=kinds, verified=[],
                          sourceCommit=os.environ['GITHUB_SHA'], run=os.environ['GITHUB_RUN_ID'],
                          attempt=os.environ['GITHUB_RUN_ATTEMPT'])
            try:
                for kind in kinds:
                    capture.verified_build_apk(kind)
                    report['verified'].append(kind)
            except Exception as error:
                report['failure'] = capture.failure_reason(error)
                raise
            finally:
                capture.OUTPUT.mkdir(parents=True, exist_ok=True)
                (capture.OUTPUT / 'input-provenance.json').write_text(json.dumps(report, indent=2) + '\n')
                text = (f'## APK input provenance\n\nSelected {len(kinds)}; verified {len(report["verified"])}. '
                        f'Failure: {report.get("failure", "none")}.\n')
                (capture.OUTPUT / 'input-provenance.md').write_text(text)
                with Path(os.environ['GITHUB_STEP_SUMMARY']).open('a') as summary:
                    summary.write(text)
            print('Source/run/attempt/version/checksum provenance verified for selected APK inputs.')
        elif sys.argv[1:]:
            raise ValueError('Unknown emulator operation arguments')
        else:
            main(capture)
    except Exception as error:
        reason = capture.failure_reason(error) if capture else type(error).__name__ + ': details withheld'
        sys.exit('Emulator operation incomplete: ' + reason + '. Inspect retained phase evidence; no pass claimed.')

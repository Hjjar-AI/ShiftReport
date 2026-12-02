"""Source-only checks of manual hosted workflow safeguards; no workflow execution."""

from pathlib import Path
import re
import sys

from ci_yaml import load_yaml

ROOT = Path(__file__).resolve().parents[2]
PIN = re.compile(r'[\w.-]+/[\w.-]+(?:/[\w./-]+)?@[0-9a-f]{40}')
PUBLIC = '${{ github.event.repository.private == false }}'
CONFIRMED = "${{ inputs.confirm && github.event.repository.private == false && github.ref == format('refs/heads/{0}', github.event.repository.default_branch) }}"
SIGNING_FILES = {'sign-debug.yml', 'sign-release.yml'}
DELIVERY_FILES = {*SIGNING_FILES, 'cleanup-debug.yml'}
PUBLICATION_CONFIRMED = CONFIRMED[:-3] + " && inputs.publication != 'artifact' }}"
DEFAULT_REF = "github.ref == format('refs/heads/{0}', github.event.repository.default_branch)"
DEFAULT_BRANCH = '${{ ' + DEFAULT_REF + ' }}'
ANDROID_SETUP = './.github/actions/setup-android'
WRAPPER_CACHE = "shiftreport-gradle-wrapper-v1-${{ runner.os }}-${{ runner.arch }}-${{ hashFiles('android/gradle/wrapper/gradle-wrapper.properties') }}"
DEPENDENCY_PREFIX = 'shiftreport-gradle-dependencies-v1-${{ runner.os }}-${{ runner.arch }}-'
DEPENDENCY_KEY = (DEPENDENCY_PREFIX + "${{ inputs.instrumentation-cache == 'true' && 'instrumentation' || 'general' }}"
                  '-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.job }}-${{ strategy.job-index }}')
DEPENDENCY_RESTORE = ("${{ inputs.instrumentation-cache == 'true' && "
                      "format('shiftreport-gradle-dependencies-v1-{0}-{1}-instrumentation-', runner.os, runner.arch) || '' }}\n"
                      + DEPENDENCY_PREFIX + 'general-\n')
VERIFICATION_MATRIX = ('${{ fromJSON(inputs.operation == \'all\' && \'["compile-debug","compile-release","jvm"]\' '
                       '|| inputs.operation == \'compile-debug\' && \'["compile-debug"]\' '
                       '|| inputs.operation == \'compile-release\' && \'["compile-release"]\' '
                       '|| inputs.operation == \'jvm\' && \'["jvm"]\' || \'invalid-operation\') }}')


def main():
    errors = []
    def need(value, message):
        if not value:
            errors.append(message)

    def steps(items, context, stack=()):
        need(isinstance(items, list) and bool(items), f'{context}: steps required')
        for step in items:
            need(all(re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]*', name) for name in step.get('env', {})),
                 f'{context}: literal valid shell environment names required')
            for variable, value in step.get('env', {}).items():
                if isinstance(value, str) and 'secrets.' in value:
                    need(context in {'sign-debug.yml/sign', 'sign-release.yml/sign'}
                         and variable.startswith('SHIFTREPORT_SIGN_')
                         and step.get('run', '').startswith('python3 .github/scripts/sign-apk.py '),
                         f'{context}: secrets restricted to isolated signing step')
            need('secrets.' not in str({key: value for key, value in step.items() if key != 'env'}),
                 f'{context}: secrets may only enter the approved signing-step environment')
            if 'run' in step:
                need('${{' not in step['run'], f'{context}: pass expressions through env')
                if context == ANDROID_SETUP and step.get('id') == 'provision-wrapper':
                    need(step['run'] == 'python3 .github/scripts/hosted-android.py provision-wrapper'
                         and step.get('if') == '${{ ' + DEFAULT_REF + " && steps.restore-wrapper.outputs.cache-hit != 'true' }}",
                         f'{context}: provision the pinned wrapper on a trusted cache miss')
                continue
            action = step['uses']
            inputs = step.get('with', {})
            if action.startswith('./'):
                directory = (ROOT / action).resolve()
                need(directory.is_relative_to(ROOT / '.github/actions') and directory not in stack,
                     f'{context}: local action path/recursion')
                if not directory.is_relative_to(ROOT / '.github/actions') or directory in stack:
                    continue
                local = load_yaml(directory / 'action.yml')
                need(local['runs']['using'] == 'composite', f'{context}: composite action required')
                steps(local['runs']['steps'], action, (*stack, directory))
                continue
            need(PIN.fullmatch(action), f'{context}: full commit action pin required')
            name = action.split('@')[0]
            if name == 'actions/checkout':
                need(inputs.get('persist-credentials') is False, f'{context}: persisted credentials prohibited')
            if name == 'actions/upload-artifact':
                need(type(inputs.get('retention-days')) is int and inputs['retention-days'] == 1,
                     f'{context}: one-day retention required')
                artifact_name = inputs.get('name', '')
                need(all(marker in artifact_name for marker in ('github.run_id', 'github.run_attempt', 'github.sha')),
                     f'{context}: artifact source/run/attempt identity required')
                if step.get('if') == '${{ always() }}':
                    allowed_prefixes = {
                        'emulator.yml/plan': ('emulator-inventory-',),
                        'emulator.yml/build': ('emulator-receipts-', 'emulator-build-diagnostics-'),
                        'emulator.yml/emulator': ('emulator-diagnostics-',),
                        'emulator.yml/summary': ('emulator-summary-',),
                        'test-quality.yml/quality': ('test-quality-',),
                    }
                    need(artifact_name.startswith(allowed_prefixes.get(context, ()))
                         and step.get('timeout-minutes') == 2,
                         f'{context}: cancellation uploads require approved diagnostics and a two-minute bound')
            if name == 'gradle/actions/setup-gradle':
                need(context == ANDROID_SETUP and inputs == {'cache-provider': 'external', 'validate-wrappers': True},
                     f'{context}: wrapper validation and explicit Gradle caches required')
            if name == 'actions/cache/restore':
                need(context == ANDROID_SETUP and step.get('id') == 'restore-wrapper'
                     and inputs == {'path': '~/.gradle/wrapper/dists', 'key': WRAPPER_CACHE},
                     f'{context}: restore only the exact pinned Gradle distribution')
            if name == 'actions/cache/save':
                need(context == ANDROID_SETUP
                     and step.get('if') == '${{ ' + DEFAULT_REF + " && steps.provision-wrapper.outcome == 'success' }}"
                     and inputs == {'path': '~/.gradle/wrapper/dists', 'key': '${{ steps.restore-wrapper.outputs.cache-primary-key }}'},
                     f'{context}: save the provisioned wrapper only on the default branch')
            if name == 'actions/cache':
                need(step.get('if') == DEFAULT_BRANCH, f'{context}: cache writes restricted to default branch')
                if context == ANDROID_SETUP:
                    need(inputs == {'path': '~/.gradle/caches/modules-2/files-2.1\n~/.gradle/caches/modules-2/metadata-2.*\n',
                                    'key': DEPENDENCY_KEY, 'restore-keys': DEPENDENCY_RESTORE}
                         and step.get('env') == {'TAR_OPTIONS': '--exclude=*.lock --exclude=gc.properties'},
                         f'{context}: cache only downloaded Gradle dependencies with scoped restore keys')
                else:
                    need(context == './.github/actions/cache-system-image'
                         and inputs == {'path': '${{ steps.image.outputs.path }}',
                                        'key': 'shiftreport-system-image-v1-${{ runner.os }}-${{ runner.arch }}-api${{ inputs.api-level }}-default-x86_64'},
                         f'{context}: exact SDK image cache required')

    paths = sorted((ROOT / '.github/workflows').glob('*.yml'))
    numbers = [load_yaml(path)['name'].split(' ', 1)[0] for path in paths]
    need(bool(paths) and len(set(numbers)) == len(numbers) and all(re.fullmatch(r'[0-9]{2}', n) for n in numbers),
         'Present workflow display numbers must be unique two-digit values')
    for path in paths:
        data = load_yaml(path)
        name = path.name
        need('secrets.' not in str(data.get('env', {})), f'{name}: workflow environment secrets prohibited')
        need(set(data['on']) == {'workflow_dispatch'}, f'{name}: only manual dispatch allowed')
        need(data['permissions'] == {'contents': 'read'}, f'{name}: read-only workflow token required')
        group = '${{ github.workflow }}-${{ github.ref }}'
        if name in DELIVERY_FILES:
            group = 'shiftreport-hosted-android'
        elif name == 'cleanup-evidence.yml':
            group = 'cleanup-ci-evidence'
        need(data['concurrency'] == {'group': group, 'cancel-in-progress': False},
             f'{name}: expected non-cancelling concurrency group')
        if name != 'repository.yml':
            confirm = data['on']['workflow_dispatch']['inputs']['confirm']
            need(confirm['type'] == 'boolean' and confirm['default'] is False,
                 f'{name}: explicit opt-in default false required')
        for input_name, spec in (data['on'].get('workflow_dispatch') or {}).get('inputs', {}).items():
            description = spec.get('description', '')
            values = spec.get('options', []) if spec.get('type') == 'choice' else ['true', 'false'] if spec.get('type') == 'boolean' else []
            need(all(f'{value} =' in description for value in values), f'{name}/{input_name}: explain each exact option')
            need(f'Default: {str(spec.get("default", "blank")).lower()}' in description,
                 f'{name}/{input_name}: describe default explicitly')
        for job_id, job in data['jobs'].items():
            need('secrets.' not in str(job.get('env', {})), f'{name}/{job_id}: job environment secrets prohibited')
            dependencies = job.get('needs', [])
            dependencies = [dependencies] if isinstance(dependencies, str) else dependencies
            need(all(dependency in data['jobs'] for dependency in dependencies),
                 f'{name}/{job_id}: unresolved job dependency')
            guard = PUBLIC if name == 'repository.yml' else CONFIRMED
            if name == 'emulator.yml' and job_id == 'summary':
                guard = CONFIRMED.replace('${{ ', '${{ !cancelled() && ', 1)
            if name in SIGNING_FILES and job_id == 'publish':
                guard = PUBLICATION_CONFIRMED
            need(job['if'] == guard,
                 f'{name}: public/default-branch/confirmation guard required')
            need(job['runs-on'] == 'ubuntu-24.04', f'{name}: standard Ubuntu runner required')
            need(type(job['timeout-minutes']) is int and 0 < job['timeout-minutes'] <= 60,
                 f'{name}: bounded timeout required')
            if 'permissions' in job:
                allowed = name == 'security.yml' and job['permissions'] == {'contents': 'read', 'security-events': 'write'}
                if name in SIGNING_FILES:
                    allowed = ((job_id == 'sign' and job['permissions'] == {'contents': 'read', 'actions': 'read'})
                               or (job_id == 'publish' and job['permissions'] == {'contents': 'write', 'actions': 'read'}))
                if name == 'cleanup-evidence.yml':
                    allowed = job_id == 'cleanup' and job['permissions'] == {'contents': 'read', 'actions': 'write'}
                if name == 'cleanup-debug.yml':
                    allowed = job_id == 'cleanup' and job['permissions'] == {'contents': 'write'}
                if name == 'release.yml':
                    allowed = job_id == 'startup' and job['permissions'] == {'contents': 'read', 'actions': 'read'}
                if name == 'emulator.yml':
                    allowed = job_id in ('emulator', 'summary') and job['permissions'] == {'contents': 'read', 'actions': 'read'}
                need(allowed,
                     f'{name}: unexpected job permissions')
            if name in SIGNING_FILES and job_id == 'sign':
                need(job.get('environment') == name.removeprefix('sign-').removesuffix('.yml') + '-signing',
                     f'{name}: dedicated signing environment required')
                need(job.get('needs') == 'build' and not any(
                    step.get('uses') == './.github/actions/setup-android' for step in job['steps']),
                     f'{name}: signing isolated from build and Gradle caches')
            if name in SIGNING_FILES and job_id == 'publish':
                need(job.get('needs') == 'sign', f'{name}: publication requires verified signing')
                publication = data['on']['workflow_dispatch']['inputs']['publication']
                need(publication['default'] == 'artifact'
                     and publication['options'] == ['artifact', 'draft', 'prerelease', 'release'],
                     f'{name}: explicit publication choices with artifact default required')
            if name == 'verification.yml':
                compile_workers = data['on']['workflow_dispatch']['inputs'].get('compile_workers', {})
                need(compile_workers.get('type') == 'choice' and compile_workers.get('default') == '2'
                     and compile_workers.get('options') == ['1', '2'],
                     f'{name}: compile worker selection must default to two and offer one as a fallback')
                need(job.get('strategy') == {'fail-fast': False, 'max-parallel': 2,
                                             'matrix': {'operation': VERIFICATION_MATRIX}},
                     f'{name}: parallel verification must preserve the exact selected operations')
                worker_steps = [step for step in job['steps'] if 'CI_COMPILE_WORKERS' in step.get('env', {})]
                need(len(worker_steps) == 1
                     and worker_steps[0]['env'] == {'CI_OPERATION': '${{ matrix.operation }}',
                                                    'CI_COMPILE_WORKERS': "${{ matrix.operation != 'jvm' && inputs.compile_workers || '1' }}"}
                     and worker_steps[0]['run'] == 'python3 .github/scripts/hosted-android.py "$CI_OPERATION"',
                     f'{name}: compile worker selection must go through the hosted Android helper')
                artifacts = [step['with'] for step in job['steps'] if step.get('uses', '').startswith('actions/upload-artifact@')]
                need(len(artifacts) == 1 and '${{ matrix.operation }}' in artifacts[0].get('name', '')
                     and artifacts[0].get('path') == 'ci-output/${{ matrix.operation }}/',
                     f'{name}: independent operations require distinct artifacts')
            if name == 'emulator.yml' and job_id == 'emulator':
                need('summary' in data['jobs'], f'{name}: final evidence job required')
                need(job.get('needs') == ['plan', 'build'] and not any(
                    step.get('uses') == ANDROID_SETUP or 'hosted-android.py' in step.get('run', '')
                    for step in job['steps']),
                    f'{name}: AVD jobs must reuse the build job APKs without Gradle execution')
                need(any(step.get('run') == 'python3 .github/scripts/run-emulator.py verify-inputs'
                         and step.get('env') == {'CI_EMULATOR_OPERATION': '${{ inputs.operation }}',
                                                 'CI_DEMO_MINIFICATION': '${{ inputs.demo_minification }}'}
                         for step in job['steps']), f'{name}: verify shared APK source/run/attempt/checksums before the AVD')
                need(any(step.get('run') == 'gh run download "$GITHUB_RUN_ID" --name "emulator-apks-$GITHUB_RUN_ID-$GITHUB_RUN_ATTEMPT-$GITHUB_SHA" --dir ci-output'
                         for step in job['steps']), f'{name}: only this run and attempt APK bundle may be downloaded')
                strategy = job.get('strategy', {})
                need(strategy.get('max-parallel') == '${{ fromJSON(needs.plan.outputs.parallel) }}'
                     and strategy.get('fail-fast') is False
                     and strategy.get('matrix') == '${{ fromJSON(needs.plan.outputs.matrix) }}',
                     f'{name}: reviewed inventory matrix and bounded parallelism required')
                inputs = data['on']['workflow_dispatch']['inputs']
                need(inputs['api']['type'] == 'choice'
                     and inputs['api']['options'] == ['both', 'all', '23', '29', '34', '35', '36', '37']
                     and inputs['api']['default'] == 'both'
                     and inputs['profile']['options'] == ['core', 'extended']
                     and inputs['profile']['default'] == 'core',
                     f'{name}: explicit API/profile selections must preserve core defaults')
                planner = data['jobs'].get('plan', {})
                inventory_steps = [step for step in planner.get('steps', []) if step.get('id') == 'inventory']
                need(len(inventory_steps) == 1
                     and inventory_steps[0].get('run') == 'python3 .github/scripts/emulator_inventory.py'
                     and inventory_steps[0].get('env') == {
                         'CI_CASE_PROFILE': '${{ inputs.profile }}', 'CI_API_SELECTION': '${{ inputs.api }}',
                         'CI_EMULATOR_OPERATION': '${{ inputs.operation }}',
                         'CI_INSTRUMENTATION_CASES': '${{ inputs.instrumentation_cases }}'},
                     f'{name}: allowlisted case/image planner required')
                runners = [step for step in job['steps'] if step.get('uses', '').startswith('reactivecircus/android-emulator-runner@')]
                need(len(runners) == 1 and runners[0].get('with', {}).get('emulator-port') == 5554
                     and runners[0].get('with', {}).get('script') == 'python3 .github/scripts/run-emulator.py',
                     f'{name}: owned fixed-port capture helper required')
            if name == 'emulator.yml' and job_id == 'summary':
                need(job.get('needs') == ['plan', 'build', 'emulator']
                     and job['timeout-minutes'] == 8
                     and not any(step.get('uses') == ANDROID_SETUP
                                 or 'hosted-android.py' in step.get('run', '')
                                 or step.get('uses', '').startswith('reactivecircus/') for step in job['steps']),
                     f'{name}: final evidence job must depend on all phases without building or starting an AVD')
                need(any(step.get('run') == 'python3 .github/scripts/summarize-emulator.py'
                         for step in job['steps']), f'{name}: final evidence validator required')
            if name == 'cleanup-evidence.yml':
                inputs = data['on']['workflow_dispatch']['inputs']
                need(inputs['dry_run']['type'] == 'boolean' and inputs['dry_run']['default'] is True
                     and inputs['older_than_days']['default'] == 7
                     and inputs['scope']['options'] == ['all-workflows', 'emulator'],
                     f'{name}: preview/retention/scope defaults required')
                need(job['steps'][0].get('with', {}).get('ref') == '${{ github.event.repository.default_branch }}',
                     f'{name}: trusted default-branch tooling required')
            if name == 'cleanup-debug.yml':
                inputs = data['on']['workflow_dispatch']['inputs']
                need(inputs['preview']['default'] is True and inputs['keep']['default'] >= 5
                     and inputs['older_than_days']['default'] == 30,
                     f'{name}: conservative preview/retention defaults required')
                need(job['steps'][0]['with'].get('ref') == '${{ github.event.repository.default_branch }}',
                     f'{name}: trusted default-branch tooling required')
            if name == 'release.yml' and job_id == 'startup':
                runners = [step for step in job['steps'] if step.get('uses', '').startswith('reactivecircus/android-emulator-runner@')]
                need(job.get('needs') == 'check' and len(runners) == 1
                     and job.get('strategy') == {'fail-fast': False, 'max-parallel': 1,
                                                  'matrix': {'api': [23, 35]}}
                     and runners[0].get('env', {}).get('CI_CAPTURE_KIND') == 'release'
                     and runners[0].get('env', {}).get('CI_EXPECTED_API') == '${{ matrix.api }}'
                     and runners[0].get('with', {}).get('api-level') == '${{ matrix.api }}'
                     and runners[0].get('with', {}).get('emulator-port') == 5554,
                     f'{name}: inspected-release dependency and serial owned API 23/35 AVDs required')
            if (name == 'emulator.yml' and job_id == 'emulator') or (name == 'release.yml' and job_id == 'startup'):
                cache_input = data['on']['workflow_dispatch']['inputs'].get('cache_image', {})
                cache_steps = [step for step in job['steps']
                               if step.get('uses') == './.github/actions/cache-system-image']
                api_level = '${{ matrix.api }}'
                need(cache_input.get('type') == 'boolean' and cache_input.get('default') is False
                     and len(cache_steps) == 1 and cache_steps[0].get('if') == '${{ inputs.cache_image }}'
                     and cache_steps[0].get('with') == {'api-level': api_level},
                     f'{name}: exact per-API SDK image cache must be opt-in')
            setup = [step for step in job['steps'] if step.get('uses') == ANDROID_SETUP]
            if name == 'emulator.yml' and job_id == 'build':
                receipts = [step for step in job['steps']
                            if step.get('with', {}).get('name', '').startswith('emulator-receipts-')]
                need(len(receipts) == 1 and receipts[0].get('if') == '${{ always() }}'
                     and receipts[0].get('timeout-minutes') == 2
                     and receipts[0]['with']['path'].splitlines() == [
                         'ci-output/' + kind + '-apk/build-info.json' for kind in ('debug', 'demo', 'instrumentation')],
                     f'{name}: small source-bound producer receipts required')
                operations = [step.get('run') for step in job['steps'] if 'hosted-android.py' in step.get('run', '')]
                need(operations == ['python3 .github/scripts/hosted-android.py debug-apk',
                                    'python3 .github/scripts/hosted-android.py demo-apk',
                                    'python3 .github/scripts/hosted-android.py instrumentation-apk'],
                     f'{name}: build each selected APK exactly once before the API matrix')
                conditional = {step.get('run'): step.get('if') for step in job['steps']}
                need(conditional.get(operations[1]) == "${{ inputs.operation != 'instrumentation' }}"
                     and conditional.get(operations[2]) == "${{ inputs.operation != 'capture' }}",
                     f'{name}: unselected demo/instrumentation builds must remain excluded')
                bundles = [step for step in job['steps'] if step.get('with', {}).get('name', '').startswith('emulator-apks-')]
                expected_paths = [f'ci-output/{kind}-apk/{file}' for kind in ('debug', 'demo', 'instrumentation')
                                  for file in ('*.apk', 'SHA256SUMS.txt', 'build-info.json')]
                need(len(bundles) == 1 and bundles[0].get('with', {}).get('path', '').splitlines() == expected_paths
                     and bundles[0].get('with', {}).get('if-no-files-found') == 'error',
                     f'{name}: one APK-only bundle with matching provenance/checksums required')
                mappings = [step for step in job['steps'] if step.get('with', {}).get('name', '').startswith('emulator-demo-mapping-')]
                need(len(mappings) == 1 and mappings[0].get('if') == "${{ !cancelled() && inputs.operation != 'instrumentation' }}"
                     and mappings[0].get('with', {}).get('path', '').splitlines() == [
                         'ci-output/demo-apk/mapping/', 'ci-output/demo-apk/build-info.json'],
                     f'{name}: retain minified Demo mapping and source receipt separately from APK/media')
                need(len(setup) == 1 and setup[0].get('with') == {
                    'instrumentation-cache': "${{ inputs.operation != 'capture' && 'true' || 'false' }}"},
                    f'{name}: prefer instrumentation dependencies only when building the instrumentation APK')
            else:
                need(all(not step.get('with') for step in setup), f'{name}: use the shared Gradle dependency cache')
            steps(job['steps'], f'{name}/{job_id}')
    for error in errors:
        print(error)
    print(f'Workflow policy: {len(paths)} manual workflows reviewed; {len(errors)} problems. Source checks only.')
    return 1 if errors else 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except Exception:
        sys.exit('Workflow policy incomplete; YAML/source details withheld. No pass claimed.')

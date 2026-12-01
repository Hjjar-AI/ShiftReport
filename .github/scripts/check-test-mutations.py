"""Six reviewed semantic defects in owned temporary worktrees, never the active source."""

import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
PREFIX = 'android/app/src/main/java/com/hos/rushdpatients/'
DEFAULT = '''val DEFAULT: SortSpec = SortSpec(listOf(
            SortLevel(SortField.GENDER, SortDirection.DESC),
            SortLevel(SortField.NAME)
        ))'''
SORT_TEST = 'com.hos.rushdpatients.domain.sort.PatientComparatorsTest'
MUTATIONS = [
    ('women-first', 'domain/sort/SortSpec.kt', DEFAULT,
     DEFAULT.replace('SortDirection.DESC', 'SortDirection.ASC'), SORT_TEST),
    ('rule-order', 'domain/sort/SortSpec.kt', DEFAULT,
     '''val DEFAULT: SortSpec = SortSpec(listOf(
            SortLevel(SortField.NAME),
            SortLevel(SortField.GENDER, SortDirection.DESC)
        ))''', SORT_TEST),
    ('priority-first', 'domain/sort/PatientComparators.kt',
     'compareByDescending<Patient> { it.isPriority }', 'compareBy<Patient> { it.isPriority }', SORT_TEST),
    ('day-boundary', 'util/ShiftDate.kt', 'now.toLocalTime().isBefore(rolloverTime)',
     '!now.toLocalTime().isAfter(rolloverTime)', 'com.hos.rushdpatients.util.ShiftDateTest'),
    ('treatment-required', 'domain/report/ReportReadiness.kt', ' || it.treatmentPlan.isBlank()', '',
     'com.hos.rushdpatients.domain.report.ReportReadinessTest'),
    ('followup-required', 'domain/report/ReportReadiness.kt', ' || it.followUp.isBlank()', '',
     'com.hos.rushdpatients.domain.report.ReportReadinessTest'),
]


def load_hosted(worktree):
    spec = importlib.util.spec_from_file_location('hosted_mutation', worktree / '.github/scripts/hosted-android.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def outcomes(directory):
    files = sorted(directory.glob('TEST-*.xml'))
    counts = dict(tests=0, failures=0, errors=0, skipped=0)
    for path in files:
        node = ET.parse(path).getroot()
        for key in counts:
            counts[key] += int(node.get(key, '0'))
    return counts


def classify(counts, exit_code, mutation):
    if not counts['tests'] or counts['skipped']:
        return 'invalid'
    failed = counts['failures'] + counts['errors']
    if exit_code == 0 and not failed:
        return 'survived' if mutation else 'passed'
    if exit_code != 0 and failed:
        return 'killed' if mutation else 'failed'
    return 'invalid'


def main():
    hosted = load_hosted(ROOT)
    temporary = hosted.require_hosted()
    parent = temporary / 'shiftreport-mutation-worktrees'
    if parent.exists():
        raise ValueError('Existing mutation workspace refused')
    parent.mkdir()
    output = ROOT / 'ci-output/test-mutations'
    output.mkdir(parents=True, exist_ok=True)
    source = os.environ['GITHUB_SHA']
    report = dict(source=source, scope='six selected semantic defects, not a comprehensive mutation score', results=[])
    deadline = time.monotonic() + 3000
    all_tests = sorted({row[4] for row in MUTATIONS})
    stages = [('baseline', None)] + [(row[0], row) for row in MUTATIONS]
    invalid = []
    try:
        for name, mutation in stages:
            work = parent / name
            directory = output / name
            directory.mkdir()
            subprocess.run(['git', 'worktree', 'add', '--detach', str(work), source], cwd=ROOT, check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
            try:
                original_version = (work / 'android/gradle/app-version.properties').read_bytes()
                if mutation:
                    _, relative, old, new, _ = mutation
                    path = work / (PREFIX + relative)
                    before = path.read_text()
                    if before.count(old) != 1:
                        raise ValueError('Mutation target changed; review required: ' + name)
                    path.write_text(before.replace(old, new, 1))
                    patch = subprocess.check_output(['git', 'diff', '--', PREFIX + relative], cwd=work)
                    (directory / 'mutation.patch').write_bytes(patch)
                helper = load_hosted(work)
                resources = helper.preflight()
                (directory / 'resources.json').write_text(json.dumps(dict(zip(
                    ['logicalCpus', 'availableRamMiB', 'freeSwapMiB'], resources)), indent=2) + '\n')
                command = helper.base_command(verification_scope=name)
                command += ['--no-configuration-cache', ':app:testDebugUnitTest']
                for test in ([mutation[4]] if mutation else all_tests):
                    command += ['--tests', test]
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    raise TimeoutError('Mutation operation budget exhausted')
                environment = {key: value for key, value in os.environ.items()
                               if not key.startswith(('SHIFTREPORT_SIGN_', 'SHIFTREPORT_LIVE_'))}
                with (directory / 'gradle.log').open('w') as stream:
                    result = subprocess.run(command, cwd=work / 'android', env=environment,
                                            stdout=stream, stderr=subprocess.STDOUT, timeout=min(900, remaining))
                if (work / 'android/gradle/app-version.properties').read_bytes() != original_version:
                    raise ValueError('Mutation run changed a version counter')
                build = temporary / 'shiftreport-hosted/mutations' / name / 'build/app'
                tests = build / 'test-results/testDebugUnitTest'
                counts = outcomes(tests)
                status = classify(counts, result.returncode, mutation is not None)
                row = dict(id=name, status=status, exitCode=result.returncode, **counts)
                if mutation:
                    row['patchSha256'] = hashlib.sha256((directory / 'mutation.patch').read_bytes()).hexdigest()
                report['results'].append(row)
                if status != ('killed' if mutation else 'passed'):
                    raise ValueError('Deliberate defect verification failed: ' + name + ' (' + status + ')')
            except Exception as error:
                reason = str(error) if isinstance(error, (ValueError, TimeoutError)) else type(error).__name__
                invalid.append(name)
                if not report['results'] or report['results'][-1]['id'] != name:
                    report['results'].append(dict(id=name, status='invalid', reason=reason))
                if mutation is None:
                    raise  # A failing baseline cannot establish detection of any defect.
            finally:
                build = temporary / 'shiftreport-hosted/mutations' / name / 'build/app'
                tests = build / 'test-results/testDebugUnitTest'
                if tests.is_dir():
                    shutil.copytree(tests, directory / 'test-results', dirs_exist_ok=True)
                # Only this invocation's worktree, after retaining its patch/XML/logs.
                subprocess.run(['git', 'worktree', 'remove', '--force', str(work)], cwd=ROOT, check=True)
        if invalid:
            raise ValueError('Unqualified deliberate defects: ' + ', '.join(invalid))
    except Exception as error:
        report['failure'] = str(error) if isinstance(error, (ValueError, TimeoutError)) else type(error).__name__
        raise
    finally:
        (output / 'results.json').write_text(json.dumps(report, indent=2) + '\n')
        with Path(os.environ['GITHUB_STEP_SUMMARY']).open('a') as stream:
            stream.write('## Deliberate defect checks\n\n' + '\n'.join(
                '- ' + row['id'] + ': ' + row['status'] for row in report['results']) + '\n')


if __name__ == '__main__':
    main()

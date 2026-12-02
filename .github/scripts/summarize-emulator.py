"""Validate one emulator run's evidence and emit manual follow-up commands; no ADB/Gradle."""

import json
import math
import os
from pathlib import Path
import re
import shlex
import subprocess
import sys

from emulator_inventory import api_selection, batches

SHA = re.compile(r'[0-9a-f]{40}')
DIGEST = re.compile(r'[0-9a-f]{64}')
PACKAGE = 'com.hos.rushdpatients'
SCENES = {
    'journey-ward-collapsed', 'journey-card-expanded', 'journey-card-collapsed',
    'journey-drawer', 'journey-drawer-back', 'journey-report-entry', 'journey-report-back',
    'journey-landscape-recreation', 'journey-portrait-recreation',
    'settings-entry-9', 'settings-entry-12', 'settings-entry-15',
    *('journey-ui_app_appearance_00' + str(theme) + '-' + view
      for theme in (2, 3, 4) for view in ('ward', 'expanded')),
}


def read_json(path):
    if path.is_symlink() or any(p.is_symlink() for p in path.parents):
        raise ValueError('unsafe_path')
    if path.stat().st_size > 10_000_000:
        raise ValueError('oversized_report')
    value = json.loads(path.read_text())
    if not isinstance(value, dict):
        raise ValueError('report_object_required')
    return value


def same_origin(report, context, source_key='source'):
    return (report.get(source_key) == context['source']
            and str(report.get('run')) == context['run']
            and str(report.get('attempt')) == context['attempt'])


def pairs(rows):
    return [(row['className'], row['method']) for row in rows]


def seconds(report):
    value = report.get('elapsedSeconds')
    return value if type(value) in (float, int) and math.isfinite(value) and value >= 0 else None


def aggregate(directory, context, upstream):
    """Use the dispatch and reviewed inventories as truth, never observed counts alone."""
    operation, profile = context['operation'], context['profile']
    if (operation not in ('capture', 'instrumentation', 'both') or profile not in ('core', 'extended')
            or not SHA.fullmatch(context['source'])
            or not all(re.fullmatch(r'[1-9][0-9]*', context[k]) for k in ('run', 'attempt'))
            or not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', context['repository'])
            or not re.fullmatch(r'[A-Za-z0-9_./-]+', context['branch'])
            or context['minification'] not in ('enabled', 'disabled')):
        raise ValueError('invalid_context')
    apis = api_selection(context['api'])
    groups = [[]] if operation == 'capture' else batches(profile, context.get('selectors', ''))
    selected = [case for group in groups for case in group]
    suffix = f"{context['run']}-{context['attempt']}-{context['source']}"
    issues, rows, followups = [], [], []
    exclusions = json.loads((Path(__file__).parents[1] / 'instrumentation-exclusions.json').read_text())
    expected_artifacts = {f'emulator-diagnostics-api{api}-batch{batch}-{suffix}'
                          for api in apis for batch in range(len(groups))}
    if any(p.name not in expected_artifacts for p in directory.glob('emulator-diagnostics-*')):
        issues.append('unexpected_diagnostic_artifact')
    if set(upstream) != {'plan', 'build', 'emulator'} or any(v != 'success' for v in upstream.values()):
        issues.append('upstream_not_successful')
    try:
        plan = read_json(directory / f'emulator-inventory-{suffix}' / 'inventory.json')
        assert same_origin(plan, context) and plan['operation'] == operation
        assert plan['profile'] == profile and plan['apis'] == apis and plan['selected'] == len(selected)
        assert [pairs(group) for group in plan['batches']] == groups and plan['exclusions'] == exclusions
        assert not plan.get('failure')
    except (OSError, ValueError, KeyError, TypeError, AssertionError):
        issues.append('invalid_or_missing_plan')
    receipts = {}
    kinds = ['debug'] + (['demo'] if operation != 'instrumentation' else [])
    if operation != 'capture':
        kinds.append('instrumentation')
    for kind in kinds:
        try:
            receipt = read_json(directory / f'emulator-receipts-{suffix}' / (kind + '-apk') / 'build-info.json')
            assert same_origin(receipt, context, 'sourceCommit') and receipt['operation'] == kind + '-apk'
            assert DIGEST.fullmatch(receipt['sha256'])
            if kind == 'demo':
                assert receipt['demoMinified'] is (context['minification'] == 'enabled')
            receipts[kind] = receipt['sha256']
        except (OSError, ValueError, KeyError, TypeError, AssertionError):
            issues.append('invalid_or_missing_' + kind + '_receipt')
    certificates = {}
    global_problem = bool(issues)
    for api in apis:
        observed, failed, skipped, retry = set(), set(), set(), set(selected) if global_problem else set()
        phase_seconds, timed_phases, capture_passes = 0, 0, 0
        duplicates = 0
        visual_retry = global_problem and operation != 'instrumentation'
        for batch, group in enumerate(groups):
            folder = directory / f'emulator-diagnostics-api{api}-batch{batch}-{suffix}'
            tag = f'api{api}/batch{batch}'
            if operation != 'capture':
                try:
                    report = read_json(folder / 'instrumentation/results.json')
                    assert same_origin(report, context) and str(report['api']) == str(api)
                    assert report['batch'] == batch and report['profile'] == profile
                    assert report['expected'] == len(group) and pairs(report['inventory']) == group
                    assert report['exclusions'] == exclusions
                    assert not report.get('inProgress')
                    results = pairs(report['results'])
                    batch_failed = any(r.get('status') in (-1, -2, -3, -4) for r in report['results'])
                    duplicates += len(results) - len(set(results))
                    if len(results) != len(set(results)):
                        issues.append(tag + ':duplicate_results')
                    if not set(results) <= set(group):
                        issues.append(tag + ':unexpected_results')
                    assert len(results) == len(set(results)) and set(results) <= set(group)
                    assert all(type(r['status']) is int and r['status'] in (0, -1, -2, -3, -4)
                               for r in report['results'])
                    assert len(report['artifacts']) == 2
                    for kind, package in [('debug', PACKAGE), ('instrumentation', PACKAGE + '.test')]:
                        artifact, = [a for a in report['artifacts'] if a['package'] == package]
                        assert artifact['sha256'] == receipts[kind] and DIGEST.fullmatch(artifact['certificate'])
                        assert certificates.setdefault(kind, artifact['certificate']) == artifact['certificate']
                    for result in report['results']:
                        case = result['className'], result['method']
                        assert case not in observed
                        observed.add(case)
                        if result['status'] in (-1, -2):
                            failed.add(case)
                        elif result['status'] in (-3, -4):
                            skipped.add(case)
                    retry.update(set(group) - set(results))
                    duration = seconds(report)
                    if duration is not None:
                        phase_seconds += duration
                        timed_phases += 1
                    incomplete = (len(results) != len(group) or not report.get('batches')
                            or any(not b['completed'] or b['timedOut'] or b['exitCode'] != 0
                                   or b['selected'] != b['observed'] for b in report['batches']))
                    if report.get('failure') or report['cleanupErrors'] or incomplete:
                        issues.append(tag + ':incomplete_or_failed_instrumentation')
                        if (report['cleanupErrors'] or (incomplete and len(results) == len(group))
                                or (report.get('failure') and not incomplete and not batch_failed)):
                            retry.update(group)
                except (OSError, ValueError, KeyError, TypeError, AssertionError):
                    issues.append(tag + ':invalid_or_missing_instrumentation')
                    retry.update(group)
            if operation != 'instrumentation' and batch == 0:
                for kind in ('debug', 'demo'):
                    try:
                        report = read_json(folder / f'emulator/{kind}/provenance.json')
                        assert same_origin(report, context, 'sourceCommit') and str(report['api']) == str(api)
                        assert report['kind'] == kind and report['apkSha256'] == receipts[kind]
                        assert report['installedBytesMatch'] is True and report['ownedPackageCleanup'] == 'absent'
                        assert not report.get('failure') and not report['cleanupErrors']
                        assert report['phase'] == 'capture completed'
                        if kind == 'demo':
                            assert report['demoMinified'] is (context['minification'] == 'enabled')
                            assert {'demo', 'demo-large-text'} <= set(report['captures'])
                            assert report['fontScaleEvidence']['pngsDiffer'] is True
                            if profile == 'extended':
                                scenes = report['journeys']
                                assert len(scenes) == len(SCENES) and {s['scene'] for s in scenes} == SCENES
                                assert all(s['pixels']['contrastPixels'] > 0 for s in scenes)
                        else:
                            assert 'setup' in report['captures']
                        capture_passes += 1
                        duration = seconds(report)
                        if duration is not None:
                            phase_seconds += duration
                            timed_phases += 1
                    except (OSError, ValueError, KeyError, TypeError, AssertionError):
                        issues.append(tag + ':invalid_or_missing_' + kind + '_capture')
                        visual_retry = True
        retry.update(failed | skipped)
        if failed or skipped:
            issues.append(f'api{api}:failed_or_skipped_methods')
        row = dict(api=api, expected=len(selected), observed=len(observed),
                   passed=len(observed - failed - skipped), failed=len(failed), skipped=len(skipped),
                   missing=len(set(selected) - observed), capturePhasesPassed=capture_passes,
                   duplicates=duplicates,
                   phaseSeconds=round(phase_seconds, 3) if timed_phases else None)
        rows.append(row)
        base = ['gh', 'workflow', 'run', 'emulator.yml', '--repo', context['repository'], '--ref', context['branch'],
                '-f', 'confirm=true', '-f', f'profile={profile}', '-f', f'api={api}', '-f', 'cache_image=true']
        # A fresh dispatch consumes current branch source; commands never reuse stale APKs.
        for offset in range(0, len(retry), 50):
            cases = sorted(retry)[offset:offset + 50]
            followups.append(shlex.join(base + ['-f', 'operation=instrumentation', '-f',
                'instrumentation_cases=' + ','.join(c + '#' + m for c, m in cases)]))
        if visual_retry:
            followups.append(shlex.join(base + ['-f', 'operation=capture', '-f',
                                               'demo_minification=' + context['minification']]))
    return dict(source=context['source'], run=context['run'], attempt=context['attempt'],
                operation=operation, profile=profile, success=not issues, issues=sorted(set(issues)),
                uniqueMethods=len(selected), executionsExpected=len(selected) * len(apis),
                perApi=rows, exclusions=exclusions, upstream=upstream, manualCommands=followups)


def markdown(report):
    lines = ['## Emulator verification: ' + ('PASS' if report['success'] else 'FAIL'), '',
             f"Source `{report['source']}`; run {report['run']}, attempt {report['attempt']}.", '',
             '| API | Expected | Observed | Passed | Failed | Skipped | Missing | Duplicates | Capture phases | Phase seconds |',
             '|---|---|---|---|---|---|---|---|---|---|']
    for row in report['perApi']:
        lines.append('| ' + ' | '.join(str(row[k]) if row[k] is not None else 'unavailable' for k in
            ('api', 'expected', 'observed', 'passed', 'failed', 'skipped', 'missing', 'duplicates', 'capturePhasesPassed', 'phaseSeconds')) + ' |')
    lines += ['', f"Unique selected methods: {report['uniqueMethods']}; expected repeated executions: {report['executionsExpected']}.",
              'Phase durations exclude emulator provisioning; unavailable timings are not zero.', '', '### Exclusions', '']
    lines += [f"- `{r['className']}#{r['method']}`: {r['reason']}" for r in report['exclusions']]
    lines += ['', '### Verification issues', ''] + ['- ' + issue for issue in report['issues']]
    lines += ['', '### Manual follow-up', '',
              'Review/fix the cause first. Commands dispatch current branch source with a new verified APK bundle;',
              'they do not execute automatically or retry away a failed case.', '']
    for command in report['manualCommands']:
        lines += ['```sh', command, '```', '']
    return '\n'.join(lines) + '\n'


def main():
    context = dict(source=os.environ['GITHUB_SHA'], run=os.environ['GITHUB_RUN_ID'],
                   attempt=os.environ['GITHUB_RUN_ATTEMPT'], repository=os.environ['GITHUB_REPOSITORY'],
                   branch=os.environ['CI_DEFAULT_BRANCH'], api=os.environ['CI_API_SELECTION'],
                   operation=os.environ['CI_EMULATOR_OPERATION'], profile=os.environ['CI_CASE_PROFILE'],
                   selectors=os.environ.get('CI_INSTRUMENTATION_CASES', ''),
                   minification=os.environ['CI_DEMO_MINIFICATION'])
    directory = Path('ci-output/aggregate-inputs')
    directory.mkdir(parents=True, exist_ok=True)
    suffix = f"{context['run']}-{context['attempt']}-{context['source']}"
    # Capture CLI output privately: errors can include signed artifact URLs.
    try:
        download = subprocess.run(['gh', 'run', 'download', context['run'], '--repo', context['repository'],
            '--pattern', 'emulator-diagnostics-*-' + suffix, '--pattern', 'emulator-inventory-' + suffix,
            '--pattern', 'emulator-receipts-' + suffix, '--dir', str(directory)],
            capture_output=True, timeout=150)
        downloaded = download.returncode == 0
    except (subprocess.TimeoutExpired, OSError):
        downloaded = False
    try:
        report = aggregate(directory, context, json.loads(os.environ['CI_UPSTREAM_RESULTS']))
    except (OSError, ValueError, KeyError, TypeError):
        # Invalid free-text selectors/planning failures still get a safe final receipt.
        report = dict(source=context['source'], run=context['run'], attempt=context['attempt'],
                      operation=context['operation'], profile=context['profile'], success=False,
                      issues=['invalid_dispatch_or_unreadable_evidence'], uniqueMethods=0,
                      executionsExpected=0, perApi=[], exclusions=[], upstream={}, manualCommands=[])
    if not downloaded:
        report['success'] = False
        report['issues'].append('artifact_download_incomplete')
    output = Path('ci-output/emulator-summary')
    output.mkdir(parents=True, exist_ok=True)
    (output / 'results.json').write_text(json.dumps(report, indent=2) + '\n')
    rendered = markdown(report)
    (output / 'results.md').write_text(rendered)
    (output / 'manual-follow-up.txt').write_text('\n'.join(report['manualCommands']) + '\n')
    with Path(os.environ['GITHUB_STEP_SUMMARY']).open('a') as summary:
        summary.write(rendered)
    if not report['success']:
        raise SystemExit('Emulator evidence validation failed; inspect the retained summary.')


if __name__ == '__main__':
    main()

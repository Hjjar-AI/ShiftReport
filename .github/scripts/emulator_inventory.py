"""Explicit offline inventories and deterministic hosted emulator batches."""

import json
import os
from pathlib import Path
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
APIS = (23, 29, 34, 35, 36)
BATCH_SIZE = 50


def inventory(profile):
    if profile not in ('core', 'extended'):
        raise ValueError('Unknown instrumentation profile')
    name = 'instrumentation-selection.json' if profile == 'core' else 'instrumentation-extended.json'
    values = json.loads((ROOT / '.github' / name).read_text())
    cases = []
    if not isinstance(values, dict) or not values:
        raise ValueError('Explicit instrumentation inventory required')
    for cls, methods in values.items():
        if (not re.fullmatch(r'com\.hos\.rushdpatients(?:\.[A-Za-z_][A-Za-z0-9_]*)+', cls)
                or not isinstance(methods, list) or not methods):
            raise ValueError('Invalid reviewed class inventory')
        for method in methods:
            if not isinstance(method, str) or not re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]*', method):
                raise ValueError('Invalid reviewed method')
            cases.append((cls, method))
    if len(cases) != len(set(cases)):
        raise ValueError('Duplicate reviewed method')
    return cases


def selected_cases(profile, requested=''):
    cases = inventory(profile)
    exclusions = {(row['className'], row['method']) for row in json.loads(
        (ROOT / '.github/instrumentation-exclusions.json').read_text())}
    if set(cases) & exclusions:
        raise ValueError('Opt-in case included in offline inventory')
    if requested.strip():
        names = requested.strip().split(',')
        chosen = {tuple(name.split('#')) for name in names}
        if len(chosen) != len(names) or not chosen <= set(cases):
            raise ValueError('Selectors must be distinct reviewed offline methods')
        cases = [case for case in cases if case in chosen]
    return sorted(cases) if profile == 'extended' else cases


def batches(profile, requested=''):
    cases = selected_cases(profile, requested)
    size = BATCH_SIZE if profile == 'extended' else len(cases)
    return [cases[index:index + size] for index in range(0, len(cases), size)]


def current_batch():
    profile = os.environ.get('CI_CASE_PROFILE', 'core')
    groups = batches(profile, os.environ.get('CI_INSTRUMENTATION_CASES', ''))
    index = int(os.environ.get('CI_CASE_BATCH', '0'))
    count = int(os.environ.get('CI_CASE_BATCHES', str(len(groups))))
    if count != len(groups) or not 0 <= index < count:
        raise ValueError('Instrumentation batch inventory mismatch')
    return groups[index]


def check_sources():
    """Called only by explicitly authorized test workflows, never the source-only guard."""
    actual = set()
    for path in (ROOT / 'android/app/src/androidTest/java').rglob('*.kt'):
        if 'migration' in str(path).lower():
            continue
        source = path.read_text()
        methods = re.findall(r'@Test(?:\([^)]*\))?\s+fun\s+(\w+)', source)
        if not methods:
            continue
        if len(methods) != len(re.findall(r'@Test\b', source)):
            raise ValueError('Review nonstandard test declaration: ' + path.name)
        cls = re.search(r'^package\s+([\w.]+)', source, re.M)[1] + '.' + path.stem
        actual.update((cls, method) for method in methods)
    core, extended = set(inventory('core')), set(inventory('extended'))
    rows = json.loads((ROOT / '.github/instrumentation-exclusions.json').read_text())
    excluded = {(row['className'], row['method']) for row in rows}
    if (len(rows) != len(excluded) or not all(row['reason'] for row in rows)
            or not core <= extended or extended & excluded or extended | excluded != actual):
        raise ValueError('Reviewed inventories/exclusions do not match test source; explicit review required')
    return dict(core=len(core), extended=len(extended), excluded=len(excluded))


def api_selection(value):
    if value == 'all':
        return list(APIS)
    if value == 'both':
        return [23, 35]
    if value not in tuple(map(str, (*APIS, 37))):
        raise ValueError('Unsupported emulator API selection')
    return [int(value)]


def require_images(apis):
    url = 'https://dl.google.com/android/repository/sys-img/android/sys-img2-4.xml'
    with urllib.request.urlopen(url, timeout=30) as response:
        tree = ET.fromstring(response.read())
    packages = {node.get('path') for node in tree.iter() if node.tag.endswith('remotePackage')}
    missing = [api for api in apis if f'system-images;android-{api};default;x86_64' not in packages]
    if missing:
        raise ValueError('UNAVAILABLE: published default x86_64 image missing for API ' + ','.join(map(str, missing)))


def prepare():
    profile = os.environ.get('CI_CASE_PROFILE', 'core')
    operation = os.environ['CI_EMULATOR_OPERATION']
    if operation not in ('capture', 'instrumentation', 'both'):
        raise ValueError('Unknown emulator operation')
    if profile not in ('core', 'extended'):
        raise ValueError('Unknown instrumentation profile')
    if operation == 'capture':
        counts, groups = {'instrumentation': 'not inspected for capture-only'}, [[]]
        if os.environ.get('CI_INSTRUMENTATION_CASES', '').strip():
            raise ValueError('Case selectors require instrumentation')
    else:
        counts = check_sources()
        groups = batches(profile, os.environ.get('CI_INSTRUMENTATION_CASES', ''))
    apis = api_selection(os.environ['CI_API_SELECTION'])
    report = dict(source=os.environ['GITHUB_SHA'], run=os.environ['GITHUB_RUN_ID'],
                  attempt=os.environ['GITHUB_RUN_ATTEMPT'], operation=operation, profile=profile, counts=counts,
                  apis=apis, pendingApi37=37 not in apis, batchSize=BATCH_SIZE,
                  selected=sum(map(len, groups)),
                  batches=[[dict(className=cls, method=method) for cls, method in group] for group in groups],
                  exclusions=json.loads((ROOT / '.github/instrumentation-exclusions.json').read_text()))
    output = ROOT / 'ci-output/emulator-plan'
    output.mkdir(parents=True, exist_ok=True)
    try:
        require_images(apis)
        count = 1 if operation == 'capture' else len(groups)
        matrix = dict(include=[dict(api=api, batch=index, batches=len(groups), batchLabel=f'{index + 1} of {len(groups)}')
                               for api in apis for index in range(count)])
        report['matrix'] = matrix
        with Path(os.environ['GITHUB_OUTPUT']).open('a') as stream:
            stream.write('matrix=' + json.dumps(matrix, separators=(',', ':')) + '\n')
            stream.write('parallel=' + ('2' if profile == 'extended' else '1') + '\n')
        print(f'Reviewed {counts}; selected {report["selected"]} methods; {len(matrix["include"])} owned AVD jobs.')
    except Exception as error:
        report['failure'] = str(error) if isinstance(error, ValueError) else type(error).__name__
        raise
    finally:
        (output / 'inventory.json').write_text(json.dumps(report, indent=2) + '\n')


if __name__ == '__main__':
    if sys.argv[1:] == ['check']:
        print(check_sources())
    elif not sys.argv[1:]:
        prepare()
    else:
        raise ValueError('Unknown inventory operation')

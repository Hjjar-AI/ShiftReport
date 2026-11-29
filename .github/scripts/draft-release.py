"""Create the explicitly selected Release from this run's signed bundle; never overwrite."""

import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys


def pages(endpoint):
    response = subprocess.run(['gh', 'api', '--paginate', '--jq', '.[] | @json', endpoint],
                              capture_output=True, text=True, check=True, timeout=90)
    return [json.loads(line) for line in response.stdout.splitlines()]


def main(kind):
    mode = os.environ['CI_PUBLICATION_MODE']
    if mode not in ('draft', 'prerelease', 'release'):
        raise ValueError('Explicit publication mode required')
    if kind not in ('debug', 'release') or os.environ.get('GITHUB_ACTIONS') != 'true':
        raise ValueError('Hosted draft operation required')
    if os.environ['GITHUB_REF'] != 'refs/heads/' + os.environ['CI_DEFAULT_BRANCH']:
        raise ValueError('Default branch required')
    root = Path(f'ci-output/signed-{kind}')
    receipt = json.loads((root / 'signing-info.json').read_text())
    if (receipt['kind'] != kind or receipt['sourceCommit'] != os.environ['GITHUB_SHA']
            or receipt['workflowRun'] != os.environ['GITHUB_RUN_ID']
            or receipt['workflowAttempt'] != os.environ['GITHUB_RUN_ATTEMPT']
            or receipt['package'] != 'com.hos.rushdpatients'):
        raise ValueError('Signed receipt provenance mismatch')
    version = receipt['versionName']
    if not re.fullmatch(r'\d+\.\d+\.\d+(?:\.\d{8})?', version) or type(receipt['versionCode']) is not int:
        raise ValueError('Invalid version')
    manifest = root / 'SHA256SUMS.txt'
    if manifest.is_symlink():
        raise ValueError('Signed manifest must be a regular file')
    assets = {}
    for line in manifest.read_text().splitlines():
        digest, name = line.split('  ', 1)
        if Path(name).name != name or name in assets or name == manifest.name or not re.fullmatch(r'[a-f0-9]{64}', digest):
            raise ValueError('Invalid manifest path/hash')
        path = root / name
        if path.is_symlink() or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError('Signed bundle changed')
        assets[name] = digest
    if assets.keys() != {receipt['apk'], 'signing-info.json'} | ({'mapping.txt'} if kind == 'release' else set()):
        raise ValueError('Unexpected signed asset set')
    assets[manifest.name] = hashlib.sha256(manifest.read_bytes()).hexdigest()
    tag = (f'android-v{version}-code-{receipt["versionCode"]}' if kind == 'release'
           else f'debug-{os.environ["GITHUB_RUN_ID"]}-{os.environ["GITHUB_RUN_ATTEMPT"]}')
    repository = 'repos/' + os.environ['GITHUB_REPOSITORY']
    source = os.environ['GITHUB_SHA']
    ref = f'refs/tags/{tag}'
    releases = f'{repository}/releases?per_page=100'
    refs = f'{repository}/git/matching-refs/tags/{tag}'
    # List successfully before writing; a network/auth failure is never treated
    # as evidence that the intended draft/tag is absent.
    if any(item['tag_name'] == tag for item in pages(releases)):
        raise ValueError('Release/draft already exists; preserve it')
    if any(item['ref'] == ref for item in pages(refs)):
        raise ValueError('Tag already exists; preserve it')
    notes = root / 'draft-notes.md'
    notes.write_text(f'ShiftReport {kind}: {version} (code {receipt["versionCode"]}).\n\n'
                     f'Source: {receipt["sourceCommit"]}\nCertificate SHA-256: {receipt["certificateSha256"]}\n\n'
                     'Review checksums, signer/update continuity and the intended ShiftReport installation update before publishing.\n'
                     'No device, accessibility or live API acceptance is implied.\n')
    if kind == 'debug':
        with notes.open('a') as stream:
            stream.write(f'\n<!-- shiftreport-debug-distribution:v1 run={os.environ["GITHUB_RUN_ID"]} '
                         f'attempt={os.environ["GITHUB_RUN_ATTEMPT"]} source={os.environ["GITHUB_SHA"]} -->\n')
    command = ['gh', 'release', 'create', tag, *(str(root / name) for name in assets),
               '--target', source, '--title', f'ShiftReport {version} ({kind}, code {receipt["versionCode"]})',
               '--notes-file', str(notes)]
    command.append('--latest' if kind == 'release' and mode == 'release' else '--latest=false')
    if mode == 'draft':
        command.append('--draft')
    if mode == 'prerelease' or (mode == 'draft' and kind == 'debug'):
        command.append('--prerelease')
    subprocess.run(command, check=True, timeout=300)
    # Drafts can exist before GitHub creates the tag. Check their stored commit
    # target and any existing tag. Published releases must have the exact tag.
    matching = [item for item in pages(releases) if item['tag_name'] == tag]
    if len(matching) != 1 or matching[0]['draft'] != (mode == 'draft') or matching[0]['prerelease'] != (
            mode == 'prerelease' or (mode == 'draft' and kind == 'debug')):
        raise ValueError('Release identity or state unconfirmed')
    release = matching[0]
    tags = [item['object'] for item in pages(refs) if item['ref'] == ref]
    if tags or mode != 'draft':
        if len(tags) != 1 or tags[0]['type'] != 'commit' or tags[0]['sha'] != source:
            raise ValueError('Release tag does not resolve directly to the approved commit')
    elif release['target_commitish'] != source:
        raise ValueError('Draft target does not match the approved commit')
    uploaded = pages(f'{repository}/releases/{release["id"]}/assets?per_page=100')
    remote_assets = {item['name']: item['digest'] for item in uploaded if item['state'] == 'uploaded'}
    if len(remote_assets) != len(uploaded) or remote_assets != {name: f'sha256:{digest}' for name, digest in assets.items()}:
        raise ValueError('Uploaded release assets do not match the signed bundle')
    with Path(os.environ['GITHUB_STEP_SUMMARY']).open('a') as summary:
        summary.write(f'Verified {mode} `{tag}` at `{source}` and {len(assets)} uploaded asset digests.\n')


if __name__ == '__main__':
    try:
        main(sys.argv[1])
    except Exception:
        sys.exit('Release creation or verification incomplete. Inspect GitHub before any retry.')

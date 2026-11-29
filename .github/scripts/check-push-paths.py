"""Check private filenames in outgoing commits before the working-tree review."""

import os
from pathlib import PurePosixPath
import re
import subprocess
import sys


PRIVATE_ROOTS = (
    'local/', 'local-debug/', 'docs/local/', 'old/excel/private/', 'old/excel/output/',
    'exports/', 'reports/', 'backups/', 'ci-output/', 'web/instance/',
)
PRIVATE_DIRECTORIES = {'keys', '.signing'}
PRIVATE_NAMES = {
    'local.properties', 'server.properties', 'keystore.properties', 'release-keystore.properties',
    'release.properties', 'secrets.properties', 'doctors-import.local.csv',
    'id_rsa', 'id_ed25519', 'id_ecdsa',
}
PRIVATE_SUFFIXES = {
    '.jks', '.keystore', '.p12', '.pfx', '.pem', '.key', '.p8', '.linux-key',
    '.rpb', '.srjoin', '.srdraft', '.rushdbackup', '.rushdbak',
    '.db', '.sqlite', '.sqlite3', '.sqlite3-journal', '.sqlite3-shm', '.sqlite3-wal',
}
PUBLIC_FIXTURES = {
    'android/app/src/androidTest/assets/interop/desktop.rpb',
    'android/app/src/androidTest/assets/interop/desktop.srjoin.json',
}
OBJECT_ID = re.compile(rb'(?:[0-9a-f]{40}|[0-9a-f]{64})')


def git(*arguments, data=None):
    return subprocess.run(['git', '--no-replace-objects', *arguments], input=data,
                          capture_output=True, check=True, timeout=45).stdout


def commit_ids(objects):
    if not objects:
        return {}
    expressions = b''.join(oid + b'^{commit}\n' for oid in objects)
    checks = git('cat-file', '--batch-check=%(objectname) %(objecttype)', data=expressions)
    return {oid: line.split()[0] for oid, line in zip(objects, checks.splitlines(), strict=True)
            if line.endswith(b' commit')}


def private_path(name):
    if name in PUBLIC_FIXTURES:
        return False
    path = PurePosixPath(name.lower())
    return (path.as_posix().startswith(PRIVATE_ROOTS)
            or bool(PRIVATE_DIRECTORIES.intersection(path.parts[:-1]))
            or path.name in PRIVATE_NAMES or path.suffix in PRIVATE_SUFFIXES
            or path.name.endswith(('.local.properties', '.srjoin.json'))
            or (path.name.startswith('.env') and path.name != '.env.example'))


def main(destination):
    incoming = set()
    previous = set()
    creates_ref = False
    for line in sys.stdin.buffer:
        _, local, _, remote = line.split()
        if not OBJECT_ID.fullmatch(local) or not OBJECT_ID.fullmatch(remote):
            raise ValueError('Invalid push object identity')
        if not local.strip(b'0'):
            continue
        incoming.add(local)
        if remote.strip(b'0'):
            previous.add(remote)
        else:
            creates_ref = True
    if not incoming:
        return 0
    if git('rev-parse', '--is-shallow-repository').strip() != b'false':
        raise ValueError('Shallow history')
    positive = commit_ids(sorted(incoming))
    if positive.keys() != incoming:
        raise ValueError('A pushed ref does not resolve to a commit')
    if creates_ref:
        # Git supplies no old object for a new ref. Use current destination refs,
        # not possibly stale remote-tracking refs from this checkout.
        advertised = git('ls-remote', '--refs', '--', destination)
        previous.update(line.split(b'\t', 1)[0] for line in advertised.splitlines())
        if not all(OBJECT_ID.fullmatch(oid) for oid in previous):
            raise ValueError('Invalid advertised object identity')
    negative = commit_ids(sorted(previous))
    revisions = [*sorted(set(positive.values())), *(b'^' + oid for oid in sorted(set(negative.values())))]
    names = git('log', '--stdin', '--format=', '--name-only', '-z', '--root',
                '--no-renames', '--diff-filter=AMT', '--diff-merges=first-parent',
                data=b'\n'.join(revisions) + b'\n')
    rejected = {name for name in names.split(b'\0') if name and private_path(os.fsdecode(name))}
    if rejected:
        print(f'Push refused: {len(rejected)} prohibited private path(s) in outgoing commits. '
              'Review the outgoing history locally.', file=sys.stderr)
        return 1
    os.execv(sys.executable, [sys.executable, '.github/scripts/check-repository.py'])


if __name__ == '__main__':
    try:
        sys.exit(main(sys.argv[1]))
    except (OSError, ValueError, subprocess.SubprocessError):
        sys.exit('Push path review incomplete. Check the destination and local Git history before retrying.')

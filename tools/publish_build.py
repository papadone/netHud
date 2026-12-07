#!/usr/bin/env python3
"""Publish an APK/checksum pair by one atomic generation-pointer replacement.

All writes happen before commit. Public filenames are stable relative symlinks.
On any pre-commit error the old pointer/pair remains unchanged. flock serializes
publishers on hosts without vps-heavy too. Do not edit the generated links.
"""
from contextlib import contextmanager
import fcntl
import hashlib
import os
import re
from pathlib import Path
import shutil
import sys
import tempfile


@contextmanager
def publication_lock(output):
    with (output / '.publish.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        yield


def publish(apk, output, variant, version=None):
    if variant not in ('dev', 'release'):
        raise ValueError('expected dev or release')
    if version is not None and not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', version):
        raise ValueError('expected semantic version without path components')
    channel = f'{version}-{variant}' if version else variant
    name = f'NetHUD-{channel}.apk'
    # Prepare the checksum before creating/changing ANY published result.
    checksum = hashlib.sha256(apk.read_bytes()).hexdigest() + '  ' + name + '\n'
    pointer = output / f'.{channel}-current'
    with publication_lock(output):
        public = [output / name, output / (name + '.sha256')]
        for path in public:
            expected = pointer.name + '/' + path.name
            if os.path.lexists(path) and (not path.is_symlink() or os.readlink(path) != expected):
                raise ValueError(f'refusing to replace unmanaged output: {path}')
        old = None
        if os.path.lexists(pointer):
            if not pointer.is_symlink():
                raise ValueError(f'not a generation pointer: {pointer}')
            old = os.readlink(pointer)
            if '/' in old or not old.startswith(f'.{channel}-build.'):
                raise ValueError('unexpected generation target')
        generation = Path(tempfile.mkdtemp(prefix=f'.{channel}-build.', dir=output))
        pending = generation / 'next'
        created = []
        committed = False
        try:
            shutil.copyfile(apk, generation / name)
            with (generation / (name + '.sha256')).open('x') as stream:
                stream.write(checksum)
                stream.flush()
                os.fsync(stream.fileno())
            with (generation / name).open('rb') as stream:
                os.fsync(stream.fileno())
            # Detect short/corrupt copies before publishing.
            if hashlib.sha256((generation / name).read_bytes()).hexdigest() != checksum.split()[0]:
                raise OSError('staged APK checksum mismatch')
            for path in public:
                if not os.path.lexists(path):
                    path.symlink_to(pointer.name + '/' + path.name)
                    created.append(path)
            pending.symlink_to(generation.name)
            os.replace(pending, pointer)  # sole commit point: pair switches together
            committed = True
        finally:
            if not committed:
                for path in created:
                    path.unlink()
                shutil.rmtree(generation)
        # Cleanup failure after commit must not misreport a failed publication.
        if old is not None:
            shutil.rmtree(output / old, ignore_errors=True)
    print(checksum.strip())


if __name__ == '__main__':
    publish(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3], sys.argv[4] if len(sys.argv) > 4 else None)

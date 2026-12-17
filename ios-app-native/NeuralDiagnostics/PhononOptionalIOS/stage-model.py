#!/usr/bin/env python3
"""Stage only the exact archive already verified by verify-phonon-coreml.py."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import shutil
import sys
import zipfile

EXPECTED = "10f3a99fd39256db44f826267ef21d78cca959b16c0554926344c09fde27b436"
source, dest = map(Path, sys.argv[1:])
with source.open('rb') as f:
    assert hashlib.file_digest(f, 'sha256').hexdigest() == EXPECTED
with zipfile.ZipFile(source) as archive:
    files = [f for f in archive.infolist() if not f.is_dir()]
    manifests = [f for f in files if PurePosixPath(f.filename).name == 'bundle.json']
    assert len(manifests) == 1
    manifest = manifests[0]
    prefix = manifest.filename[:-len('bundle.json')]
    assert len({f.filename for f in files}) == len(files)
    dest.mkdir()
    for f in files:
        assert f.filename.startswith(prefix)
        relative = PurePosixPath(f.filename[len(prefix):])
        assert not relative.is_absolute() and '..' not in relative.parts and '\\' not in str(relative)
        assert (f.external_attr >> 16) & 0o170000 != 0o120000
        out = dest.joinpath(*relative.parts)
        out.parent.mkdir(parents=True, exist_ok=True)
        with archive.open(f) as reader, out.open('xb') as writer:
            shutil.copyfileobj(reader, writer)
assert (dest / 'bundle.json').is_file()
print('PHONON_OPTIONAL_MODEL_STAGED', len(files))

#!/usr/bin/env python3
"""Stage only verified manifest files; never load the one known extra metadata file."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import shutil
import sys
import zipfile

EXPECTED = "10f3a99fd39256db44f826267ef21d78cca959b16c0554926344c09fde27b436"
SOURCE_SHA = "5fc9f76b68dbc15954ae39333efc1748003e996fcb913dc421e7da80fd48b329"
TEST_VOICES = {"Freya", "Zoey", "Harper", "Micah", "Miles"}
source, dest = map(Path, sys.argv[1:])
assert source.stat().st_size == 137096081
with source.open('rb') as f:
    assert hashlib.file_digest(f, 'sha256').hexdigest() == EXPECTED
with zipfile.ZipFile(source) as archive:
    files = [f for f in archive.infolist() if not f.is_dir()]
    assert len(files) <= 5000 and sum(f.file_size for f in files) <= 1024**3
    manifests = [f for f in files if PurePosixPath(f.filename).name == 'bundle.json']
    assert len(manifests) == 1 and manifests[0].file_size <= 4 * 1024**2
    manifest = manifests[0]
    prefix = manifest.filename[:-len('bundle.json')]
    indexed = {f.filename:f for f in files}
    assert len(indexed) == len(files)
    for f in files:
        assert f.filename.startswith(prefix)
        relative = PurePosixPath(f.filename[len(prefix):])
        assert not relative.is_absolute() and '..' not in relative.parts and chr(92) not in str(relative)
        assert (f.external_attr >> 16) & 0o170000 != 0o120000
    data = json.loads(archive.read(manifest))
    assert TEST_VOICES.issubset(data['voices']) and set(data['languages']) == {'en'}
    declared = set()
    for item in data['files']:
        name = prefix + item['path']
        assert name not in declared; declared.add(name)
        assert indexed[name].file_size == item['size']
        with archive.open(name) as stream:
            assert hashlib.file_digest(stream, 'sha256').hexdigest() == item['sha256']
    # The previously unknown file is now independently pinned; do not stage it.
    extra = set(indexed) - declared - {manifest.filename}
    assert extra == {prefix + 'source.json'}
    metadata = archive.read(prefix + 'source.json')
    assert len(metadata) == 202 and hashlib.sha256(metadata).hexdigest() == SOURCE_SHA
    print('PHONON_SOURCE_METADATA', json.dumps(json.loads(metadata), ensure_ascii=False))
    dest.mkdir()
    for name in sorted(declared | {manifest.filename}):
        f = indexed[name]
        relative = PurePosixPath(name[len(prefix):])
        out = dest.joinpath(*relative.parts)
        out.parent.mkdir(parents=True, exist_ok=True)
        with archive.open(f) as reader, out.open('xb') as writer:
            shutil.copyfileobj(reader, writer)
assert (dest / 'bundle.json').is_file() and not (dest / 'source.json').exists()
print('PHONON_OPTIONAL_MODEL_STAGED', len(declared), sorted(TEST_VOICES))

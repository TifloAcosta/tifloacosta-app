#!/usr/bin/env python3
"""Read-only inventory of the exact official public model archive, never stage it."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import sys
import urllib.request
import zipfile

URL = 'https://github.com/gradium-ai/xn-ptts/releases/download/v0.4.0/phonon-31m-en-coreml.zip'
EXPECTED_SHA = '10f3a99fd39256db44f826267ef21d78cca959b16c0554926344c09fde27b436'
SIZE = 137096081
root = Path(sys.argv[1]); root.mkdir()
archive = root / 'phonon.zip'; digest = hashlib.sha256(); size = 0
with urllib.request.urlopen(URL, timeout=90) as response, archive.open('xb') as out:
    assert response.geturl().startswith('https://')
    while chunk := response.read(1024 * 1024):
        size += len(chunk); assert size <= SIZE
        digest.update(chunk); out.write(chunk)
assert size == SIZE and digest.hexdigest() == EXPECTED_SHA
with zipfile.ZipFile(archive) as z:
    files = [f for f in z.infolist() if not f.is_dir()]
    assert len(files) <= 5000 and sum(f.file_size for f in files) <= 1024**3
    assert len({f.filename for f in files}) == len(files)
    for f in files:
        parts = PurePosixPath(f.filename)
        assert not parts.is_absolute() and '..' not in parts.parts and '\\' not in f.filename
        assert (f.external_attr >> 16) & 0o170000 != 0o120000
    manifests = [f for f in files if PurePosixPath(f.filename).name == 'bundle.json']
    assert len(manifests) == 1 and manifests[0].file_size <= 4 * 1024**2
    manifest = json.loads(z.read(manifests[0])); prefix = manifests[0].filename[:-len('bundle.json')]
    indexed = {f.filename:f for f in files}; declared = set()
    for item in manifest['files']:
        name = prefix + item['path']; assert name not in declared; declared.add(name)
        assert indexed[name].file_size == item['size']
        with z.open(name) as stream:
            assert hashlib.file_digest(stream, 'sha256').hexdigest() == item['sha256']
    extra = sorted(set(indexed) - declared - {manifests[0].filename})
    extra_inventory = []
    for name in extra:
        with z.open(name) as stream:
            extra_inventory.append({'name': name, 'size': indexed[name].file_size,
                                    'sha256': hashlib.file_digest(stream, 'sha256').hexdigest()})
    requested = {'freya', 'claire', 'lukas', 'sofia', 'lucas'}
    voices = sorted(manifest['voices']); casefold = {v.casefold():v for v in voices}
    report = {'scope':'archive inventory only: not distributable, not installed', 'archiveSHA256':EXPECTED_SHA,
              'manifestPath':manifests[0].filename, 'verifiedDeclaredFiles':len(declared),
              'undeclaredFiles':extra_inventory, 'officialVoices':voices,
              'languages':manifest['languages'], 'requestedCaseInsensitiveMapping':{v:casefold.get(v) for v in sorted(requested)},
              'voiceManifestType':type(manifest['voices']).__name__,
              'voiceManifest':manifest['voices']}
    (root/'audit.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
    print(json.dumps({k:v for k,v in report.items() if k != 'voiceManifest'},indent=2,ensure_ascii=False))

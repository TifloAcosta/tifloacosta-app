#!/usr/bin/env python3
"""Verify the official English Core ML bundle; never fetch gated models."""
import hashlib
import json
import pathlib
import sys
import urllib.request
import zipfile

URL = "https://github.com/gradium-ai/xn-ptts/releases/download/v0.4.0/phonon-31m-en-coreml.zip"
SIZE = 137096081
SHA = "10f3a99fd39256db44f826267ef21d78cca959b16c0554926344c09fde27b436"
VOICES = {"freya", "claire", "lukas", "sofia", "lucas"}

def main():
    root = pathlib.Path(sys.argv[1])
    root.mkdir()
    path = root / "phonon.zip"
    digest = hashlib.sha256()
    size = 0
    with urllib.request.urlopen(URL, timeout=90) as response, path.open("xb") as target:
        assert response.geturl().startswith("https://")
        while chunk := response.read(1024 * 1024):
            size += len(chunk)
            assert size <= SIZE
            digest.update(chunk)
            target.write(chunk)
    assert size == SIZE and digest.hexdigest() == SHA
    with zipfile.ZipFile(path) as archive:
        files = [f for f in archive.infolist() if not f.is_dir()]
        assert len(files) <= 5000 and sum(f.file_size for f in files) <= 1024**3
        assert len({f.filename for f in files}) == len(files)
        for f in files:
            parts = pathlib.PurePosixPath(f.filename)
            assert not parts.is_absolute() and ".." not in parts.parts and "\\" not in f.filename
            assert (f.external_attr >> 16) & 0o170000 != 0o120000
        manifests = [f for f in files if pathlib.PurePosixPath(f.filename).name == "bundle.json"]
        assert len(manifests) == 1 and manifests[0].file_size <= 4 * 1024**2
        manifest = json.loads(archive.read(manifests[0]))
        prefix = manifests[0].filename[:-len("bundle.json")]
        actual_voices = set(manifest["voices"])
        actual_languages = set(manifest["languages"])
        print(json.dumps({"officialVoices": sorted(actual_voices), "officialLanguages": sorted(actual_languages), "missingCatalogVoices": sorted(VOICES - actual_voices)}, ensure_ascii=False), flush=True)
        declared = set()
        for item in manifest["files"]:
            name = prefix + item["path"]
            assert name not in declared
            declared.add(name)
            with archive.open(name) as source:
                assert archive.getinfo(name).file_size == item["size"]
                assert hashlib.file_digest(source, "sha256").hexdigest() == item["sha256"]
        assert declared == {f.filename for f in files} - {manifests[0].filename}
    catalog = json.loads(pathlib.Path("ios-app-native/Resources/reader-neural-voice-catalog.json").read_text())
    voices = [v for v in catalog["voices"] if v["engine"] == "phonon-en"]
    assert {v["providerVoice"] for v in voices} == VOICES and len(voices) == 5
    assert all(v["providerLocale"] == "en-US" for v in voices)
    report = {"scope": "official archive and manifest only; no iOS synthesis or distribution approval", "archiveSHA256": SHA, "officialVoices": sorted(actual_voices), "officialLanguages": sorted(actual_languages), "missingCatalogVoices": sorted(VOICES - actual_voices), "verifiedFiles": len(declared)}
    (root / "report.json").write_text(json.dumps(report, indent=2))
    print(json.dumps(report), flush=True)
    assert VOICES <= actual_voices, "Missing requested voices: " + ", ".join(sorted(VOICES - actual_voices))
    assert actual_languages == {"en"}, "Unexpected model languages"
if __name__ == "__main__":
    main()

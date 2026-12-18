#!/usr/bin/env python3
"""Verify the exact, immutable Supertonic data and original license for an isolated Android diagnostic."""
import hashlib
import json
import pathlib
import subprocess
import sys

def fetch(url, target, size, digest):
    if not url.startswith("https://"):
        raise ValueError("Non-HTTPS asset")
    part = target.with_name(target.name + ".part")
    subprocess.run(["curl", "-fsSL", "--proto", "=https", "--proto-redir", "=https",
                    "--max-time", "240", "--max-filesize", str(size), url, "-o", str(part)], check=True)
    with part.open("rb") as stream:
        actual = hashlib.file_digest(stream, "sha256").hexdigest()
    if part.stat().st_size != size or actual != digest:
        part.unlink(missing_ok=True)
        raise ValueError("Pinned asset mismatch: " + target.name)
    part.replace(target)
    print("Verified", target.name, size, digest, flush=True)

if __name__ == "__main__":
    pins = json.loads(pathlib.Path(__file__).with_name("supertonic-pins.json").read_text())
    root = pathlib.Path(sys.argv[1])
    models = root / "models"
    models.mkdir(parents=True, exist_ok=False)
    assert len(pins["artifacts"]) == 7
    for row in pins["artifacts"]:
        assert pathlib.Path(row["local"]).name == row["local"] and pathlib.Path(row["remote"]).name == row["remote"]
        fetch(pins["base"] + row["remote"], models / row["local"], row["bytes"], row["sha256"])
    license_row = pins["license"]
    fetch(license_row["url"], root / "OpenRAIL-M.txt", license_row["bytes"], license_row["sha256"])
    print("Verified diagnostic model and original license. No distribution or acceptance implied.", flush=True)

#!/usr/bin/env python3
"""Stage pinned Magpie assets for an isolated Android diagnostic, never distribution.

No network call is performed unless invoked. The destination must be new.
The pinned official NVIDIA preparer is used for the diagnostic. All extracted
assets must match the independent iOS pins before they become visible.
"""
import argparse
import hashlib
import json
import os
import shutil
import pathlib
import re
import subprocess
import tarfile
import tempfile

HERE = pathlib.Path(__file__).resolve().parent


def verify_file(path, size, sha):
    if path.stat().st_size != size:
        raise ValueError(f"Incorrect size: {path.name}")
    with path.open("rb") as source:
        actual = hashlib.file_digest(source, "sha256").hexdigest()
    if actual != sha:
        raise ValueError(f"Incorrect SHA-256: {path.name}")


def basename(name):
    if pathlib.PurePosixPath(name).name != name or name in ("", ".", "..") or "\\" in name:
        raise ValueError("Invalid pinned filename")
    return name


def fetch(url, destination, size, byte_range=None):
    command = [
        "curl", "--fail", "--silent", "--show-error", "--location",
        "--proto", "=https", "--proto-redir", "=https",
        "--retry", "3", "--retry-delay", "10", "--retry-max-time", "180",
        "--max-time", "900", "--connect-timeout", "30",
        "--max-filesize", str(size), "--output", str(destination),
    ]
    if byte_range is not None:
        first, last = byte_range
        headers = destination.with_suffix(".headers")
        command += ["--range", f"{first}-{last}", "--dump-header", str(headers)]
    subprocess.run(command + [url], check=True)
    if destination.stat().st_size != size:
        raise ValueError("Unexpected response size")
    if byte_range is not None:
        blocks = re.split(r"\r?\n\r?\n", headers.read_text(encoding="iso-8859-1").strip())
        response = blocks[-1]
        if not re.match(r"HTTP/\S+\s+206(?:\s|$)", response):
            raise ValueError("Expected HTTP 206 from archive source")
        pattern = rf"^content-range:\s*bytes\s+{first}-{last}/(\d+)\s*$"
        content_range = re.search(pattern, response, flags=re.MULTILINE | re.IGNORECASE)
        if not content_range or int(content_range.group(1)) <= last:
            raise ValueError("Archive source returned a different byte range")


def extract_ranges(artifact, ranges, output):
    expected = {basename(m["name"]): m for m in artifact["members"]}
    if len(expected) != len(artifact["members"]):
        raise ValueError("Duplicate pinned member")
    digest = hashlib.sha256()
    total = 0
    for part in ranges:
        with part.open("rb") as source:
            while chunk := source.read(1024 * 1024):
                digest.update(chunk)
                total += len(chunk)
    if total != artifact["size"] or digest.hexdigest() != artifact["sha256"]:
        raise ValueError("Combined archive ranges do not match pin")
    output.mkdir()
    seen = set()
    for part, range_spec in zip(ranges, artifact["ranges"], strict=True):
        with tarfile.open(part, mode="r:") as archive:
            for item in archive:
                if item.isdir() and item.name in (".", "./"):
                    continue
                parts = pathlib.PurePosixPath(item.name).parts
                if len(parts) != 1:
                    raise ValueError("Unexpected archive path")
                name = basename(parts[0])
                if name == range_spec.get("stop_before"):
                    break
                if name not in expected or name in seen or not item.isfile():
                    raise ValueError(f"Unexpected archive member: {name}")
                pin = expected[name]
                if item.size != pin["size"]:
                    raise ValueError(f"Unexpected member size: {name}")
                source = archive.extractfile(item)
                if source is None:
                    raise ValueError("Missing archive member")
                with source, (output / name).open("xb") as target:
                    # A pinned member is small and cannot write outside this directory.
                    target.write(source.read(pin["size"]))
                    if source.read(1):
                        raise ValueError("Extra member data")
                verify_file(output / name, pin["size"], pin["sha256"])
                seen.add(name)
    if seen != set(expected):
        raise ValueError("Missing pinned tokenizer members")


def stage_raw_ranges(destination):
    document = json.loads((HERE / "magpie-model-pins.json").read_text())
    if document["upstreamRevision"] != "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8":
        raise ValueError("Unexpected pinned upstream revision")
    if destination.exists():
        raise FileExistsError("Use a new diagnostic destination")
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="magpie-stage-", dir=destination.parent) as temp:
        temp = pathlib.Path(temp)
        result = temp / "verified"
        result.mkdir()
        roles = set()
        for model in document["models"]:
            if not re.fullmatch(r"nvidia/[a-zA-Z0-9._-]+", model["repo"]):
                raise ValueError("Unexpected model repository")
            if not re.fullmatch(r"[a-f0-9]{40}", model["revision"]):
                raise ValueError("Unexpected revision")
            base = f"https://huggingface.co/{model['repo']}/resolve/{model['revision']}/"
            for artifact in model["artifacts"]:
                role = artifact["role"]
                if role in roles:
                    raise ValueError("Duplicate asset role")
                roles.add(role)
                filename = basename(artifact["filename"])
                url = base + filename
                if artifact["type"] == "file" and role in {"tts", "codec"}:
                    path = result / filename
                    fetch(url, path, artifact["size"])
                    verify_file(path, artifact["size"], artifact["sha256"])
                elif artifact["type"] == "tar-ranges" and role == "tokenizer":
                    ranges = []
                    for i, spec in enumerate(artifact["ranges"]):
                        first, last = spec["start"], spec["end"]
                        if not (0 <= first <= last and first % 512 == 0 and (last + 1) % 512 == 0):
                            raise ValueError("Invalid pinned TAR range")
                        part = temp / f"range-{i}.tar"
                        fetch(url, part, last - first + 1, (first, last))
                        ranges.append(part)
                    extract_ranges(artifact, ranges, result / basename(artifact["directory"]))
                else:
                    raise ValueError("Unexpected asset type")
                print(f"Verified Magpie {role} ({artifact['size']} downloaded bytes)", flush=True)
        if roles != {"tts", "codec", "tokenizer"}:
            raise ValueError("Incomplete Magpie assets")
        result.rename(destination)
    print("Magpie diagnostic assets verified; no distribution authorization.")


# Same official preparer and SHA-256 used by iOS diagnostic run 48126746280.
# Its tokenizer output is NOT necessarily identical to raw TAR members.
OFFICIAL_RELEASE = "nemo-speech-0.3.1-linux-x86_64-cpu"
OFFICIAL_URL = f"https://github.com/NVIDIA/NeMo-Speech.cpp/releases/download/v0.3.1/{OFFICIAL_RELEASE}.tar.gz"
OFFICIAL_SHA = "3613e32436ed8a760b6faafdb70121c53fe2a39341df33182fd946685d712e68"


def copy_verified(source, target, root, pin):
    if source.is_symlink() or not source.is_file() or not source.resolve().is_relative_to(root.resolve()):
        raise ValueError(f"Untrusted prepared file: {source.name}")
    verify_file(source, pin["size"], pin["sha256"])
    if target.exists():
        raise ValueError(f"Duplicate staged output: {target.name}")
    shutil.copyfile(source, target)
    verify_file(target, pin["size"], pin["sha256"])
    print(f"Verified Magpie {target.name} bytes={pin['size']} sha256={pin['sha256']}", flush=True)


def verify_prepared(document, model_root, output):
    if document["upstreamRevision"] != "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8":
        raise ValueError("Unexpected pinned upstream revision")
    roles = set()
    for model in document["models"]:
        if not re.fullmatch(r"nvidia/[a-zA-Z0-9._-]+", model["repo"]):
            raise ValueError("Unexpected model repository")
        if not re.fullmatch(r"[a-f0-9]{40}", model["revision"]):
            raise ValueError("Unexpected revision")
        source = model_root / model["repo"] / model["revision"]
        if not source.is_dir() or not source.resolve().is_relative_to(model_root.resolve()):
            raise ValueError("Missing or invalid prepared revision")
        for artifact in model["artifacts"]:
            role = artifact["role"]
            if role in roles:
                raise ValueError("Duplicate asset role")
            roles.add(role)
            if artifact["type"] == "file" and role in {"tts", "codec"}:
                name = basename(artifact["filename"])
                copy_verified(source / name, output / name, model_root, artifact)
            elif artifact["type"] == "tar-ranges" and role == "tokenizer":
                name = basename(artifact["directory"])
                members = {basename(m["name"]): m for m in artifact["members"]}
                if len(members) != len(artifact["members"]):
                    raise ValueError("Duplicate tokenizer pin")
                prepared = source / name
                if prepared.is_symlink() or not prepared.is_dir():
                    raise ValueError("Invalid prepared tokenizer directory")
                if {p.name for p in prepared.iterdir()} != set(members):
                    raise ValueError("Prepared tokenizer inventory differs from the independent iOS pin")
                (output / name).mkdir()
                for member, pin in members.items():
                    copy_verified(prepared / member, output / name / member, model_root, pin)
            else:
                raise ValueError("Unexpected asset type")
    if roles != {"tts", "codec", "tokenizer"}:
        raise ValueError("Incomplete Magpie assets")


def stage_official(destination):
    document = json.loads((HERE / "magpie-model-pins.json").read_text())
    if destination.exists():
        raise FileExistsError("Use a new diagnostic destination")
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="magpie-official-", dir=destination.parent) as temp:
        temp = pathlib.Path(temp)
        archive = temp / "runtime.tar.gz"
        subprocess.run(["curl","--fail","--silent","--show-error","--location",
            "--proto","=https","--proto-redir","=https","--connect-timeout","15",
            "--max-time","120","--max-filesize","30000000","--retry","3","--retry-delay","10",
            "--output",str(archive),OFFICIAL_URL], check=True)
        if archive.stat().st_size>30_000_000:
            raise ValueError("Official release exceeds its diagnostic size bound")
        with archive.open("rb") as f:
            if hashlib.file_digest(f,"sha256").hexdigest()!=OFFICIAL_SHA:
                raise ValueError("Official NVIDIA preparer release SHA-256 mismatch")
        runtime = temp / "runtime"
        runtime.mkdir()
        with tarfile.open(archive,mode="r:gz") as t:
            members=t.getmembers()
            if sum(m.size for m in members)>300_000_000:
                raise ValueError("Official runtime exceeds expansion bound")
            t.extractall(runtime,members=members,filter="data")
        cli = runtime / OFFICIAL_RELEASE / "bin" / "nemo-speech"
        if cli.is_symlink() or not cli.is_file() or not os.access(cli,os.X_OK):
            raise ValueError("Expected official preparer executable not found")
        model_root=temp/"models"
        model_root.mkdir()
        home=temp/"home"; home.mkdir()
        env={"PATH":"/usr/bin:/bin","HOME":str(home),"NEMO_SPEECH_MODEL_DIR":str(model_root),
             "HF_HUB_DISABLE_TELEMETRY":"1","OMP_NUM_THREADS":"2","OPENBLAS_NUM_THREADS":"2"}
        subprocess.run([str(cli),"pull","magpie"],env=env,cwd=temp,check=True,timeout=420)
        output=temp/"verified";output.mkdir()
        verify_prepared(document,model_root,output)
        output.rename(destination)
    print("MAGPIE_OFFICIAL_PREPARED_PINS_OK: verified exact model, codec and ten tokenizer members; diagnostic only.",flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=pathlib.Path)
    parser.add_argument("--raw-ranges",action="store_true",help="Strict unprocessed TAR diagnostic; known mismatches must fail")
    arguments=parser.parse_args()
    (stage_raw_ranges if arguments.raw_ranges else stage_official)(arguments.destination.resolve())

#!/usr/bin/env python3
"""Verify the independently reviewed 1.8 public package before any Play upload.
No credentials, uploads or synthetic review records are produced here.
"""
import hashlib
import json
import pathlib
import subprocess
import sys
import tempfile
import zipfile
import re
from importlib.machinery import SourceFileLoader

HERE = pathlib.Path(__file__).resolve().parent
candidate_check = SourceFileLoader("candidate_check", str(HERE / "check-android-neural18-candidate.py")).load_module()
review_module = SourceFileLoader("public_review", str(HERE.parent.parent /
    "android-native-prototype/neural-runtime-candidate/prepare-reviewed-public18.py")).load_module()
require = candidate_check.require

def reviewed_hashes(review_dir, catalog):
    """Validate real evidence with the same compiler that generates the registry."""
    with tempfile.TemporaryDirectory() as temp:
        review_module.prepare(review_dir, catalog, pathlib.Path(temp) / "registry.kt")
    review = json.loads((review_dir / "review.json").read_text(encoding="utf-8"))
    return {row[key] for row in review["engines"].values() for key in
            ("runtimeEvidence", "readingEvidence", "distributionEvidence")} | {
                item["evidenceSHA256"] for row in review["engines"].values()
                for item in row.get("additionalPackageLicenses", [])}

def verify_public_dex(dex, hashes):
    require(any(b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;" in d for d in dex),
            "Integrated runtime registry missing")
    require(any(b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18PublicApprovalRegistry;" in d for d in dex),
            "Independent reviewed public approval registry missing")
    require(not any(marker in d for d in dex for marker in (
                    b"Lcom/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry;",
                    b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18OwnerQARegistry;",
                    b"TIFLO_ANDROID18_OWNER_QA_NO_PUBLIC_APPROVAL")),
            "Diagnostic provider in public release")
    for marker in candidate_check.CONSENT_MARKERS:
        require(any(marker in d for d in dex), "Supertonic assent marker missing")
    require(bool(hashes) and all(any(h.encode("ascii") in d for d in dex) for h in hashes),
            "Reviewed engine evidence missing from compiled public registry")

def inspect(path, mapping, candidate, review, catalog):
    hashes = reviewed_hashes(review, catalog)
    candidate_check.checks.check_bundle(path, mapping)
    with zipfile.ZipFile(path) as aab:
        names = aab.namelist()
        require(len(names) == len(set(names)), "Duplicate bundle entries")
        for abi in candidate_check.checks.ABIS:
            libraries = list(candidate_check.LIBRARIES)
            if abi in candidate_check.MAGPIE_ABIS:
                libraries.append("libtiflo_magpie_jni.so")
            else:
                require(f"base/lib/{abi}/libtiflo_magpie_jni.so" not in names,
                        "Unexpected 32-bit Magpie runtime")
            for lib in libraries:
                entry = f"base/lib/{abi}/{lib}"
                require(entry in names, "Missing neural library: " + entry)
                data = aab.read(entry)
                candidate_check.checks.check_native(data, abi, lib)
                symbols = (candidate_check.SYMBOLS if lib == "libtiflo_neural_g2p.so" else
                           candidate_check.MAGPIE_SYMBOLS if lib == "libtiflo_magpie_jni.so" else ())
                if symbols:
                    with tempfile.TemporaryDirectory() as temp:
                        native = pathlib.Path(temp) / "native.so"
                        native.write_bytes(data)
                        found = subprocess.check_output(["readelf", "--dyn-syms", "--wide", native], text=True)
                        require(all(symbol in found for symbol in symbols), "Missing neural JNI methods: " + entry)
                        if lib == "libtiflo_magpie_jni.so":
                            dynamic = subprocess.check_output(["readelf", "-d", native], text=True)
                            needed = set(re.findall(r"Shared library: \[([^\]]+)\]", dynamic))
                            require(bool(needed) and needed <= {"libc.so","libm.so","libdl.so","liblog.so","libandroid.so","libz.so"}
                                    and not re.search(r"\((?:RPATH|RUNPATH)\)", dynamic),
                                    "Unexpected Magpie dependencies or search path")
        with zipfile.ZipFile(candidate / "kuromoji-ipadic.jar") as source:
            files = [name for name in source.namelist() if name.startswith("com/atilika/kuromoji/ipadic/")
                     and not name.endswith((".class", "/"))]
            require(bool(files), "No pinned IPADIC resources")
            for name in files:
                require("base/root/" + name in names and aab.read("base/root/" + name) == source.read(name),
                        "IPADIC resource missing or changed: " + name)
        for name in [n + ".txt" for n in candidate_check.NOTICES] + [n + ".pdf" for n in candidate_check.AGREEMENTS]:
            entry = "base/assets/" + name
            require(entry in names and aab.getinfo(entry).file_size > 0 and
                    aab.read(entry) == (candidate / "notices" / name).read_bytes(), "Missing or changed notice: " + name)
        for name, (size, digest) in candidate_check.LICENSE_PINS.items():
            data = aab.read("base/assets/" + name)
            require((size is None or size == len(data)) and hashlib.sha256(data).hexdigest() == digest,
                    "Pinned license or model-card bytes changed: " + name)
        require(aab.read("base/assets/nvidia-model-notice.txt") ==
                b"Licensed by NVIDIA Corporation under the NVIDIA Open Model License\n", "NVIDIA attribution changed")
        require(not any(name.endswith((".onnx", ".npz", ".gguf")) for name in names), "Unexpected bundled model weights")
        dex = [aab.read(n) for n in names if re.fullmatch(r"[^/]+/dex/classes(?:[0-9]+)?\.dex", n)]
        verify_public_dex(dex, hashes)
    print("Signed release structure: four engines, exact pinned notices, assent markers and verified public registry evidence present.")
    print("Structural validation only; independent physical and distribution reviews are required separately.")

if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "--review-only":
        reviewed_hashes(pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3]))
        print("Independent Android public review evidence verified; no upload.")
    elif len(sys.argv) == 6:
        inspect(*map(pathlib.Path, sys.argv[1:]))
    else:
        raise SystemExit("usage: --review-only REVIEW CATALOG | AAB MAPPING CANDIDATE REVIEW CATALOG")

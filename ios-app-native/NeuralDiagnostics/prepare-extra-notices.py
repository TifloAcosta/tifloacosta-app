#!/usr/bin/env python3
"""Stage additional exact upstream notices for review, not distribution approval.
Keep the existing 21-notice signed/unsigned validation contract unchanged.
This standalone audit writes to a new directory and never touches app files.
"""
import hashlib
import json
import pathlib
import sys
import tempfile
import urllib.request

GIT = [
    [
        "nemo-speech-license.txt",
        "NVIDIA/NeMo-Speech.cpp",
        "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
        "LICENSE",
        "a98019d81d0919b67368ec33e7c6d1f14462e885"
    ],
    [
        "nemo-speech-notice.txt",
        "NVIDIA/NeMo-Speech.cpp",
        "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
        "NOTICE",
        "15bc9a164ff325d043ceaf470dde5b87a0c204e0"
    ],
    [
        "nemo-speech-third-party-notices.txt",
        "NVIDIA/NeMo-Speech.cpp",
        "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
        "THIRD_PARTY_NOTICES.md",
        "9208b1cc32ed11fa0e9c247f959319d86cdeaff1"
    ],
    [
        "nemo-miniaudio-license.txt",
        "NVIDIA/NeMo-Speech.cpp",
        "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
        "third_party/miniaudio/LICENSE",
        "cdd48787dd152adfc926190c7b8b91d8000a1cc8"
    ],
    [
        "nemo-ggml-llama-license.txt",
        "ggml-org/llama.cpp",
        "bd4f514db14d87fded667787a7a963bfbaa98e89",
        "LICENSE",
        "e7dca554bcb802f98408383a864404e3aa4eacca"
    ],
    [
        "sentencepiece-license.txt",
        "google/sentencepiece",
        "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
        "LICENSE",
        "d645695673349e3947e8e5ae42332d0ac3164cd7"
    ],
    [
        "sentencepiece-absl-license.txt",
        "google/sentencepiece",
        "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
        "third_party/absl/LICENSE",
        "fef7d967815b508d2be5bfe3ded6b62ad302e90c"
    ],
    [
        "sentencepiece-protobuf-lite-license.txt",
        "google/sentencepiece",
        "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
        "third_party/protobuf-lite/LICENSE",
        "19b305b00060a774a9180fb916c14b49edb2008f"
    ],
    [
        "sentencepiece-darts-clone-license.txt",
        "google/sentencepiece",
        "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
        "third_party/darts_clone/LICENSE",
        "28203b3b2d937ad240a79425d6ffe15001d2a298"
    ],
    [
        "sentencepiece-esaxx-license.txt",
        "google/sentencepiece",
        "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
        "third_party/esaxx/LICENSE",
        "07394df7c3732d308872d5c64e337c8739e4c017"
    ],
    [
        "mediapipe-license.txt",
        "google-ai-edge/mediapipe",
        "dd1d0716a979cc3c94803df6c65c0cde3c53726e",
        "LICENSE",
        "0e03e3911e0ac02c72ed527b34efe250f0fb9bef"
    ]
    ,["speech-swift-license.txt","soniqo/speech-swift","e2fbb6d3de66ab5cb60440608ce1567e12778e87","LICENSE","8340a9931225e516119c90f53e09abfe8413dd6a"],
    ["pinyin-to-ipa-license.txt","stefantaubert/pinyin-to-ipa","8dfee4d37d18618ce44fbb6452f630b375beec19","LICENSE","b3f366e8240390e89f311346a2ab676133a322e9"],
    ["nemo-dictionary-source-license.txt","NVIDIA-NeMo/Speech","a6ad2e07411695f6bf8fb17522b8cf55288c36cd","LICENSE","f7657caa7914c73f23aaf46afc1c6872399b0b2e"],
    ["cmudict-license.txt","cmusphinx/cmudict","74790861f652b15e4ac49015a90074ad62a27690","LICENSE","81a0ae8ec00962d2ccce9f93c1dcb17d3cb57abb"],
    ["cmudict-attribution.txt","cmusphinx/cmudict","74790861f652b15e4ac49015a90074ad62a27690","README","ea3110304364dd43905fc3c5fb6d94bbb3544d6c"],
    ["moss-source-license.txt","OpenMOSS/MOSS-TTS-Nano","dc75ef90620157bc73cd2950614c79b4eba3ee01","LICENSE","f95ac2d6ec3449e33a18b54792e733a1701d6482"]
]
HF = [
    ["supertonic-openrail-m.txt", "https://huggingface.co/Supertone/supertonic-3/resolve/3cadd1ee6394adea1bd021217a0e650ede09a323/LICENSE", 15007, "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f"],
    ["kitten-model-card.txt", "https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/README.md", 250000, "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56"]
]

def fetch(url, limit):
    with urllib.request.urlopen(url, timeout=60) as response:
        if not response.geturl().startswith("https://"):
            raise ValueError("Non-HTTPS redirect")
        data = response.read(limit + 1)
    if not data or len(data) > limit:
        raise ValueError("Invalid notice length")
    return data

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: prepare-extra-notices.py NEW_DIRECTORY")
    target = pathlib.Path(sys.argv[1]).absolute()
    if target.exists() or target.is_symlink() or not target.parent.is_dir():
        raise ValueError("Use a new audit directory under an existing parent")
    evidence = []
    with tempfile.TemporaryDirectory(dir=target.parent) as temp:
        stage = pathlib.Path(temp) / "notices"
        stage.mkdir()
        def save(name, url, data, pin):
            (stage / name).write_bytes(data)
            evidence.append({"name": name, "source": url, "pin": pin, "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()})
        for name, repo, revision, path, digest in GIT:
            url = f"https://raw.githubusercontent.com/{repo}/{revision}/{path}"
            data = fetch(url, 1000000)
            if hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest() != digest:
                raise ValueError("Git blob mismatch: " + name)
            save(name, url, data, "git-blob:" + digest)
        for name, url, maximum, digest in HF:
            data = fetch(url, maximum)
            if (name == "supertonic-openrail-m.txt" and len(data) != maximum) or hashlib.sha256(data).hexdigest() != digest:
                raise ValueError("SHA-256 mismatch: " + name)
            save(name, url, data, "sha256:" + digest)
        (stage / "audit.json").write_text(json.dumps({"scope": "source notice evidence only; not license clearance", "files": evidence}, indent=2) + "\n", encoding="utf-8")
        stage.rename(target)
    print(f"{len(evidence)} pinned documents staged for review; existing distribution gates unchanged.")

if __name__ == "__main__":
    main()

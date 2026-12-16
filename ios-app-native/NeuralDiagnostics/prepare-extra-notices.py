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
    ["moss-source-license.txt","OpenMOSS/MOSS-TTS-Nano","dc75ef90620157bc73cd2950614c79b4eba3ee01","LICENSE","f95ac2d6ec3449e33a18b54792e733a1701d6482"],
    ["mediapipe-litert-license.txt","google-ai-edge/LiteRT","f3c8f18acbf1563e0f8f91d1d0b69f872d45202b","LICENSE","261eeb9e9f8b2b4b0d119366dda99c6fd7d35c64"],
    ["mediapipe-litert-lm-license.txt","google-ai-edge/LiteRT-LM","903455d18d7705e9d35c59198cb67b7d50172860","LICENSE","261eeb9e9f8b2b4b0d119366dda99c6fd7d35c64"],
    ["mediapipe-xnnpack-license.txt","google/XNNPACK","53a1797ba4360cbde068f2a984652be0f0b7b6fe","LICENSE","aa0e3666823dc336c360c27d8d10abf5efd9c252"],
    ["mediapipe-abseil-license.txt","abseil/abseil-cpp","20260526.0","LICENSE","ccd61dcfe3dbcdf77a72794d7794b1e112a39e0b"],
    ["mediapipe-protobuf-license.txt","protocolbuffers/protobuf","v6.31.1","LICENSE","19b305b00060a774a9180fb916c14b49edb2008f"],
    ["mediapipe-re2-license.txt","google/re2","2025-11-05","LICENSE","09e5ec1c74c187adc8fde6c74308c3492ef31f77"],
    ["mediapipe-cpuinfo-license.txt","pytorch/cpuinfo","ea6b9f1bb6e1001d8b21574d5bc78ddef62e499d","LICENSE","3f9a4f020cec01f29e5b9dce6630e02d82f2118d"],
    ["mediapipe-pthreadpool-license.txt","google/pthreadpool","02460584c6092e527c8b89f7df4de143d70e801f","LICENSE","27aa856e421b97959e3454523ce7108601f31677"],
    ["mediapipe-fp16-license.txt","Maratyszcza/FP16","4dfe081cf6bcd15db339cf2680b9281b8451eeb3","LICENSE","eabec6c86a3c7117090954b3756012b37b7c3786"],
    ["mediapipe-zlib-license.txt","madler/zlib","v1.3.1","LICENSE","ab8ee6f71428c3e4646b12b64ad387cde33462e5"],
    ["mediapipe-sentencepiece-license.txt","google/sentencepiece","v0.1.96","LICENSE","d645695673349e3947e8e5ae42332d0ac3164cd7"],
    ["mediapipe-miniaudio-license.txt","mackron/miniaudio","0.11.22","LICENSE","2f9423addfe68aa01449ba885d56d832f04b5e8e"],
    ["mediapipe-stb-license.txt","nothings/stb","2c980bb59875b0d32144a71867fbdebb2f77cd20","LICENSE","a77ae91f3ec0abb0028c9d9bd8d34d880b454d38"],
    ["mediapipe-nlohmann-json-license.txt","nlohmann/json","v3.12.0","LICENSE.MIT","a1dacc8dbbd907c4b622ff1f08e279c27465dcbc"],
    ["mediapipe-kissfft-license.txt","mborgerding/kissfft","131.1.0","COPYING","6b4b622e7bd7053be8531deaf4242603bca4c85b"],
    ["mediapipe-audio-tools-license.txt","google/multichannel-audio-tools","e7d26a79405983039bc84760a202b80d6ab16ca8","LICENSE","6245b2d5a46c0b3aa30c242d47863267568f28c8"],
    ["mediapipe-glog-license.txt","google/glog","v0.6.0","COPYING","38396b580b37b961f2fc72b254de161cbafdc060"],
    ["mediapipe-safeint-license.txt","dcleblanc/SafeInt","72f0745e26091af6d1186fd91426377f16688ba7","LICENSE","c75738365bb7f66f8c360437f9dbdd1cccec13a0"],
    ["mediapipe-opencv-ios-source-license.txt","opencv/opencv","4.5.3","LICENSE","d645695673349e3947e8e5ae42332d0ac3164cd7"],
    ["mediapipe-opencv-ios-binary-license.txt","opencv/opencv","3.2.0","LICENSE","fce70d71355380fc5125d22286639893f6f67754"],
    ["mediapipe-gflags-license.txt","gflags/gflags","v2.2.2","COPYING.txt","d15b0c24134de8ce0185ac22cb2dd96e23911fab"],
    ["mediapipe-flatbuffers-license.txt","google/flatbuffers","595bf0007ab1929570c7671f091313c8fc20644e","LICENSE","d645695673349e3947e8e5ae42332d0ac3164cd7"],
    ["mediapipe-opencv-5-1-license.txt","opencv/opencv","5.1.0","LICENSE","d645695673349e3947e8e5ae42332d0ac3164cd7"],
    ["mediapipe-eigen-mpl-license.txt","eigen-mirror/eigen","ea13a98decd497a8c5588fb5de71b57bcf10d864","COPYING.MPL2","ee6256cdb62a765749a71aae3abea32884301cd1"],
    ["mediapipe-eigen-bsd-license.txt","eigen-mirror/eigen","ea13a98decd497a8c5588fb5de71b57bcf10d864","COPYING.BSD","8964ddfdd0effc65e8dd90ea1d8c411efb30e5fd"],
    ["mediapipe-eigen-readme.txt","eigen-mirror/eigen","ea13a98decd497a8c5588fb5de71b57bcf10d864","README.md","ed957c22b045c07e72d32419cf8924d9c11351b0"]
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
        source_notice = "Eigen — source code availability (Mozilla Public License 2.0)\nThe published MediaPipe source configuration identifies Eigen revision ea13a98decd497a8c5588fb5de71b57bcf10d864. The corresponding upstream source at that revision is available at no charge:\nhttps://gitlab.com/libeigen/eigen/-/archive/ea13a98decd497a8c5588fb5de71b57bcf10d864/eigen-ea13a98decd497a8c5588fb5de71b57bcf10d864.tar.gz\nMirror: https://github.com/eigen-mirror/eigen/tree/ea13a98decd497a8c5588fb5de71b57bcf10d864\nLicense text: mediapipe-eigen-mpl-license.txt and mediapipe-eigen-bsd-license.txt.\nThe upstream SDK binary's full source correspondence still requires review. This is a notice of source availability for the identified source pin, not a claim about unpublished vendor changes.\n".encode("utf-8")
        save("mediapipe-eigen-source.txt", "https://gitlab.com/libeigen/eigen/-/tree/ea13a98decd497a8c5588fb5de71b57bcf10d864", source_notice, "local-source-availability-notice")
        pffft = pathlib.Path(__file__).with_name("PFFFT-Verified-Source-Notice.txt").read_bytes()
        if hashlib.sha256(pffft).hexdigest() != "fa1d658f23900c4e402f184574a0cba131b1b6f67a1580857033c3314c3a24d3":
            raise ValueError("PFFFT exact license header mismatch")
        save("mediapipe-pffft-license.txt", "https://bitbucket.org/jpommier/pffft/src/7c3b5a7dc510a0f513b9c5b6dc5b56f7aeeda422/", pffft, "sha256:fa1d658f23900c4e402f184574a0cba131b1b6f67a1580857033c3314c3a24d3")
        (stage / "audit.json").write_text(json.dumps({"scope": "source notice evidence only; not license clearance", "files": evidence}, indent=2) + "\n", encoding="utf-8")
        stage.rename(target)
    print(f"{len(evidence)} pinned documents staged for review; existing distribution gates unchanged.")

if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Check the real minified AAB for the integrated four-engine candidate.
Does not certify distribution, activation, recognition or physical playback.
"""
import pathlib
import hashlib
import re
import subprocess
import sys
import tempfile
import zipfile

from importlib.machinery import SourceFileLoader

# Reuse the previously verified ELF ABI/alignment check.
checks = SourceFileLoader("bundle_checks", str(pathlib.Path(__file__).with_name(
    "check-android-parity-bundle.py"))).load_module()
LIBRARIES = ("libonnxruntime.so", "libsherpa-onnx-c-api.so", "libsherpa-onnx-cxx-api.so",
             "libsherpa-onnx-jni.so", "libtiflo_neural_g2p.so")
SYMBOLS = tuple(
    "Java_com_tifloacosta_nativeprototype_" + class_name + "_" + method
    for class_name, methods in (("ReaderNeuralNativeG2P", ("openNative", "inferNative", "closeNative")),
                                ("ReaderNeuralKittenNative", ("openNative", "renderNative", "closeNative")))
    for method in methods
)
NOTICES = ("g2p-license", "g2p-licenses", "g2p-notice", "hclust-cpp-license",
    "kaldi-decoder-license", "kaldi-hmm-gmm-license", "kaldi-native-fbank-license",
    "kaldi-native-io-license", "kaldifst-license", "kissfft-bsd-license",
    "kissfft-copying-license", "kissfft-unlicense-license", "kokoro-license",
    "kokoro-original-readme", "kokoro-original-voices", "onnxruntime-license",
    "onnxruntime-third-party-notices", "openfst-license", "sherpa-license",
    "simple-sentencepiece-license", "utf8proc-license", "supertonic-openrail-m",
    "kitten-model-card", "KittenML-Attribution", "kuromoji-license", "kuromoji-notice",
    "kuromoji-contributors", "kuromoji-ipadic-notice", "nemo-speech-license", "nemo-speech-notice",
    "nemo-speech-third-party-notices", "nemo-miniaudio-license", "nemo-ggml-llama-license",
    "sentencepiece-license", "sentencepiece-absl-license", "sentencepiece-protobuf-lite-license",
    "sentencepiece-darts-clone-license", "sentencepiece-esaxx-license", "nemo-dictionary-source-license",
    "cmudict-license", "cmudict-attribution", "magpie-tts-model-card", "magpie-codec-model-card",
    "nvidia-open-model-license-2025", "nvidia-open-model-license-2024",
    "nvidia-trustworthy-ai-terms", "nvidia-model-notice")
MAGPIE_SYMBOLS = tuple("Java_com_tifloacosta_nativeprototype_ReaderNeuralMagpieNative_"+method
                      for method in ("createNative","renderNative","closeNative"))
MAGPIE_ABIS = ("arm64-v8a","x86_64")
AGREEMENTS = ("nvidia-open-model-license-2025","nvidia-open-model-license-2024","nvidia-trustworthy-ai-terms")
def require(value, message):
    if not value:
        raise ValueError(message)

def main(path, mapping, candidate):
    checks.check_bundle(path, mapping)
    with zipfile.ZipFile(path) as bundle:
        names = bundle.namelist()
        for abi in checks.ABIS:
            for library in LIBRARIES:
                entry = f"base/lib/{abi}/{library}"
                require(names.count(entry) == 1, f"Missing or duplicated {entry}")
                data = bundle.read(entry)
                checks.check_native(data, abi, library)
                if library == "libtiflo_neural_g2p.so":
                    with tempfile.TemporaryDirectory() as temp:
                        file = pathlib.Path(temp) / "jni.so"
                        file.write_bytes(data)
                        symbols = subprocess.check_output(["readelf", "--dyn-syms", "--wide", file], text=True)
                    require(all(symbol in symbols for symbol in SYMBOLS), f"JNI methods missing for {abi}")
        for abi in checks.ABIS:
            entry=f"base/lib/{abi}/libtiflo_magpie_jni.so"
            if abi not in MAGPIE_ABIS:
                require(entry not in names, f"Unexpected 32-bit Magpie runtime: {abi}")
                continue
            require(names.count(entry)==1,f"Missing Magpie JNI bridge: {abi}")
            data=bundle.read(entry)
            checks.check_native(data,abi,"libtiflo_magpie_jni.so")
            with tempfile.TemporaryDirectory() as temp:
                file=pathlib.Path(temp)/"magpie.so"
                file.write_bytes(data)
                symbols=subprocess.check_output(["readelf","--dyn-syms","--wide",file],text=True)
                dynamic=subprocess.check_output(["readelf","-d",file],text=True)
            require(all(symbol in symbols for symbol in MAGPIE_SYMBOLS),f"Magpie JNI methods missing: {abi}")
            needed=set(re.findall(r"Shared library: \[([^\]]+)\]",dynamic))
            require(bool(needed) and needed <= {"libc.so","libm.so","libdl.so","liblog.so","libandroid.so","libz.so"}, f"Unexpected Magpie shared dependencies: {abi}: {needed}")
            require(not re.search(r"\((?:RPATH|RUNPATH)\)",dynamic),f"Magpie dynamic search path: {abi}")
        # Kuromoji resolves the exact IPADIC resources by relative classpath.
        # Compare each non-class resource's bytes against the pinned source JAR.
        with zipfile.ZipFile(candidate/"kuromoji-ipadic.jar") as source:
            files=[name for name in source.namelist() if name.startswith("com/atilika/kuromoji/ipadic/")
                   and not name.endswith((".class","/"))]
            require(bool(files),"No IPADIC resources in pinned JAR")
            for item in files:
                entry="base/root/"+item
                require(entry in names and hashlib.sha256(bundle.read(entry)).digest()==hashlib.sha256(source.read(item)).digest(),
                        "IPADIC resource missing or changed: "+item)
        for notice in NOTICES:
            entry = "base/assets/" + notice + ".txt"
            require(entry in names and bundle.getinfo(entry).file_size > 0, f"Missing notice {notice}")
            require(bundle.read(entry)==(candidate/"notices"/(notice+".txt")).read_bytes(),f"Changed notice {notice}")
        for agreement in AGREEMENTS:
            entry="base/assets/"+agreement+".pdf"
            require(entry in names and bundle.read(entry)==(candidate/"notices"/(agreement+".pdf")).read_bytes(),
                    "Missing original PDF agreement: "+agreement)
        require(not any(name.endswith((".onnx", ".npz", ".gguf")) for name in names), "Model weights accidentally bundled")
        dex = [bundle.read(name) for name in names if name.startswith("base/dex/") and name.endswith(".dex")]
        public = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;"
        development = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry;"
        require(any(public in data for data in dex), "Integrated runtime registry missing")
        require(not any(development in data for data in dex), "Debug-only approval provider in release")
        reviewed = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18PublicApprovalRegistry;"
        # A diagnostic bundle must not acquire even a reviewed public provider.
        require(not any(reviewed in data for data in dex), "Public approval provider in diagnostic package")
    print(f"Four-engine candidate: four ABIs for Sherpa, two 64-bit ABIs for Magpie, exact IPADIC resources, {len(NOTICES)} notice texts and three original agreements; debug approval provider absent.")
    print("DIAGNOSTIC ONLY: no public neural approvals, no model data, no upload.")

if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3]))

#!/usr/bin/env python3
"""Check the real minified AAB for the integrated three-engine candidate.
Does not certify distribution, activation, recognition or physical playback.
"""
import pathlib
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
    "kitten-model-card", "KittenML-Attribution")
def require(value, message):
    if not value:
        raise ValueError(message)

def main(path, mapping):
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
        for notice in NOTICES:
            entry = "base/assets/" + notice + ".txt"
            require(entry in names and bundle.getinfo(entry).file_size > 0, f"Missing notice {notice}")
        require(not any(name.endswith((".onnx", ".npz", ".gguf")) for name in names), "Model weights accidentally bundled")
        dex = [bundle.read(name) for name in names if name.startswith("base/dex/") and name.endswith(".dex")]
        public = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;"
        development = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry;"
        require(any(public in data for data in dex), "Integrated runtime registry missing")
        require(not any(development in data for data in dex), "Debug-only approval provider in release")
    print("Three-engine candidate, four ABIs, six JNI symbols, 24 notice texts; debug approval provider absent.")
    print("DIAGNOSTIC ONLY: no public neural approvals, no model data, no upload.")

if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]))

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
# Verify independent upstream pins against the final bundle, not just against
# the staging directory (which could contain the same accidental substitution).
LICENSE_PINS = {
    "supertonic-openrail-m.txt": (15007, "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f"),
    "kitten-model-card.txt": (None, "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56"),
    "magpie-tts-model-card.txt": (31738, "a819e61bcc4b1f39372e0085b7b90ef128eb8eb764cca2dc39f63895384eb1fa"),
    "magpie-codec-model-card.txt": (13074, "80c494428488c0c5823b52b0c87efed0f2f48d53087cb27e38b76e4aa8f0608e"),
    "nvidia-open-model-license-2025.pdf": (79005, "4d2fb590aa9b30c47f2058bff17291df7fa2aa0c1bd775a20703da9bb267cfab"),
    "nvidia-open-model-license-2024.pdf": (151612, "396d7de220f6b0e6fcfe33836f1b99a9943769b97c56330444f8efe1b441f607"),
    "nvidia-trustworthy-ai-terms.pdf": (179137, "18c09faa73a1521d9e68b4e1daff9a8380ced481b061ab6d1e3ffdffb1da91bd"),
    "nvidia-open-model-license-2025.txt": (10224, "53626f5acb0fabd3d95dbfe3c04f17758e46f2ad6d286f0f18151edca53a1792"),
    "nvidia-open-model-license-2024.txt": (8720, "4baa161b4651680abab2530d0014345ba95e92d9a57d76b1c142f74a70a77018"),
    "nvidia-trustworthy-ai-terms.txt": (975, "91be275e18f0f0921cc93ca3a7275804b33641c3932068333506ea005ef67670"),
}
CONSENT_MARKERS = (
    b"reader-supertonic-license-receipt", b"supertonic-openrail-m.txt",
    b"0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f",
    b"Acepto la licencia y sus restricciones de uso",
    b"I accept the license and its use restrictions",
)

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
            require(names.count(entry)==1 and bundle.getinfo(entry).file_size > 0, f"Missing or duplicated notice {notice}")
            require(bundle.read(entry)==(candidate/"notices"/(notice+".txt")).read_bytes(),f"Changed notice {notice}")
        for agreement in AGREEMENTS:
            entry="base/assets/"+agreement+".pdf"
            require(names.count(entry)==1, "Missing or duplicated original PDF agreement: "+agreement)
            require(bundle.read(entry)==(candidate/"notices"/(agreement+".pdf")).read_bytes(),
                    "Missing original PDF agreement or changed contents: "+agreement)
        for name,(size,digest) in LICENSE_PINS.items():
            entry="base/assets/"+name
            require(names.count(entry)==1, "Missing or duplicated pinned license: "+name)
            data=bundle.read(entry)
            require((size is None or len(data)==size) and hashlib.sha256(data).hexdigest()==digest,
                    "Pinned license or model-card bytes changed: "+name)
        require(bundle.read("base/assets/nvidia-model-notice.txt")==
                b"Licensed by NVIDIA Corporation under the NVIDIA Open Model License\n",
                "NVIDIA attribution changed")
        require(not any(name.endswith((".onnx", ".npz", ".gguf")) for name in names), "Model weights accidentally bundled")
        dex = [bundle.read(name) for name in names if name.startswith("base/dex/") and name.endswith(".dex")]
        public = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;"
        development = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry;"
        require(any(public in data for data in dex), "Integrated runtime registry missing")
        require(not any(development in data for data in dex), "Debug-only approval provider in release")
        reviewed = b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18PublicApprovalRegistry;"
        # A diagnostic bundle must not acquire even a reviewed public provider.
        require(not any(reviewed in data for data in dex), "Public approval provider in diagnostic package")
        # DEX literals surviving minification are a structural check only, not
        # evidence that the actual user assent interaction works on a device.
        for marker in CONSENT_MARKERS:
            require(any(marker in data for data in dex), "Supertonic assent marker missing: "+marker.decode("ascii"))
    print(f"Four-engine candidate: four ABIs for Sherpa, two 64-bit ABIs for Magpie, exact IPADIC resources, {len(NOTICES)} notice texts and three original agreements; debug approval provider absent.")
    print("Pinned legal documents, NVIDIA attribution and Supertonic assent literals retained.")
    print("DIAGNOSTIC ONLY: no public neural approvals, no model data, no upload.")

if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3]))

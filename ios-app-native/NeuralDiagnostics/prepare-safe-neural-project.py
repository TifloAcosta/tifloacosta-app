#!/usr/bin/env python3
"""Unsigned 86-voice diagnostic, preserving the original 98-voice branch.

This produces no release review, signing identity, distribution or Apple upload.
Use actual Magpie libraries; do not build, link or stage the excluded engines.
"""
import argparse
import collections
import json
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
COUNTS = {"kokoro": 50, "supertonic3": 19, "kitten-pico-es": 4, "magpie": 13}
EXCLUDED = {"phonon-en": 5, "moss-nano": 7}
ARCHIVES = (
    "src/tts/magpietts/libnemo_speech_tts.a",
    "src/tts/preproc/libnemo_speech_tts_preproc.a",
    "src/common/libnemo_speech_common.a",
    "src/runtime/ggml/libnemo_speech_runtime_ggml.a",
    "ggml/src/libggml.a",
    "ggml/src/libggml-cpu.a",
    "ggml/src/ggml-blas/libggml-blas.a",
    "ggml/src/libggml-base.a",
)
FORBIDDEN = ("MediaPipe", "TIFLO_MOSS_DIAGNOSTIC", "TIFLO_PHONON_LITERT_DIAGNOSTIC",
             "SentencePiece.xcframework", "moss-pins.json", "MossIOS/", "TIFLO_NEURAL_INTERNAL_BETA",
             "TIFLO_NEURAL_JOINT_DIAGNOSTIC")

def safe_catalog(data):
    doc=json.loads(data)
    voices=doc["voices"]
    counts=collections.Counter(v["engine"] for v in voices)
    if counts != COUNTS | EXCLUDED or len({v["id"] for v in voices}) != 98:
        raise ValueError("Unexpected source catalog")
    if any(v["id"].partition(":")[0] != v["engine"] for v in voices):
        raise ValueError("Mismatched voice ID")
    if {e["id"] for e in doc["engines"]} != set(COUNTS | EXCLUDED):
        raise ValueError("Unexpected source engines")
    doc["voices"]=[v for v in voices if v["engine"] in COUNTS]
    doc["engines"]=[e for e in doc["engines"] if e["id"] in COUNTS]
    # The catalog formerly described the Android/LiteRT route. This diagnostic
    # actually uses the independently verified ONNX/Sherpa Kokoro implementation.
    kokoro=next(e for e in doc["engines"] if e["id"]=="kokoro")
    kokoro["route"]["iosRuntime"]="Sherpa 2.0.4 / ONNX Runtime 1.28.2"
    kokoro["model"]={"bytes":158664887,"scope":"bundle"}
    doc["revision"]="2026-12-17-ios-safe-diagnostic"
    # Keep the purpose contract required by ReaderNeuralCatalog.decode.
    if doc["purpose"] != "research-inventory-not-download-catalog":
        raise ValueError("Unexpected catalog purpose")
    if collections.Counter(v["engine"] for v in doc["voices"]) != COUNTS:
        raise ValueError("Incorrect safe catalog")
    if sum(bool(v.get("preview")) for v in doc["voices"]) != 35:
        raise ValueError("Unexpected preview count")
    return doc

def transform(source, magpie):
    def once(old,new):
        nonlocal source
        if source.count(old)!=1:
            raise ValueError("Unexpected spec anchor: "+old)
        source=source.replace(old,new,1)
    once("name: TifloAcostaNativeNeuralCandidate","name: TifloAcostaNeuralSafeDiagnostic")
    source=source.replace("com.tifloacosta.neuralcandidate","com.tifloacosta.diagnostic.neuralsafe")
    once("      - path: Resources/reader-neural-voice-catalog.json\n",
         "      - path: NeuralSafeDiagnosticBuild/reader-neural-voice-catalog.json\n")
    # These are source exclusions as well as absent compilation flags. No SDK
    # package or native library for the postponed engines is added.
    once("verify-phonon-coreml.py]", "verify-phonon-coreml.py, ReaderNeuralMossAdapter.swift, ReaderNeuralPhononLiteRTAdapter.swift, ReaderNeuralPhononLiteRTEngine.swift, ReaderNeuralInternalBetaRegistry.swift]")
    once("      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n",
         "      - path: NeuralDiagnostics/KokoroPinnedFrontend\n"
         "      - path: NeuralDiagnostics/KokoroReaderIOS/App/ReaderNeuralKokoroExtendedFrontend.swift\n"
         "      - path: NeuralDiagnostics/MagpieBridge.cpp\n"
         "      - path: NeuralDiagnostics/MagpieRuntimeBridge.h\n"
         "      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n")
    once("        SWIFT_OBJC_BRIDGING_HEADER: NeuralRuntimeCandidate/Candidate-Bridging.h",
         "        SWIFT_OBJC_BRIDGING_HEADER: NeuralRuntimeCandidate/Candidate-Bridging.h\n"
         "        GCC_PREPROCESSOR_DEFINITIONS: '$(inherited) TIFLO_MAGPIE_DIAGNOSTIC=1'")
    once("TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC'",
         "TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC TIFLO_MAGPIE_DIAGNOSTIC TIFLO_KOKORO_EXTENDED_DIAGNOSTIC TIFLO_NEURAL_SAFE_DIAGNOSTIC'")
    def append_setting(key, extra):
        nonlocal source
        prefix="        "+key+': "'
        lines=source.splitlines(keepends=True)
        indexes=[i for i,line in enumerate(lines) if line.startswith(prefix)]
        if len(indexes)!=1 or not lines[indexes[0]].endswith('"\n'):
            raise ValueError("Unexpected linker setting "+key)
        i=indexes[0]
        lines[i]=lines[i][:-2]+extra+'"\n'
        source="".join(lines)
    def quote(path):
        value=str(path)
        if any(c in value for c in ('"', "'", "\n", "\r", "$", "\\")):
            raise ValueError("Unsafe generated build path")
        return ' \\"'+value+'\\"'
    append_setting("HEADER_SEARCH_PATHS",quote(magpie/"nemo"/"include"))
    append_setting("OTHER_LDFLAGS","".join(quote(magpie/"build"/p) for p in ARCHIVES)
                   +" -Wl,-u,_tiflo_magpie_create -Wl,-u,_tiflo_magpie_render -Wl,-u,_tiflo_magpie_destroy")
    once('\nsettings:\n  base:\n    SWIFT_VERSION: "5.9"\n',
         '\nsettings:\n  base:\n    SWIFT_VERSION: "5.9"\n    MARKETING_VERSION: "1.7.3"\n    CURRENT_PROJECT_VERSION: "1"\n')
    app_build_dir="$(CONFIGURATION_TEMP_DIR)/TifloAcostaNative.build/DerivedSources"
    settings=[]
    for key in ("HEADER_SEARCH_PATHS", "GCC_PREPROCESSOR_DEFINITIONS"):
        (setting,)=(line for line in source.splitlines() if line.startswith("        "+key+":"))
        settings.append(setting.replace("$(DERIVED_FILE_DIR)",app_build_dir))
    source += """
  SafeNeuralTests:
    type: bundle.unit-test
    platform: iOS
    deploymentTarget: "17.0"
    sources:
      - NeuralDiagnostics/SafeNeuralIOS/Tests
    settings:
      base:
        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.diagnostic.neuralsafe.tests
        GENERATE_INFOPLIST_FILE: YES
        CODE_SIGNING_ALLOWED: NO
"""+"\n".join(settings)+"""
    dependencies:
      - target: TifloAcostaNative
schemes:
  SafeNeuralDiagnostic:
    build:
      targets:
        TifloAcostaNative: all
        SafeNeuralTests: [test]
    test:
      config: Release
      targets:
        - SafeNeuralTests
"""
    if any(x in source for x in FORBIDDEN):
        raise ValueError("Prohibited linkage, resource or release identity")
    if source.count("CODE_SIGNING_ALLOWED: NO")!=3 or "CODE_SIGNING_ALLOWED: YES" in source:
        raise ValueError("Unsafe signing setting")
    if "PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app\n" in source:
        raise ValueError("Public app identity forbidden")
    return source

def prepare(root,magpie):
    magpie=magpie.resolve()
    for path in [magpie/"build"/p for p in ARCHIVES]:
        if not path.is_file():
            raise ValueError("Missing linked archive: "+str(path))
        subprocess.run(["xcrun","lipo",str(path),"-verify_arch","arm64"],check=True)
    if not (magpie/"nemo/include/nemo_speech/tts.h").is_file():
        raise ValueError("Missing Magpie header")
    subprocess.run([sys.executable,str(root/"NeuralRuntimeCandidate/prepare-project.py")],check=True)
    original=(root/"Resources/reader-neural-voice-catalog.json").read_bytes()
    catalog=safe_catalog(original)
    spec=transform((root/"project-neural-candidate.yml").read_text(),magpie)
    output=root/"project-neural-safe-diagnostic.yml"
    dest=root/"NeuralSafeDiagnosticBuild"
    if output.exists() or dest.exists():
        raise ValueError("Use a clean checkout")
    dest.mkdir()
    (dest/"reader-neural-voice-catalog.json").write_text(json.dumps(catalog,ensure_ascii=False,indent=2)+"\n")
    output.write_text(spec)
    return output

if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("magpie",type=pathlib.Path)
    print(prepare(ROOT,parser.parse_args().magpie))

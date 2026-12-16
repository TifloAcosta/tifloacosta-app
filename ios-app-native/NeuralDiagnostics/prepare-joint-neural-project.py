#!/usr/bin/env python3
"""Generate a separate unsigned, device-only full-app link diagnostic.

Requires exact native libraries built by the isolated MOSS/Magpie scripts.
Never modifies the regular project, existing signed candidate or upload workflow.
"""
import pathlib
import subprocess
import sys

root=pathlib.Path(__file__).resolve().parents[1]
if len(sys.argv)!=3 and (len(sys.argv)!=4 or sys.argv[3]!="--simulator-test"):
    raise SystemExit("Usage: prepare-joint-neural-project.py MAGPIE_WORK MOSS_OUTPUT [--simulator-test]")
simulator_test=len(sys.argv)==4
magpie=pathlib.Path(sys.argv[1]).resolve()
moss=pathlib.Path(sys.argv[2]).resolve()
archives=[
    "src/tts/magpietts/libnemo_speech_tts.a",
    "src/tts/preproc/libnemo_speech_tts_preproc.a",
    "src/common/libnemo_speech_common.a",
    "src/runtime/ggml/libnemo_speech_runtime_ggml.a",
    "ggml/src/libggml.a",
    "ggml/src/libggml-cpu.a",
    "ggml/src/ggml-blas/libggml-blas.a",
    "ggml/src/libggml-base.a",
]
libs=[magpie/"build"/p for p in archives]
header=magpie/"nemo"/"include"/"nemo_speech"/"tts.h"
sp=moss/"SentencePiece.xcframework"
sp_headers=moss/"SentencePieceHeaders"
for file in libs+[header,sp/"Info.plist",sp_headers/"sentencepiece_processor.h"]:
    if not file.is_file():
        raise RuntimeError("Missing exact native build input: "+str(file))
for p in libs+[magpie/"nemo"/"include",sp,sp_headers]:
    if any(c in str(p) for c in ('"', "'", "\n", "\r", "$", "\\")):
        raise RuntimeError("Unsafe generated build path")
for p in libs:
    subprocess.run(["xcrun","lipo",str(p),"-verify_arch","arm64"],check=True)
subprocess.run([sys.executable,str(root/"NeuralRuntimeCandidate"/"prepare-project.py")],check=True)
source=(root/"project-neural-candidate.yml").read_text()
def once(old,new):
    global source
    if source.count(old)!=1:
        raise RuntimeError("Unexpected candidate spec shape: "+old)
    source=source.replace(old,new,1)
once("name: TifloAcostaNativeNeuralCandidate","name: TifloAcostaNeuralJointDiagnostic")
source=source.replace("com.tifloacosta.neuralcandidate","com.tifloacosta.diagnostic.neuraljoint")
once("packages:\n","packages:\n  MediaPipe:\n    url: https://github.com/google-ai-edge/mediapipe.git\n    revision: dd1d0716a979cc3c94803df6c65c0cde3c53726e\n")
once("      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n", """      - path: NeuralDiagnostics/KokoroPinnedFrontend
      - path: NeuralDiagnostics/KokoroReaderIOS/App/ReaderNeuralKokoroExtendedFrontend.swift
      - path: NeuralDiagnostics/MossIOS/MossIOSBridge.mm
      - path: NeuralDiagnostics/MossIOS/MossIOSBridge.h
      - path: NeuralDiagnostics/MossIOS/App/MossReaderProbe.swift
      - path: NeuralDiagnostics/MagpieBridge.cpp
      - path: NeuralDiagnostics/MagpieRuntimeBridge.h
      - path: NeuralDiagnostics/moss-pins.json
        buildPhase: resources
      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt
""")
once("        SWIFT_OBJC_BRIDGING_HEADER: NeuralRuntimeCandidate/Candidate-Bridging.h",
     "        SWIFT_OBJC_BRIDGING_HEADER: NeuralRuntimeCandidate/Candidate-Bridging.h\n"
     "        GCC_PREPROCESSOR_DEFINITIONS: '$(inherited) TIFLO_MOSS_DIAGNOSTIC=1 TIFLO_MAGPIE_DIAGNOSTIC=1'")
once("TIFLO_SUPERTONIC_DIAGNOSTIC TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC'",
     "TIFLO_SUPERTONIC_DIAGNOSTIC TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC TIFLO_MOSS_DIAGNOSTIC TIFLO_MAGPIE_DIAGNOSTIC TIFLO_PHONON_LITERT_DIAGNOSTIC TIFLO_KOKORO_EXTENDED_DIAGNOSTIC TIFLO_NEURAL_JOINT_DIAGNOSTIC'")
def append_setting(key, extra):
    global source
    prefix="        "+key+': "'
    lines=source.splitlines(keepends=True)
    matches=[i for i,line in enumerate(lines) if line.startswith(prefix)]
    if len(matches)!=1:
        raise RuntimeError("Unexpected setting "+key)
    i=matches[0]
    if not lines[i].endswith('"\n'):
        raise RuntimeError("Unexpected quoted setting")
    lines[i]=lines[i][:-2]+extra+'"\n'
    source="".join(lines)
# Existing settings already contain escaped quotes inside YAML double quotes.
append_setting("HEADER_SEARCH_PATHS", ' \\"'+str(magpie/"nemo"/"include")+'\\" \\"'+str(sp_headers)+'\\"')
append_setting("OTHER_LDFLAGS", "".join(' \\"'+str(p)+'\\"' for p in libs)
               +" -Wl,-u,_tiflo_magpie_create -Wl,-u,_tiflo_magpie_render -Wl,-u,_tiflo_magpie_destroy")
once("      - package: ORT\n        product: onnxruntime-ios\n",
     "      - package: ORT\n        product: onnxruntime-ios\n"
     "      - package: MediaPipe\n        product: MediaPipeTasksAudio\n"
     "      - framework: '"+str(sp)+"'\n        embed: false\n")
if source.count("CODE_SIGNING_ALLOWED: NO")!=2 or "CODE_SIGNING_ALLOWED: YES" in source:
    raise RuntimeError("Joint diagnostic must be unsigned")
if "PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.diagnostic.neuraljoint\n" not in source:
    raise RuntimeError("Wrong diagnostic bundle")
if "PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app\n" in source:
    raise RuntimeError("Public app identity forbidden")
if simulator_test:
    # Both the host app and share extension use these build settings in their
    # source-controlled Info.plists. A simulator install requires nonempty,
    # matching bundle versions. Diagnostic values only; never used for upload.
    once('\nsettings:\n  base:\n    SWIFT_VERSION: "5.9"\n', '\nsettings:\n  base:\n    SWIFT_VERSION: "5.9"\n    MARKETING_VERSION: "1.7.3"\n    CURRENT_PROJECT_VERSION: "1"\n')
    # Swift scans the app bridging header when XCTest imports the app module.
    app_build_dir = "$(CONFIGURATION_TEMP_DIR)/TifloAcostaNative.build/DerivedSources"
    app_settings = []
    for key in ("HEADER_SEARCH_PATHS", "GCC_PREPROCESSOR_DEFINITIONS"):
        prefix = "        " + key + ":"
        (setting,) = (line for line in source.splitlines() if line.startswith(prefix))
        app_settings.append(setting.replace("$(DERIVED_FILE_DIR)", app_build_dir))
    source += """
  JointNeuralTests:
    type: bundle.unit-test
    platform: iOS
    deploymentTarget: "17.0"
    sources:
      - NeuralDiagnostics/JointNeuralIOS/Tests
    settings:
      base:
        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.diagnostic.neuraljoint.tests
        GENERATE_INFOPLIST_FILE: YES
        CODE_SIGNING_ALLOWED: NO
""" + "\n".join(app_settings) + """
    dependencies:
      - target: TifloAcostaNative
schemes:
  JointNeuralDiagnostic:
    build:
      targets:
        TifloAcostaNative: all
        JointNeuralTests: [test]
    test:
      config: Release
      targets:
        - JointNeuralTests
"""
output=root/"project-neural-joint-diagnostic.yml"
output.write_text(source)
print(output)

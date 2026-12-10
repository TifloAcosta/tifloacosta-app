#!/usr/bin/env python3
"""Generate a separate XcodeGen development spec. Never change release spec."""
import pathlib,sys
root=pathlib.Path(__file__).resolve().parents[1]
source=(root/"project.yml").read_text()
def once(old,new):
    global source
    if source.count(old)!=1: raise RuntimeError("Unexpected XcodeGen spec shape: "+old)
    source=source.replace(old,new,1)
once("name: TifloAcostaNative","name: TifloAcostaNativeNeuralCandidate")
once("packages:\n","packages:\n  Sherpa:\n    url: https://github.com/k2-fsa/sherpa-onnx\n    exactVersion: 2.0.4\n  ORT:\n    url: https://github.com/csukuangfj/onnxruntime-libs\n    exactVersion: 1.28.2\n")
once("      - PDFEngine\n","      - PDFEngine\n      - path: NeuralRuntimeCandidate\n        excludes: [prepare-project.py, Candidate-Bridging.h, README.md, Notices]\n      - path: NeuralRuntimeCandidate/Notices\n        buildPhase: resources\n")
once("        SWIFT_OBJC_BRIDGING_HEADER: Sources/NativeCinemaCompression.h","        SWIFT_OBJC_BRIDGING_HEADER: NeuralRuntimeCandidate/Candidate-Bridging.h\n        CLANG_CXX_LANGUAGE_STANDARD: c++17\n        CLANG_ENABLE_MODULES: YES\n        OTHER_CPLUSPLUSFLAGS: '$(inherited) -fmodules -fcxx-modules'\n        SWIFT_ACTIVE_COMPILATION_CONDITIONS: '$(inherited) TIFLO_NEURAL_CANDIDATE'")
once("      - package: SwiftMP3\n","      - package: SwiftMP3\n      - package: Sherpa\n        product: sherpa-onnx\n      - package: ORT\n        product: onnxruntime-ios\n")
# Separate project name, app identifier and entitlements. This candidate
# must never be confused with the App Store configuration.
source=source.replace("com.tifloacosta.app","com.tifloacosta.neuralcandidate").replace("group.com.tifloacosta.app","group.com.tifloacosta.neuralcandidate")
source=source.replace('INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta"','INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta Prueba Neural"')
output=root/"project-neural-candidate.yml"
output.write_text(source)
print(output)

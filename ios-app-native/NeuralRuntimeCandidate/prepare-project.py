#!/usr/bin/env python3
"""Generate an isolated development or unsigned internal-validation spec. Never change release spec."""
import pathlib,sys
root=pathlib.Path(__file__).resolve().parents[1]
if sys.argv[1:] not in ([],["--internal-validation"]):
    raise SystemExit("Only --internal-validation is supported")
internal_validation="--internal-validation" in sys.argv
if internal_validation:
    notices=root/"NeuralRuntimeCandidate"/"Notices"
    if len(list(notices.glob("*.txt")))!=21:
        raise RuntimeError("Internal validation requires all 21 verified notices")
source=(root/"project.yml").read_text()
def once(old,new):
    global source
    if source.count(old)!=1: raise RuntimeError("Unexpected XcodeGen spec shape: "+old)
    source=source.replace(old,new,1)
once("name: TifloAcostaNative","name: TifloAcostaNativeNeuralInternalValidation" if internal_validation else "name: TifloAcostaNativeNeuralCandidate")
once("packages:\n","packages:\n  Sherpa:\n    url: https://github.com/k2-fsa/sherpa-onnx\n    exactVersion: 2.0.4\n  ORT:\n    url: https://github.com/csukuangfj/onnxruntime-libs\n    exactVersion: 1.28.2\n")
once("      - PDFEngine\n","      - PDFEngine\n      - path: NeuralRuntimeCandidate\n        excludes: [prepare-project.py, Candidate-Bridging.h, README.md, Notices]\n      - path: NeuralRuntimeCandidate/Notices\n        buildPhase: resources\n")
once("        SWIFT_OBJC_BRIDGING_HEADER: Sources/NativeCinemaCompression.h","        SWIFT_OBJC_BRIDGING_HEADER: NeuralRuntimeCandidate/Candidate-Bridging.h\n        CLANG_CXX_LANGUAGE_STANDARD: c++17\n        CLANG_ENABLE_MODULES: YES\n        OTHER_CPLUSPLUSFLAGS: '$(inherited) -fmodules -fcxx-modules'\n        SWIFT_ACTIVE_COMPILATION_CONDITIONS: '$(inherited) TIFLO_NEURAL_CANDIDATE'")
once("      - package: SwiftMP3\n","      - package: SwiftMP3\n      - package: Sherpa\n        product: sherpa-onnx\n      - package: ORT\n        product: onnxruntime-ios\n")
# Development keeps its separate identity. Internal validation preserves the
# real bundle ID and Release build shape, but remains unsigned and undistributed.
if not internal_validation:
    source=source.replace("com.tifloacosta.app","com.tifloacosta.neuralcandidate").replace("group.com.tifloacosta.app","group.com.tifloacosta.neuralcandidate")
    source=source.replace('INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta"','INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta Prueba Neural"')
else:
    if source.count("CODE_SIGNING_ALLOWED: NO")!=2:
        raise RuntimeError("Internal validation must remain unsigned")
    if "PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app\n" not in source:
        raise RuntimeError("Unexpected internal validation identity")
output=root/("project-neural-internal-validation.yml" if internal_validation else "project-neural-candidate.yml")
output.write_text(source)
print(output)

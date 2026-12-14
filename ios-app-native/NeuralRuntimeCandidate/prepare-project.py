#!/usr/bin/env python3
"""Generate isolated development, unsigned Release, or signed diagnostic specs."""
import os,pathlib,runpy,sys
root=pathlib.Path(__file__).resolve().parents[1]
if sys.argv[1:] not in ([],["--internal-validation"],["--internal-signing-validation"],["--with-phonon"]):
    raise SystemExit("Unsupported candidate configuration")
signing_validation="--internal-signing-validation" in sys.argv
with_phonon="--with-phonon" in sys.argv
internal_validation="--internal-validation" in sys.argv or signing_validation or with_phonon
if signing_validation and (os.environ.get("TIFLO_SIGNING_PREFLIGHT")!="1" or os.environ.get("TIFLO_NEURAL_SIGNING_DIAGNOSTIC")!="1"):
    raise RuntimeError("Signed neural candidate is a sign-only diagnostic, not an upload")
if internal_validation:
    notices=root/"NeuralRuntimeCandidate"/"Notices"
    if len(list(notices.glob("*.txt")))!=21:
        raise RuntimeError("Internal validation requires all 21 verified notices")
source=(root/"project.yml").read_text()
def once(old,new):
    global source
    if source.count(old)!=1: raise RuntimeError("Unexpected XcodeGen spec shape: "+old)
    source=source.replace(old,new,1)
project_name=("TifloAcostaNativeNeuralSigningValidation" if signing_validation else
              "TifloAcostaNativeNeuralInternalValidation" if internal_validation else "TifloAcostaNativeNeuralCandidate")
if with_phonon:
    diagnostic_spec=runpy.run_path(str(root/"scripts"/"generate-phonon-diagnostic.py"))["diagnostic_spec"]
    source=diagnostic_spec(source)
    once("name: TifloAcostaPhononDiagnostic\n","name: TifloAcostaNeuralPhononDiagnostic\n")
    # Keep both targets on the dedicated Phonon diagnostic identity.
else:
    once("name: TifloAcostaNative","name: "+project_name)
once("packages:\n","packages:\n  Sherpa:\n    url: https://github.com/k2-fsa/sherpa-onnx\n    exactVersion: 2.0.4\n  ORT:\n    url: https://github.com/csukuangfj/onnxruntime-libs\n    exactVersion: 1.28.2\n")
once("      - PDFEngine\n","      - PDFEngine\n      - path: NeuralRuntimeCandidate\n        excludes: [prepare-project.py, Candidate-Bridging.h, README.md, Notices, KittenML-Attribution.txt, verify-model-assets.py, verify-supertonic-sherpa.py, verify-phonon-coreml.py]\n      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n        buildPhase: resources\n      - path: NeuralRuntimeCandidate/Notices\n        buildPhase: resources\n")
once("        SWIFT_OBJC_BRIDGING_HEADER: Sources/NativeCinemaCompression.h","        SWIFT_OBJC_BRIDGING_HEADER: NeuralRuntimeCandidate/Candidate-Bridging.h\n        CLANG_CXX_LANGUAGE_STANDARD: c++17\n        CLANG_ENABLE_MODULES: YES\n        OTHER_CPLUSPLUSFLAGS: '$(inherited) -fmodules -fcxx-modules'\n        SWIFT_ACTIVE_COMPILATION_CONDITIONS: '$(inherited) TIFLO_NEURAL_CANDIDATE'")
once("      - package: SwiftMP3\n","      - package: SwiftMP3\n      - package: Sherpa\n        product: sherpa-onnx\n      - package: ORT\n        product: onnxruntime-ios\n")
# This flag is unavailable in signing-validation and distribution.
if not signing_validation:
    once("TIFLO_NEURAL_CANDIDATE'", "TIFLO_NEURAL_CANDIDATE TIFLO_SUPERTONIC_DIAGNOSTIC TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC'")
# Development keeps its separate identity. Internal validation preserves the
# real bundle ID and Release build shape, but remains unsigned and undistributed.
if not internal_validation:
    source=source.replace("com.tifloacosta.app","com.tifloacosta.neuralcandidate").replace("group.com.tifloacosta.app","group.com.tifloacosta.neuralcandidate")
    source=source.replace('INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta"','INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta Prueba Neural"')
else:
    if signing_validation:
        if source.count("CODE_SIGNING_ALLOWED: YES")!=2 or source.count("CODE_SIGN_STYLE: Manual")!=2:
            raise RuntimeError("Expected the two manually signed targets")
        for variable in ("IOS_PROFILE_APP_NAME","IOS_PROFILE_EXTENSION_NAME"):
            name=os.environ.get(variable)
            if not name or ('PROVISIONING_PROFILE_SPECIFIER: "'+name+'"') not in source:
                raise RuntimeError("Existing signing profile missing")
    elif source.count("CODE_SIGNING_ALLOWED: NO")!=2:
        raise RuntimeError("Unsigned internal validation must remain unsigned")
    expected_bundle="com.tifloacosta.diagnostic.phonon" if with_phonon else "com.tifloacosta.app"
    if f"PRODUCT_BUNDLE_IDENTIFIER: {expected_bundle}\n" not in source:
        raise RuntimeError("Unexpected internal validation identity")
output=root/("project-neural-phonon-diagnostic.yml" if with_phonon else
             "project-neural-signing-validation.yml" if signing_validation else
             "project-neural-internal-validation.yml" if internal_validation else "project-neural-candidate.yml")
output.write_text(source)
print(output)

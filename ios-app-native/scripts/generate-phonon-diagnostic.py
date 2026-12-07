#!/usr/bin/env python3
"""Generate a strictly diagnostic iOS 18 project, never modify project.yml."""
from pathlib import Path
import argparse

def diagnostic_spec(source: str) -> str:
    def replace_one(value, old, new):
        if value.count(old) != 1:
            raise ValueError("Unexpected project anchor: " + old)
        return value.replace(old, new, 1)
    if 'IPHONEOS_DEPLOYMENT_TARGET: "17.0"' not in source:
        raise ValueError("Expected standard iOS 17 deployment target")
    if "gradium-ai/xn-ptts" in source:
        raise ValueError("Standard project already links Phonon; review manually")
    result = replace_one(source, 'name: TifloAcostaNative\n', 'name: TifloAcostaPhononDiagnostic\n')
    result = replace_one(result, '    IPHONEOS_DEPLOYMENT_TARGET: "17.0"', '    IPHONEOS_DEPLOYMENT_TARGET: "18.0"')
    if result.count('    deploymentTarget: "17.0"') != 2:
        raise ValueError("Unexpected target list")
    result = result.replace('    deploymentTarget: "17.0"', '    deploymentTarget: "18.0"')
    result = replace_one(result, 'packages:\n', 'packages:\n  PhononSDK:\n    url: https://github.com/gradium-ai/xn-ptts.git\n    exactVersion: 0.4.0\n')
    result = replace_one(result, '      - package: SwiftMP3\n', '      - package: SwiftMP3\n      - package: PhononSDK\n        product: ptts\n')
    result = replace_one(result, '        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app\n', '        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.diagnostic.phonon\n')
    result = replace_one(result, '        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app.ShareExtension\n', '        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.diagnostic.phonon.ShareExtension\n')
    # Both targets must be unsigned. A dedicated bundle id avoids accidental
    # handoff as the shipping app, even if a future workflow changes.
    if result.count('CODE_SIGNING_ALLOWED: NO') != 2:
        raise ValueError("Diagnostic project must be unsigned")
    return result

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.output.resolve() == args.source.resolve():
        raise ValueError("Never overwrite the standard project")
    if args.output.parent.resolve() != args.source.parent.resolve():
        raise ValueError("Keep relative project paths in the same directory")
    args.output.open("x", encoding="utf-8").write(diagnostic_spec(args.source.read_text()))
if __name__ == "__main__":
    main()

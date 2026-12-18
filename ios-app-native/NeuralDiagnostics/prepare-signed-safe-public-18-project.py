#!/usr/bin/env python3
"""Prepare/sign-export safeguards for the public 1.8 candidate with 86 voices. No credentials or upload in this script."""
import argparse
import importlib.util
import os
from pathlib import Path, PurePosixPath
import plistlib
import re
import zipfile

ROOT=Path(__file__).resolve().parents[1]
ref=Path(__file__).with_name('prepare-reviewed-safe-public-18-project.py')
spec=importlib.util.spec_from_file_location('safe_review',ref)
gate=importlib.util.module_from_spec(spec);spec.loader.exec_module(gate)
static_spec=importlib.util.spec_from_file_location('static_neural',ROOT/'NeuralDiagnostics/remove-embedded-static-neural-frameworks.py')
static_neural=importlib.util.module_from_spec(static_spec);static_spec.loader.exec_module(static_neural)


def require_signing_environment(env, number):
    if (env.get('TIFLO_SIGNING_EXISTING_ONLY'),env.get('TIFLO_SAFE_PUBLIC18_MANUAL_RELEASE_ONLY'),env.get('TIFLO_IOS_MARKETING_VERSION'),env.get('TIFLO_IOS_BUILD_NUMBER')) != ('1','1','1.8',number):
        raise ValueError('Missing explicit existing-only public, manual-release signing context')
    if not re.fullmatch('[1-9][0-9]*',number): raise ValueError('Invalid build number')
    profiles=[env.get('IOS_PROFILE_APP_NAME'),env.get('IOS_PROFILE_EXTENSION_NAME')]
    if not all(isinstance(p,str) and re.fullmatch('[A-Za-z0-9_. -]{1,160}',p) for p in profiles) or profiles[0]==profiles[1]:
        raise ValueError('Existing distinct manual profiles required')
    return profiles


def signed_spec(source, number, env):
    profiles=require_signing_environment(env,number)
    if source.count('CODE_SIGNING_ALLOWED: NO')!=2 or 'CODE_SIGNING_ALLOWED: YES' in source: raise ValueError('Expected unsigned reviewed candidate')
    if 'TIFLO_NEURAL_SAFE_PUBLIC_18' not in source or any(x in source for x in gate.safe.FORBIDDEN) or any(x in source for x in ('TIFLO_NEURAL_SAFE_DIAGNOSTIC','TIFLO_NEURAL_SAFE_INTERNAL_BETA','TIFLO_NEURAL_INTERNAL_BETA')):
        raise ValueError('Wrong retained scope or unsafe diagnostic identity')
    if f'CURRENT_PROJECT_VERSION: "{number}"' not in source or 'MARKETING_VERSION: "1.8"' not in source:
        raise ValueError('Candidate number does not match current Apple plan')
    for bundle,profile in zip(('com.tifloacosta.app','com.tifloacosta.app.ShareExtension'),profiles):
        marker=f'        PRODUCT_BUNDLE_IDENTIFIER: {bundle}\n'
        if source.count(marker)!=1: raise ValueError('Unexpected bundle identifier')
        source=source.replace(marker,marker+'        DEVELOPMENT_TEAM: "3A8G8A62YZ"\n        CODE_SIGN_STYLE: Manual\n        CODE_SIGN_IDENTITY: "Apple Distribution"\n'+f'        PROVISIONING_PROFILE_SPECIFIER: "{profile}"\n')
    # Xcode's embed phase creates resource-free copies of the two static SDKs.
    # Run after embed and before app signing, without touching the actual linked code.
    anchor = '    postBuildScripts:\n'
    if source.count(anchor) != 1: raise ValueError('Missing unique post-build phase')
    source = source.replace(anchor, anchor +
        '      - name: Excluir copias de bibliotecas neuronales estaticas\n'
        '        script: |\n'
        '          set -euo pipefail\n'
        '          test "$PLATFORM_NAME" = iphoneos\n'
        '          map="$TARGET_TEMP_DIR/TifloAcostaNative-LinkMap-normal-arm64.txt"\n'
        '          test -f "$map"\n'
        '          test -d "$TIFLO_STATIC_ARTIFACTS_DIR"\n'
        '          python3 "$SRCROOT/NeuralDiagnostics/remove-embedded-static-neural-frameworks.py" --app "$TARGET_BUILD_DIR/$WRAPPER_NAME" --link-map "$map" --source-artifacts "$TIFLO_STATIC_ARTIFACTS_DIR"\n',1)
    return source.replace('CODE_SIGNING_ALLOWED: NO','CODE_SIGNING_ALLOWED: YES')


def prepare(root,review_dir,beta_review_dir,magpie,number,env=None):
    env=os.environ if env is None else env
    require_signing_environment(env,number)
    # The unsigned gate must verify all actual evidence, notices, catalog and exact native libraries first.
    project=gate.prepare(root,review_dir,beta_review_dir,magpie,number)
    final=signed_spec(project.read_text(),number,env)
    project.write_text(final,encoding='utf-8')
    return project


def prohibited_runtime_path(name):
    parts=PurePosixPath(name).parts
    low=[p.lower() for p in parts]
    if any((p.startswith('mediapipe') or p.startswith('phonon') or p.startswith('moss') or p.startswith('sentencepiece')) and p.endswith(('.framework','.xcframework','.dylib','.tflite','.onnx','.mlmodelc','.mlpackage')) for p in low): return True
    return low[-1] in {'moss-pins.json','browser_poc_manifest.json','phonon-coreml.zip'}


def verify_ipa(root,review_dir,beta_review_dir,ipa,number):
    root=Path(root)
    catalog=gate.catalog_bytes(gate.prior.read_regular(root/'Resources/reader-neural-voice-catalog.json'))
    reviewed=gate.validate_review(review_dir,beta_review_dir,catalog)
    notices=gate.prior.notice_inventory(root)
    with zipfile.ZipFile(ipa) as z:
        names=z.namelist()
        if len(set(names))!=len(names) or any(PurePosixPath(n).is_absolute() or '..' in PurePosixPath(n).parts for n in names): raise ValueError('Unsafe archive entries')
        apps=[n for n in names if re.fullmatch(r'Payload/[^/]+\.app/Info\.plist',n)]
        if len(apps)!=1: raise ValueError('Expected exactly one app')
        base=apps[0].removesuffix('Info.plist')
        static_neural.verify_ipa_names(names,base)
        exts=[n for n in names if re.fullmatch(re.escape(base)+r'PlugIns/[^/]+\.appex/Info\.plist',n)]
        if len(exts)!=1: raise ValueError('Expected exactly one share extension')
        for path,bundle in ((apps[0],'com.tifloacosta.app'),(exts[0],'com.tifloacosta.app.ShareExtension')):
            info=plistlib.loads(z.read(path))
            if (info.get('CFBundleIdentifier'),info.get('CFBundleShortVersionString'),str(info.get('CFBundleVersion')),info.get('MinimumOSVersion'))!=(bundle,'1.8',number,'17.0'):
                raise ValueError('Wrong app identity, version, build or deployment target: '+bundle)
        for name,data in {**notices,gate.EVIDENCE_NAME:reviewed,'reader-neural-voice-catalog.json':catalog}.items():
            entry=z.getinfo(base+name)
            if entry.file_size!=len(data) or z.read(entry)!=data: raise ValueError('Packaged review resource differs: '+name)
        if any(prohibited_runtime_path(n) for n in names if n.startswith(base)):
            raise ValueError('Excluded runtime or model found in actual IPA')
        if any(base+name in names for name in ('reader-neural-internal-evidence.json','reader-neural-safe-internal-evidence.json')):
            raise ValueError('Internal review resource found in public IPA')
    print(f'Exact 86-voice public scope, 35 previews, {len(notices)} notice files, and identity verified. Signature and Mach-O checks are independent.')


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='command',required=True)
    for command in ('review','prepare','verify-ipa'):
        q=sub.add_parser(command);q.add_argument('--review',type=Path,required=True);q.add_argument('--beta-review',type=Path,required=True)
        if command!='review':q.add_argument('--number',required=True)
        if command=='prepare':q.add_argument('--magpie',type=Path,required=True)
        if command=='verify-ipa':q.add_argument('--ipa',type=Path,required=True)
    a=p.parse_args()
    if a.command=='review':
        catalog=gate.catalog_bytes(gate.prior.read_regular(ROOT/'Resources/reader-neural-voice-catalog.json'))
        gate.validate_review(a.review,a.beta_review,catalog);print('Exact scope and evidence bytes verified, no signing or upload.')
    elif a.command=='prepare':print(prepare(ROOT,a.review,a.beta_review,a.magpie,a.number))
    else:verify_ipa(ROOT,a.review,a.beta_review,a.ipa,a.number)

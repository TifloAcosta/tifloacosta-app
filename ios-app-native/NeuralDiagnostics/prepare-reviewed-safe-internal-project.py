#!/usr/bin/env python3
"""Independent 86-voice internal review gate, unsigned only. No Apple upload."""
import argparse
import importlib.util
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]

def load(name, file):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(file))
    module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
    return module

safe = load('safe', 'prepare-safe-neural-project.py')
prior = load('prior', 'prepare-reviewed-internal-project.py')
COUNTS = dict(safe.COUNTS)
LICENSES = {'magpie': ['NVIDIA-Open-Model-License'] * 3}
CHECKS = {'retainedNativeLinkage', 'retainedLicenseNotices', 'excludedEngineAbsence', 'retainedRuntimeScope'}
EVIDENCE_NAME = 'reader-neural-safe-internal-evidence.json'
DIAGNOSTIC_COMMIT = '0b70ddc94f464a3261f52a84cf23c6a618cd5cf4'
DIAGNOSTIC_RUN = 50017483475


def catalog_bytes(source):
    catalog = safe.safe_catalog(source)
    catalog['revision'] = '2026-12-17-ios-safe-internal-1.7.3'
    return (json.dumps(catalog,ensure_ascii=False,indent=2)+'\n').encode('utf-8')


def validate_review(directory, catalog):
    directory = Path(directory)
    if directory.is_symlink(): raise ValueError('Review directory may not be a symlink')
    raw = prior.read_regular(directory/EVIDENCE_NAME,64*1024)
    data = json.loads(raw)
    if (data.get('schema'),data.get('version'),data.get('scope'),data.get('group')) != (1,'1.7.3','internal-testflight-86','Probadores TifloAcosta'):
        raise ValueError('Wrong independent internal scope')
    if data.get('diagnosticCommit') != DIAGNOSTIC_COMMIT or data.get('diagnosticRun') != DIAGNOSTIC_RUN:
        raise ValueError('Unverified diagnostic reference')
    if data.get('catalogSHA256') != prior.chash(catalog): raise ValueError('Catalog differs from reviewed 86-voice bytes')
    if set(data.get('engines',{})) != set(COUNTS) or set(data.get('scopeReviews',{})) != CHECKS:
        raise ValueError('Missing or extra reviewed scope')
    evidence = directory/'evidence'
    if evidence.is_symlink() or not evidence.is_dir(): raise ValueError('Missing regular evidence directory')
    checked = set()
    def verify(value):
        if not isinstance(value,str) or not re.fullmatch('[a-f0-9]{64}',value) or len(set(value)) < 2:
            raise ValueError('Invalid evidence digest')
        if value not in checked:
            if prior.chash(prior.read_regular(evidence/value)) != value: raise ValueError('Evidence hash mismatch')
            checked.add(value)
    for name,row in data['engines'].items():
        if row.get('status') != 'reviewed-internal': raise ValueError('Unreviewed engine '+name)
        for key in ('runtimeEvidence','readingEvidence','distributionEvidence'): verify(row.get(key))
        packages = row.get('additionalPackageLicenses',[])
        if [p.get('license') for p in packages] != LICENSES.get(name,[]): raise ValueError('Wrong package licenses '+name)
        for package in packages: verify(package.get('evidenceSHA256'))
    for name,row in data['scopeReviews'].items():
        if row.get('status') != 'reviewed-internal': raise ValueError('Unreviewed scope '+name)
        verify(row.get('evidenceSHA256'))
    # This gate verifies actual evidence files and exact bytes, not the substantive license conclusion.
    return raw


def transform_spec(source, magpie, number):
    if not re.fullmatch('[1-9][0-9]*',number): raise ValueError('Invalid build number')
    result = safe.transform(source,magpie)
    marker = '\n  SafeNeuralTests:\n'
    if result.count(marker) != 1: raise ValueError('Unexpected safe project')
    result = result.split(marker)[0]+'\n'
    def once(old,new):
        nonlocal result
        if result.count(old)!=1: raise ValueError('Unexpected safe anchor '+old)
        result=result.replace(old,new,1)
    once('name: TifloAcostaNeuralSafeDiagnostic','name: TifloAcostaNeuralSafeInternal')
    once("TIFLO_NEURAL_SAFE_DIAGNOSTIC'","TIFLO_NEURAL_SAFE_INTERNAL_BETA'")
    once('      - path: NeuralSafeDiagnosticBuild/reader-neural-voice-catalog.json\n',
         '      - path: NeuralSafeInternalBuild/reader-neural-voice-catalog.json\n')
    once('      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n',
         f'      - path: NeuralSafeInternalBuild/{EVIDENCE_NAME}\n        buildPhase: resources\n      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n')
    result=result.replace('com.tifloacosta.diagnostic.neuralsafe','com.tifloacosta.app')
    once('INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta Prueba Neural"','INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta"')
    once('CURRENT_PROJECT_VERSION: "1"',f'CURRENT_PROJECT_VERSION: "{number}"')
    once('        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app\n','        PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app\n        ASSETCATALOG_COMPILER_APPICON_NAME: "AppIcon"\n')
    if result.count('CODE_SIGNING_ALLOWED: NO')!=2 or 'CODE_SIGNING_ALLOWED: YES' in result:
        raise ValueError('Unsigned-only gate violated')
    if result.count('deploymentTarget: "17.0"')!=2 or any(x in result for x in safe.FORBIDDEN):
        raise ValueError('Compatibility or physical exclusion changed')
    if 'TIFLO_NEURAL_SAFE_DIAGNOSTIC' in result or 'com.tifloacosta.diagnostic' in result:
        raise ValueError('Diagnostic identity or registry remains')
    for required in ('group.com.tifloacosta.app','iCloud.com.tifloacosta.app','CloudDocuments','TIFLO_MAGPIE_DIAGNOSTIC','TIFLO_KOKORO_EXTENDED_DIAGNOSTIC'):
        if required not in result: raise ValueError('Missing retained configuration: '+required)
    return result


def prepare(root, review_dir, magpie, number):
    root = Path(root); magpie=Path(magpie).resolve()
    catalog = catalog_bytes(prior.read_regular(root/'Resources/reader-neural-voice-catalog.json'))
    reviewed = validate_review(review_dir,catalog)
    # Preserve complete existing accessible notices and original agreements.
    prior.notice_inventory(root)
    for lib in safe.ARCHIVES:
        path=magpie/'build'/lib
        if not path.is_file(): raise ValueError('Missing exact archive '+lib)
        subprocess.run(['xcrun','lipo',str(path),'-verify_arch','arm64'],check=True)
    if not (magpie/'nemo/include/nemo_speech/tts.h').is_file(): raise ValueError('Missing Magpie header')
    subprocess.run([sys.executable,str(root/'NeuralRuntimeCandidate/prepare-project.py')],check=True)
    spec=transform_spec((root/'project-neural-candidate.yml').read_text(),magpie,number)
    dest=root/'NeuralSafeInternalBuild'; project=root/'project-neural-safe-internal.yml'
    if dest.exists() or dest.is_symlink() or project.exists() or project.is_symlink(): raise ValueError('Use a clean checkout')
    dest.mkdir()
    try:
        (dest/'reader-neural-voice-catalog.json').write_bytes(catalog)
        (dest/EVIDENCE_NAME).write_bytes(reviewed)
        project.write_text(spec)
    except Exception:
        shutil.rmtree(dest); project.unlink(missing_ok=True); raise
    return project


if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--review-dir',type=Path,required=True)
    parser.add_argument('--magpie',type=Path,required=True)
    parser.add_argument('--number',required=True)
    args=parser.parse_args()
    print(prepare(ROOT,args.review_dir,args.magpie,args.number))

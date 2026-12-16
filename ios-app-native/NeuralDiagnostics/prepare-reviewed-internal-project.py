#!/usr/bin/env python3
"""Build a separate, reviewed internal 1.7.3 project spec. No archive or upload.

The former joint runtime configuration is the exact native linkage reference,
not a distribution approval. Do not generate any candidate until review
records and every referenced evidence blob are present and hash-verified.
"""
import argparse
import collections
import hashlib
import json
import os
import pathlib
import re
import shutil
import sys
import zipfile
import plistlib

ROOT = pathlib.Path(__file__).resolve().parents[1]
COUNTS = {"kokoro": 50, "phonon-en": 5, "supertonic3": 19,
          "kitten-pico-es": 4, "moss-nano": 7, "magpie": 13}
LICENSES = {"phonon-en": ["Apache-2.0"], "moss-nano": ["Apache-2.0"] * 2,
            "magpie": ["NVIDIA-Open-Model-License"] * 3}
CHECKS = {"mediaPipeBinaryNotices", "mossPresetRights"}
EVIDENCE_NAME = "reader-neural-internal-evidence.json"
NOTICE_ATTRIBUTION = "KittenML-Attribution.txt"
VERSION = "1.7.3"
GROUP = "Probadores TifloAcosta"


def chash(data):
    return hashlib.sha256(data).hexdigest()


def read_regular(path, maximum=32*1024*1024):
    if path.is_symlink() or not path.is_file() or path.stat().st_size not in range(1, maximum+1):
        raise ValueError("Missing or invalid exact input: " + path.name)
    return path.read_bytes()


def validate_catalog(data):
    doc=json.loads(data)
    voices=doc["voices"]
    ids=[v["id"] for v in voices]
    if len(voices)!=98 or len(set(ids))!=98 or collections.Counter(v["engine"] for v in voices)!=COUNTS:
        raise ValueError("The reviewed internal candidate requires the exact 98-voice scope")
    if any(v["id"].split(":")[0]!=v["engine"] or
           (v["engine"]=="kokoro" and (v.get("providerLocale")=="hi" or v["id"].split(":")[1] in {"hf_alpha","hf_beta","hm_omega","hm_psi"}))
           for v in voices):
        raise ValueError("Unreviewed or inconsistent catalog entry")
    if sum(bool(v.get("preview")) for v in voices)!=40:
        raise ValueError("Preview count differs from 40")
    return doc


def validate_review(directory):
    directory=pathlib.Path(directory)
    source=read_regular(directory/EVIDENCE_NAME, 64*1024)
    review=json.loads(source)
    if (review.get("schema"),review.get("version"),review.get("scope"),review.get("group")) != (1,VERSION,"internal-testflight",GROUP):
        raise ValueError("Wrong reviewed release scope")
    engines=review.get("engines", {})
    if set(engines)!=set(COUNTS):
        raise ValueError("Missing exact engine review")
    checked=set()
    def verify_digest(value):
        if not isinstance(value,str) or not re.fullmatch(r"[a-f0-9]{64}",value) or len(set(value))<2:
            raise ValueError("Invalid reviewed evidence digest")
        if value not in checked:
            directory_evidence=directory/"evidence"
            if directory_evidence.is_symlink():
                raise ValueError("Evidence directory must be local and regular")
            data=read_regular(directory_evidence/value)
            if chash(data)!=value:
                raise ValueError("Reviewed evidence hash mismatch")
            checked.add(value)
    for name,row in engines.items():
        if row.get("status")!="reviewed-internal":
            raise ValueError("Unreviewed engine: "+name)
        for key in ("runtimeEvidence","readingEvidence","distributionEvidence"):
            verify_digest(row.get(key))
        packages=row.get("additionalPackageLicenses",[])
        if [p.get("license") for p in packages]!=LICENSES.get(name,[]):
            raise ValueError("Wrong additional license inventory: "+name)
        for package in packages:
            verify_digest(package.get("evidenceSHA256"))
    reviews=review.get("remainingReleaseReviews",{})
    if set(reviews)!=CHECKS:
        raise ValueError("Explicit MediaPipe and MOSS reviews are required")
    for name,row in reviews.items():
        if row.get("status")!="reviewed-internal":
            raise ValueError("Missing reviewed release decision: "+name)
        verify_digest(row.get("evidenceSHA256"))
    # Evidence shape and actual bytes are verified, but a reviewer must still
    # determine substantive rights and runtime/reading acceptance independently.
    return source


def notice_inventory(root):
    root=pathlib.Path(root)
    screen=read_regular(root/"Sources/ReaderNeuralNotices.swift").decode("utf-8")
    match=re.search(r"private let files=(\[[^\n]+\])",screen)
    if not match:
        raise ValueError("Accessible notice inventory missing")
    names=json.loads(match.group(1))
    if len(names)<79 or len(names)!=len(set(names)):
        raise ValueError("Accessible notice inventory is incomplete")
    candidate=root/"NeuralRuntimeCandidate"
    staged=candidate/"Notices"
    expected={}
    for name in names:
        if not re.fullmatch(r"[\w-]+",name, re.ASCII):
            raise ValueError("Invalid notice resource name")
        filename=name+".txt"
        expected[filename]=read_regular(candidate/filename if filename==NOTICE_ATTRIBUTION else staged/filename)
        expected[filename].decode("utf-8")
    pins=json.loads(read_regular(root/"NeuralDiagnostics/nvidia-agreement-pins.json"))["documents"]
    if len(pins)!=3:
        raise ValueError("Missing original NVIDIA agreements")
    for pin in pins:
        filename=pin["name"]+".pdf"
        data=read_regular(staged/filename)
        if len(data)!=pin["pdfBytes"] or chash(data)!=pin["pdfSHA256"]:
            raise ValueError("Original NVIDIA agreement mismatch")
        expected[filename]=data
        filename=pin["name"]+".txt"
        data=expected[filename]
        if len(data)!=pin["textBytes"] or chash(data)!=pin["textSHA256"]:
            raise ValueError("Accessible NVIDIA agreement mismatch")
    if set(p.name for p in staged.iterdir() if p.suffix in {".txt",".pdf"}) != set(expected)-{NOTICE_ATTRIBUTION}:
        raise ValueError("Unreviewed or inaccessible extra notice in staging")
    return expected


def transform_spec(source, number, *, signed=False, app_profile=None, extension_profile=None):
    if not re.fullmatch(r"[1-9][0-9]*",number):
        raise ValueError("Invalid build number")
    if "JointNeuralTests:" in source or "TIFLO_NEURAL_INTERNAL_BETA" in source:
        raise ValueError("Only the device joint diagnostic spec is accepted")
    def once(old,new):
        nonlocal source
        if source.count(old)!=1:
            raise ValueError("Unexpected device joint spec: "+old)
        source=source.replace(old,new,1)
    once("name: TifloAcostaNeuralJointDiagnostic\n","name: TifloAcostaNativeNeuralInternalBeta\n")
    once("TIFLO_NEURAL_JOINT_DIAGNOSTIC'","TIFLO_NEURAL_INTERNAL_BETA'")
    once("      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n",
         "      - path: NeuralInternalBetaBuild/"+EVIDENCE_NAME+"\n        buildPhase: resources\n"
         "      - path: NeuralRuntimeCandidate/KittenML-Attribution.txt\n")
    if source.count("CODE_SIGNING_ALLOWED: NO")!=2 or "CODE_SIGNING_ALLOWED: YES" in source:
        raise ValueError("Input must be the unsigned joint diagnostic")
    source=source.replace("com.tifloacosta.diagnostic.neuraljoint","com.tifloacosta.app")
    once('INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta Prueba Neural"','INFOPLIST_KEY_CFBundleDisplayName: "TifloAcosta"')
    for identifier,profile in [("com.tifloacosta.app",app_profile),
                               ("com.tifloacosta.app.ShareExtension",extension_profile)]:
        settings=[f'        PRODUCT_BUNDLE_IDENTIFIER: {identifier}',
                  f'        MARKETING_VERSION: "{VERSION}"',
                  f'        CURRENT_PROJECT_VERSION: "{number}"']
        if signed:
            if not isinstance(profile,str) or not re.fullmatch(r"[A-Za-z0-9_. -]{1,160}",profile):
                raise ValueError("Existing manual signing profile required")
            settings += ['        DEVELOPMENT_TEAM: "3A8G8A62YZ"',
                         '        CODE_SIGN_STYLE: Manual',
                         '        CODE_SIGN_IDENTITY: "Apple Distribution"',
                         f'        PROVISIONING_PROFILE_SPECIFIER: "{profile}"']
        if identifier=="com.tifloacosta.app":
            settings.append('        ASSETCATALOG_COMPILER_APPICON_NAME: "AppIcon"')
        once(f"        PRODUCT_BUNDLE_IDENTIFIER: {identifier}\n","\n".join(settings)+"\n")
    if signed:
        source=source.replace("CODE_SIGNING_ALLOWED: NO","CODE_SIGNING_ALLOWED: YES")
    for required in ("group.com.tifloacosta.app","iCloud.com.tifloacosta.app","CloudDocuments",
                     "MediaPipeTasksAudio","SentencePiece.xcframework","TIFLO_MOSS_DIAGNOSTIC",
                     "TIFLO_MAGPIE_DIAGNOSTIC","TIFLO_PHONON_LITERT_DIAGNOSTIC",
                     "TIFLO_KOKORO_EXTENDED_DIAGNOSTIC"):
        if required not in source:
            raise ValueError("Missing original linkage or entitlement: "+required)
    if "com.tifloacosta.diagnostic.neuraljoint" in source or "TIFLO_NEURAL_JOINT_DIAGNOSTIC" in source:
        raise ValueError("Diagnostic identity or synthetic registry remains")
    return source


def prepare(root, review_dir, diagnostic_spec, number, *, signed=False, env=None):
    root=pathlib.Path(root)
    env=os.environ if env is None else env
    if signed and (env.get("TIFLO_SIGNING_EXISTING_ONLY")!="1" or
                   env.get("TIFLO_IOS_MARKETING_VERSION")!=VERSION or
                   env.get("TIFLO_IOS_BUILD_NUMBER")!=number):
        raise ValueError("Signed internal project requires the verified number and existing profiles")
    reviewed=validate_review(review_dir)
    validate_catalog(read_regular(root/"Resources/reader-neural-voice-catalog.json"))
    notice_inventory(root)
    output=transform_spec(read_regular(pathlib.Path(diagnostic_spec)).decode("utf-8"),number,signed=signed,
                          app_profile=env.get("IOS_PROFILE_APP_NAME"),extension_profile=env.get("IOS_PROFILE_EXTENSION_NAME"))
    # Explicit separate output. The source-controlled project and ordinary
    # unsigned/sign-only configurations never acquire the internal release flag.
    dest=root/"NeuralInternalBetaBuild"
    spec=root/"project-neural-internal-beta.yml"
    if dest.exists() or spec.exists() or dest.is_symlink() or spec.is_symlink():
        raise ValueError("Candidate output already exists; use a clean checkout")
    dest.mkdir()
    try:
        (dest/EVIDENCE_NAME).write_bytes(reviewed)
        spec.write_text(output,encoding="utf-8")
    except Exception:
        shutil.rmtree(dest)
        spec.unlink(missing_ok=True)
        raise
    return spec


def verify_ipa(root, review_dir, ipa, number):
    root=pathlib.Path(root)
    reviewed=validate_review(review_dir)
    catalog=read_regular(root/"Resources/reader-neural-voice-catalog.json")
    validate_catalog(catalog)
    notices=notice_inventory(root)
    with zipfile.ZipFile(ipa) as z:
        names=z.namelist()
        if len(names)!=len(set(names)) or any(pathlib.PurePosixPath(n).is_absolute() or ".." in pathlib.PurePosixPath(n).parts for n in names):
            raise ValueError("Unsafe or duplicate IPA entries")
        apps=[n for n in names if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist",n)]
        if len(apps)!=1:
            raise ValueError("Expected one main application")
        base=apps[0].removesuffix("Info.plist")
        exts=[n for n in names if n.startswith(base) and re.fullmatch(re.escape(base)+r"PlugIns/[^/]+\.appex/Info\.plist",n)]
        if len(exts)!=1:
            raise ValueError("Expected one share extension")
        for path,identifier in [(apps[0],"com.tifloacosta.app"),(exts[0],"com.tifloacosta.app.ShareExtension")]:
            info=plistlib.loads(z.read(path))
            if (info.get("CFBundleIdentifier"),info.get("CFBundleShortVersionString"),str(info.get("CFBundleVersion")))!=(identifier,VERSION,number):
                raise ValueError("Wrong candidate bundle, version or number")
        exact={**notices, EVIDENCE_NAME:reviewed, "reader-neural-voice-catalog.json":catalog,
               "moss-pins.json":read_regular(root/"NeuralDiagnostics/moss-pins.json")}
        for name,data in exact.items():
            entry=z.getinfo(base+name)
            if entry.file_size!=len(data) or z.read(entry)!=data:
                raise ValueError("Packaged resource differs from reviewed input: "+name)
        if base+"Frameworks/MediaPipeTasksCommon.framework/MediaPipeTasksCommon" not in names:
            raise ValueError("Required native MediaPipe Common framework missing")
    print(f"Candidate resource verification: 98 voices, 40 previews, {len(notices)} notice files, exact evidence.")
    # The existing verify-testflight-ipa.py must independently verify actual
    # signatures, entitlements, app group, iCloud, Drive config and localizations.


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    sub=parser.add_subparsers(dest="command",required=True)
    r=sub.add_parser("review")
    r.add_argument("--review",required=True)
    p=sub.add_parser("prepare")
    p.add_argument("--review",required=True)
    p.add_argument("--spec",required=True)
    p.add_argument("--number",required=True)
    p.add_argument("--signed",action="store_true")
    v=sub.add_parser("verify-ipa")
    v.add_argument("--review",required=True)
    v.add_argument("--ipa",required=True)
    v.add_argument("--number",required=True)
    args=parser.parse_args()
    if args.command=="review":
        validate_review(args.review)
        validate_catalog(read_regular(ROOT/"Resources/reader-neural-voice-catalog.json"))
        print("Exact review evidence and 98-voice catalog verified. No build or upload.")
    elif args.command=="prepare":
        print(prepare(ROOT,args.review,args.spec,args.number,signed=args.signed))
    else:
        verify_ipa(ROOT,args.review,args.ipa,args.number)


if __name__=="__main__":
    main()

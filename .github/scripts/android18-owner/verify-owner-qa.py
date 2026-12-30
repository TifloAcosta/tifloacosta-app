#!/usr/bin/env python3
"""Check the exact private owner APK before encrypted delivery; not device approval."""
import hashlib
import pathlib
import re
import sys
import zipfile
import subprocess
import tempfile
from importlib.machinery import SourceFileLoader

HERE=pathlib.Path(__file__).resolve().parent
checks=SourceFileLoader("candidate_check",str(HERE.parent/"check-android-neural18-candidate.py")).load_module()
require=checks.require
PACKAGE="com.tifloacosta.app.pruebas18"
LABEL="TifloAcosta Pruebas 1.8"
VERSION="1.8-owner-qa"
ABI="arm64-v8a"

def identity(badging, manifest):
    require(re.search(r"^package: name='com\.tifloacosta\.app\.pruebas18' .*versionName='1\.8-owner-qa'",badging,re.M),
            "Wrong package or version")
    require("application-label:'"+LABEL+"'" in badging,"Wrong independent application label")
    launchers=re.findall(r"^launchable-activity: name='([^']+)'\s+label='([^']*)'",badging,re.M)
    require(launchers==[("com.tifloacosta.nativeprototype.NativePrototypeActivity",LABEL)],"Wrong native launcher")
    require("com.tifloacosta.app.NativePushConsentReceiver" not in manifest,"Production push receiver present")
    require(not re.search(r'android:scheme[^\n]*="tifloacosta"',manifest),"Production OAuth callback present")
    require("android:sharedUserId" not in manifest,"Shared UID")
    require(re.search(r'android:allowBackup[^\n]*=\(type 0x12\)0x0\b',manifest),"Backup not disabled")
    authorities=re.findall(r'android:authorities[^\n]*="([^"]+)"',manifest)
    require(PACKAGE+".fileprovider" in authorities and PACKAGE+".readerprovider" in authorities,"Isolated providers missing")
    require(all(a.startswith(PACKAGE+".") for group in authorities for a in group.split(";")),
            "Non-isolated provider authority")
    require("android.intent.action.SEND" in manifest and "android.intent.action.SEND_MULTIPLE" in manifest,"Share handling missing")

def verify_dex(dex):
    require(bool(dex),"No DEX")
    for marker in (b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18OwnerQARegistry;",
                   b"TIFLO_ANDROID18_OWNER_QA_NO_PUBLIC_APPROVAL",
                   b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;",
                   PACKAGE.encode(), *checks.CONSENT_MARKERS):
        require(any(marker in data for data in dex),"Missing owner runtime or assent marker: "+marker.decode("ascii"))
    for forbidden in (b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18PublicApprovalRegistry;",
                      b"Lcom/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry;",
                      b"https://shazam-token.tifloacosta.com/v1/shazam/token"):
        require(not any(forbidden in data for data in dex),"Forbidden public/production marker")

def inspect(apk, candidate):
    with zipfile.ZipFile(apk) as bundle:
        names=bundle.namelist()
        require(len(names)==len(set(names)), "Duplicate APK entries")
        require(not any(n.startswith("lib/") and not n.startswith("lib/"+ABI+"/") for n in names),"Unexpected ABI")
        require(not any(n.endswith(("libsigx.so",".onnx",".npz",".gguf",".aar")) for n in names),
                "Protected SDK, raw archive or model weights accidentally bundled")
        for library in checks.LIBRARIES+("libtiflo_magpie_jni.so","libchromaprint.so","libptts_ffi.so"):
            name=f"lib/{ABI}/{library}"
            require(name in names,"Missing "+library)
            data=bundle.read(name)
            checks.checks.check_native(data, ABI, library)
            required=(checks.SYMBOLS if library=="libtiflo_neural_g2p.so" else
                      checks.MAGPIE_SYMBOLS if library=="libtiflo_magpie_jni.so" else ())
            if required:
                with tempfile.TemporaryDirectory() as temp:
                    lib=pathlib.Path(temp)/"native.so";lib.write_bytes(data)
                    symbols=subprocess.check_output(["readelf","--dyn-syms","--wide",lib],text=True)
                    require(all(s in symbols for s in required),"JNI methods missing: "+library)
        with zipfile.ZipFile(candidate/"kuromoji-ipadic.jar") as source:
            files=[name for name in source.namelist() if name.startswith("com/atilika/kuromoji/ipadic/")
                   and not name.endswith((".class","/"))]
            require(bool(files),"Pinned IPADIC resources missing")
            for name in files:
                require(name in names and bundle.read(name)==source.read(name),"IPADIC resource missing or changed")
        for name in [n+".txt" for n in checks.NOTICES]+[n+".pdf" for n in checks.AGREEMENTS]:
            entry="assets/"+name
            require(entry in names and bundle.getinfo(entry).file_size>0 and
                    bundle.read(entry)==(candidate/"notices"/name).read_bytes(),"Missing or changed notice: "+name)
        for name,(size,digest) in checks.LICENSE_PINS.items():
            data=bundle.read("assets/"+name)
            require((size is None or size==len(data)) and hashlib.sha256(data).hexdigest()==digest,
                    "Pinned license changed: "+name)
        require(bundle.read("assets/nvidia-model-notice.txt")==
                b"Licensed by NVIDIA Corporation under the NVIDIA Open Model License\n","NVIDIA attribution changed")
        verify_dex([bundle.read(name) for name in names if re.fullmatch(r"classes(?:[0-9]+)?\.dex",name)])
    print("Owner APK: four ARM64 runtimes, exact notice bytes, separate identity and assent; no protected SDK/public registry.")

if __name__=="__main__":
    apk,candidate,badging,manifest=map(pathlib.Path,sys.argv[1:])
    identity(badging.read_text(),manifest.read_text())
    inspect(apk,candidate)

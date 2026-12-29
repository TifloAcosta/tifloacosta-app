#!/usr/bin/env python3
"""Check an integrated release AAB, not a Play-signed or installed APK.

Report failures without exposing the SDK contents, credentials or manifest
values unrelated to the checks. R8's existing checkdiscard remains mandatory.
"""
import argparse
import pathlib
import re
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ANDROID = "{http://schemas.android.com/apk/res/android}"
ABIS = {"arm64-v8a": 183, "armeabi-v7a": 40, "x86_64": 62, "x86": 3}
LIBRARIES = ("libsigx.so", "libc++_shared.so", "libchromaprint.so")
OFFICE_PREFIX = b"Lorg/apache/poi/hmef/"


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def check_manifest(path):
    manifest = ET.parse(path).getroot()
    require(manifest.get("package") == "com.tifloacosta.app", "Not the official package")
    application = manifest.find("application")
    require(application is not None, "Application missing")
    launchers = []
    for element in application:
        if element.tag not in ("activity", "activity-alias"):
            continue
        for intent in element.findall("intent-filter"):
            actions = {x.get(ANDROID + "name") for x in intent.findall("action")}
            categories = {x.get(ANDROID + "name") for x in intent.findall("category")}
            if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in categories:
                launchers.append(element.get(ANDROID + "name"))
    require(launchers == ["com.tifloacosta.nativeprototype.NativePrototypeActivity"],
            "Expected one official native launcher")
    permissions = {x.get(ANDROID + "name"): x for x in manifest.findall("uses-permission")}
    microphone = permissions.get("android.permission.RECORD_AUDIO")
    require(microphone is not None, "ShazamKit microphone permission absent")
    maximum = microphone.get(ANDROID + "maxSdkVersion")
    require(maximum is None or int(maximum) >= 36, "ShazamKit microphone permission is disabled")
    require("android.permission.POST_NOTIFICATIONS" in permissions, "Notification permission absent")


def check_native(data, abi, name):
    require(len(data) >= 20 and data[:4] == b"\x7fELF" and data[5] == 1,
            f"Invalid ELF: {abi}/{name}")
    require(struct.unpack_from("<H", data, 18)[0] == ABIS[abi], f"Wrong ABI: {abi}/{name}")
    if abi in ("arm64-v8a", "x86_64"):
        with tempfile.TemporaryDirectory() as temp:
            path = pathlib.Path(temp) / "library.so"
            path.write_bytes(data)
            output = subprocess.run(["readelf", "-lW", str(path)], check=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True).stdout
        loads = [line.split() for line in output.splitlines() if line.lstrip().startswith("LOAD ")]
        require(bool(loads) and all(int(row[-1], 16) >= 16384 and
                int(row[1], 16) % 16384 == int(row[2], 16) % 16384 for row in loads),
                f"ELF segment not 16 KiB aligned: {abi}/{name}")


def check_bundle(path, mapping):
    require(mapping.is_file() and mapping.stat().st_size > 0, "R8 release mapping missing")
    # R8 checkdiscard is the primary guard; separately inspect the actual
    # package and mapping so a build alone cannot certify this vulnerable parser.
    with mapping.open(encoding="utf-8", errors="strict") as source:
        require(not any(line.startswith("org.apache.poi.hmef.") for line in source),
                "HMEF present in release R8 mapping")
    with zipfile.ZipFile(path) as bundle:
        names = bundle.namelist()
        require(len(names) == len(set(names)), "Duplicate bundle entries")
        for abi in ABIS:
            for library in LIBRARIES:
                entry = f"base/lib/{abi}/{library}"
                require(entry in names, f"Required native library absent: {abi}/{library}")
                check_native(bundle.read(entry), abi, library)
        # Inspect every packaged DEX, including any feature modules.
        dex = [name for name in names if re.fullmatch(r"[^/]+/dex/classes(?:[0-9]+)?\.dex", name)]
        require(bool(dex), "No DEX present")
        for entry in dex:
            data = bundle.read(entry)
            require(data.startswith(b"dex\n"), f"Invalid DEX: {entry}")
            require(OFFICE_PREFIX not in data, f"HMEF descriptor remains in {entry}")
        require(not any(name.endswith(".aar") for name in names), "Unexpected raw AAR in bundle")
    print("Release AAB: ShazamKit, C++ runtime, Chromaprint in all four ABIs; 64-bit ELF alignment OK.")
    print("Release R8 mapping and all packaged DEX: no HMEF class/descriptors found.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--aab", type=pathlib.Path, required=True)
    parser.add_argument("--manifest", type=pathlib.Path, required=True)
    parser.add_argument("--mapping", type=pathlib.Path, required=True)
    args = parser.parse_args()
    check_manifest(args.manifest)
    print("Merged release manifest: official package, native launcher, microphone and notification permissions OK.")
    check_bundle(args.aab, args.mapping)
    print("DIAGNOSTIC ONLY: no upload, no signing, no physical recognition or upgrade verification.")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, zipfile.BadZipFile, ET.ParseError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"Bundle validation failed: {error}") from None

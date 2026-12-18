#!/usr/bin/env python3
"""Remove only resource-free copies of the pinned, statically linked iOS SDKs.

Run after embedding and before Xcode signs the application. Never modify the
SwiftPM artifacts, executable code, deployment target, or a dynamic framework.
"""
import argparse
from pathlib import Path
import plistlib
import re
import shutil
import struct
import subprocess

# Exact identities required in the actual Xcode-resolved publisher artifacts.
# MinimumOSVersion on Xcode's resource wrapper is not a binary ABI check.
PINNED = {"onnxruntime": ("com.microsoft.onnxruntime", "1.28.2"),
          "SherpaOnnxC": ("com.k2-fsa.sherpa-onnx", "2.0.4")}


def static_archive(data):
    if data.startswith(b"!<arch>\n"):
        return True
    # The pinned ONNX archive has a single arm64 slice in a fat wrapper.
    if len(data) >= 28 and data[:4] == b"\xca\xfe\xba\xbe":
        count, cpu, _, offset, size, _ = struct.unpack_from(">6I", data, 4)
        return (count == 1 and cpu == 0x0100000c and offset >= 28
                and size >= 8 and offset + size <= len(data)
                and data[offset:offset+8] == b"!<arch>\n")
    return False


def executable(bundle):
    info = plistlib.loads((bundle / "Info.plist").read_bytes())
    name = info.get("CFBundleExecutable")
    if not isinstance(name, str) or not re.fullmatch(r"[A-Za-z0-9_.-]+", name):
        raise ValueError(f"Unexpected executable name: {bundle}")
    return bundle / name


def verify_source_archive(root, name, identity):
    # The ORT package includes a separate OnnxruntimeIOSShared product. Match
    # the exact static product path Xcode reported in builtin-copy, not a glob.
    products = {
        "onnxruntime": "onnxruntime-libs/OnnxruntimeIOS/onnxruntime.xcframework/ios-arm64/onnxruntime.framework",
        "SherpaOnnxC": "sherpa-onnx/SherpaOnnxIOS/sherpa-onnx.xcframework/ios-arm64/SherpaOnnxC.framework",
    }
    original = root / products[name]
    if not original.is_dir():
        raise ValueError(f"Missing original device artifact: {original}")
    info = plistlib.loads((original / "Info.plist").read_bytes())
    if (info.get("CFBundleIdentifier"), info.get("CFBundleShortVersionString")) != identity:
        raise ValueError(f"Unexpected original package identity: {name}")
    library = original / name
    if not library.is_file() or not static_archive(library.read_bytes()):
        raise ValueError(f"Resolved device package is not a static library: {name}")
    for item in original.iterdir():
        if item.name not in {"Info.plist", name, "Headers", "PrivateHeaders", "Modules", "_CodeSignature"}:
            raise ValueError(f"Unexpected original runtime resource: {item}")
    print(f"ORIGINAL STATIC ARCHIVE: {name}, version={info.get('CFBundleShortVersionString')}, minimum={info.get('MinimumOSVersion')}, bytes={library.stat().st_size}", flush=True)


def verify_generated_stub(library):
    # Xcode's builtin-copy -remove-static-executable can generate an empty
    # dylib rather than copying the original static archive. Never discard a
    # binary with code or exported functionality.
    data = library.read_bytes()
    if static_archive(data):
        return
    if len(data) > 1024 * 1024:
        raise ValueError(f"Embedded wrapper is unexpectedly large: {library}")
    headers = subprocess.check_output(["xcrun", "otool", "-arch", "arm64", "-hv", str(library)], text=True)
    sections = subprocess.check_output(["xcrun", "otool", "-arch", "arm64", "-l", str(library)], text=True)
    symbols = subprocess.run(["xcrun", "nm", "-arch", "arm64", "-gU", str(library)], capture_output=True, text=True)
    print(f"GENERATED WRAPPER: {library.name}, bytes={len(data)}\n{headers}\nEXPORTED SYMBOLS:\n{symbols.stdout}\n{symbols.stderr}", flush=True)
    if not re.search(r"\bDYLIB\b", headers):
        raise ValueError(f"Unexpected wrapper binary type: {library}")
    if symbols.returncode != 0:
        raise ValueError(f"Unable to verify wrapper exports: {library}")
    for line in symbols.stdout.splitlines():
        if line.strip() and not line.endswith(":") and not re.search(r"\b(?:__mh_dylib_header|no symbols)$", line):
            raise ValueError(f"Unexpected wrapper export: {line}")
    for section in re.split(r"(?m)^Section\s*$", sections)[1:]:
        sec = re.search(r"(?m)^\s*sectname\s+(\S+)", section)
        size = re.search(r"(?m)^\s*size\s+(0x[0-9a-fA-F]+)", section)
        flags = re.search(r"(?m)^\s*flags\s+(0x[0-9a-fA-F]+)", section)
        if not (sec and size and flags):
            raise ValueError(f"Malformed wrapper section in {library}")
        n = int(size[1], 16)
        f = int(flags[1], 16)
        print(f"WRAPPER SECTION: {sec[1]} size={n} flags={f:#x}", flush=True)
        if n and (sec[1] == "__text" or f & 0x80000400):
            raise ValueError(f"Embedded wrapper contains executable instructions: {library}")
    print(f"Confirmed code-free generated wrapper: {library.name}", flush=True)


def clean(app, source_root, inspect=None):
    if inspect is None:
        inspect = lambda path: subprocess.check_output(["xcrun", "otool", "-L", str(path)])
    app = Path(app)
    if not app.is_dir() or app.is_symlink() or app.suffix != ".app":
        raise ValueError("Expected real built application")
    copies = {app / "Frameworks" / (name + ".framework") for name in PINNED}
    binaries = [executable(app)]
    binaries.extend(executable(p) for p in app.glob("PlugIns/*.appex"))
    binaries.extend(executable(p) for p in app.glob("Frameworks/*.framework") if p not in copies)
    binaries.extend(app.glob("Frameworks/*.dylib"))
    for binary in binaries:
        if not binary.is_file():
            raise ValueError(f"Missing linked executable: {binary}")
        dependencies = inspect(binary)
        if not dependencies.strip():
            raise ValueError(f"Missing dynamic linkage inventory: {binary}")
        for name in PINNED:
            if re.search(rb"(?im)^\s+\S*\b" + name.encode() + rb"\.framework/", dependencies):
                raise ValueError(f"Dynamic dependency must not be removed: {name}")
    for name, (identifier, version) in PINNED.items():
        framework = app / "Frameworks" / (name + ".framework")
        if not framework.exists() and not framework.is_symlink():
            continue
        if framework.is_symlink() or not framework.is_dir():
            raise ValueError(f"Unexpected framework path: {framework}")
        verify_source_archive(source_root, name, (identifier, version))
        info = plistlib.loads((framework / "Info.plist").read_bytes())
        # Xcode generates the resource-only wrapper during builtin-copy.
        # Its deployment metadata can differ from the original static archive.
        # Verify the exact publisher identity, not a mutable wrapper OS string.
        if (info.get("CFBundleIdentifier"), info.get("CFBundleShortVersionString")) != (identifier, version):
            raise ValueError(f"Unexpected framework identity: {name}")
        declared = info.get("CFBundleExecutable")
        print(f"Static wrapper {name}: MinimumOSVersion={info.get('MinimumOSVersion')!r}, CFBundleExecutable={declared!r}")
        if (framework / name).exists() and declared != name:
            raise ValueError(f"Unexpected undeclared binary: {name}")
        # The verified original ZIP contains only Info.plist besides the static
        # library and build headers/modules; there are no runtime resources.
        for item in framework.rglob("*"):
            rel = item.relative_to(framework)
            if item.is_symlink() or rel.parts[0] not in {"Info.plist", name, "_CodeSignature", "Headers", "Modules"}:
                raise ValueError(f"Unexpected framework resource: {rel}")
        library = framework / name
        if library.exists():
            verify_generated_stub(library)
        shutil.rmtree(framework)
        print(f"Removed resource-free static framework copy: {name}")


def verify_link_map(data):
    starts = [i for i, line in enumerate(data.splitlines()) if line == b"# Object files:"]
    ends = [i for i, line in enumerate(data.splitlines()) if line == b"# Sections:"]
    if len(starts) != 1 or len(ends) != 1 or starts[0] >= ends[0]:
        raise ValueError("Missing or malformed link map")
    objects = b"\n".join(data.splitlines()[starts[0]+1:ends[0]])
    for name in PINNED:
        needle = name.encode() + b".framework/" + name.encode()
        if needle not in objects:
            raise ValueError(f"Missing static object linkage: {name}")
    print("Both pinned neural static SDKs confirmed in actual link map")


def verify_ipa_names(names, base):
    for name in PINNED:
        path = base + "Frameworks/" + name + ".framework"
        if any(n == path or n.startswith(path + "/") for n in names):
            raise ValueError(f"Static framework must not be embedded in IPA: {name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--app", type=Path)
    parser.add_argument("--source-artifacts", type=Path)
    parser.add_argument("--link-map", type=Path, required=True)
    args = parser.parse_args()
    # Removal is allowed only after the actual build's static link map has
    # proven both SDKs are linked, before signing, not merely after export.
    verify_link_map(args.link_map.read_bytes())
    if args.app:
        if args.source_artifacts is None:
            parser.error("--source-artifacts is required for removal")
        clean(args.app, args.source_artifacts)

"""Verify the Android package contains a loadable Chromaprint for every supported ABI."""
import pathlib
import struct
import subprocess
import sys
import tempfile
import zipfile

ABIS = {"arm64-v8a": 183, "armeabi-v7a": 40, "x86_64": 62, "x86": 3}
LIBRARY = "libchromaprint.so"
PAGE_SIZE = 16384
SYMBOLS = (
    "chromaprint_new", "chromaprint_free", "chromaprint_start", "chromaprint_feed",
    "chromaprint_finish", "chromaprint_get_fingerprint", "chromaprint_dealloc",
)


def verify_library(data, machine, path):
    if data[:6] not in (b"\x7fELF\x01\x01", b"\x7fELF\x02\x01") or struct.unpack_from("<H", data, 18)[0] != machine:
        raise ValueError(f"{path}: unexpected ELF architecture")
    with tempfile.TemporaryDirectory() as directory:
        elf = pathlib.Path(directory) / LIBRARY
        elf.write_bytes(data)
        headers = subprocess.check_output(["readelf", "-lW", str(elf)], text=True)
        dynamic = subprocess.check_output(["readelf", "-dW", str(elf)], text=True)
        symbols = subprocess.check_output(["readelf", "--dyn-syms", "-W", str(elf)], text=True)
    loads = [line.split() for line in headers.splitlines() if line.lstrip().startswith("LOAD ")]
    if not loads or any(int(line[-1], 16) < PAGE_SIZE for line in loads):
        raise ValueError(f"{path}: a load segment lacks 16 KB alignment")
    if any(int(line[1], 16) % PAGE_SIZE != int(line[2], 16) % PAGE_SIZE for line in loads):
        raise ValueError(f"{path}: segment file and virtual addresses have different page offsets")
    needed = {line.split("[", 1)[1].split("]", 1)[0] for line in dynamic.splitlines() if "(NEEDED)" in line}
    if not needed <= {"libc.so", "libm.so", "libdl.so"}:
        raise ValueError(f"{path}: unexpected dependencies {needed}")
    if not any("(SONAME)" in line and f"[{LIBRARY}]" in line for line in dynamic.splitlines()):
        raise ValueError(f"{path}: unexpected SONAME")
    exported = {line.split()[-1] for line in symbols.splitlines() if " GLOBAL " in line and " UND " not in line}
    if missing := set(SYMBOLS) - exported:
        raise ValueError(f"{path}: missing C symbols {sorted(missing)}")


def main(apk_path):
    with zipfile.ZipFile(apk_path) as apk, open(apk_path, "rb") as package:
        for abi, machine in ABIS.items():
            path = f"lib/{abi}/{LIBRARY}"
            entry = apk.getinfo(path)
            if entry.compress_type != zipfile.ZIP_STORED:
                raise ValueError(f"{path}: the library must be directly loadable from the APK")
            package.seek(entry.header_offset + 26)
            name_size, extra_size = struct.unpack("<HH", package.read(4))
            if (entry.header_offset + 30 + name_size + extra_size) % PAGE_SIZE:
                raise ValueError(f"{path}: the APK entry lacks 16 KB alignment")
            verify_library(apk.read(entry), machine, path)
            print(f"{abi}: Chromaprint packaged with 16 KB ELF and APK alignment")
        apk.getinfo("assets/licenses/chromaprint/SOURCE.txt")


if __name__ == "__main__":
    main(sys.argv[1])

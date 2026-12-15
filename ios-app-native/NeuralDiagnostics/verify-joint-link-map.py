#!/usr/bin/env python3
"""Check retained code in the actual ARM64 linker map, not exported symbols.
Release stripping may remove private symbol names from nm -gU.
"""
import pathlib
import re
import sys

p = pathlib.Path(sys.argv[1])
# Link maps may contain non-UTF-8 symbol bytes; Latin-1 preserves every byte.
s = p.read_bytes().decode('latin-1')
if not re.search(r"^# Arch: arm64$", s, re.M):
    raise SystemExit("Incorrect link-map architecture")
if "# Symbols:" not in s or "# Dead Stripped Symbols:" not in s:
    raise SystemExit("Missing live/dead link-map sections")
live = s.split("# Symbols:", 1)[1].split("# Dead Stripped Symbols:", 1)[0]
for symbol in ("_tiflo_magpie_create", "_tiflo_magpie_render", "_tiflo_magpie_destroy"):
    matches = re.findall(r"^0x([0-9A-Fa-f]+)\s+0x([0-9A-Fa-f]+)\s+\[\s*\d+\]\s+" + re.escape(symbol) + r"$", live, re.M)
    if len(matches) != 1 or not all(int(x, 16) > 0 for x in matches[0]):
        raise SystemExit("Missing or invalid retained code: " + symbol)
    print("Retained:", symbol, *matches[0])
for adapter in ("ReaderNeuralMossAdapter", "ReaderNeuralMagpieAdapter", "ReaderNeuralPhononLiteRT", "ReaderNeuralKokoro", "ReaderNeuralKitten", "ReaderNeuralSupertonic"):
    if not any(adapter in line and re.match(r"^0x[0-9A-Fa-f]+\s+0x[0-9A-Fa-f]+", line) for line in live.splitlines()):
        raise SystemExit("Missing retained adapter symbols: " + adapter)
    print("Retained adapter:", adapter)
print("Joint link-map checks passed")

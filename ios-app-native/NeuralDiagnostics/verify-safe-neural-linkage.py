#!/usr/bin/env python3
"""Verify the actual iPhoneOS link inventory without decoding object paths."""
import argparse
from pathlib import Path
import re
import unittest

LINKED_FORBIDDEN = rb'MediaPipeTasks|MossIOS|PhononTTS'
OBJECT_FORBIDDEN = rb'libkenlm|libflashlight|libopenjtalk|libcppjieba|MediaPipeTasks|MossIOS|PhononTTS'

def verify(linked: bytes, link_map: bytes) -> None:
    if not linked.strip():
        raise ValueError('Missing actual linked-library inventory')
    blocked = re.search(LINKED_FORBIDDEN, linked, re.IGNORECASE)
    if blocked:
        raise ValueError('Excluded linked runtime: ' + blocked.group().decode('ascii'))

    # Apple ld may emit object paths that are not valid UTF-8. Match ASCII
    # section markers and forbidden library names against the original bytes.
    lines = link_map.split(b'\n')
    starts = [i for i, line in enumerate(lines) if line.rstrip(b'\r') == b'# Object files:']
    ends = [i for i, line in enumerate(lines) if line.rstrip(b'\r') == b'# Sections:']
    if len(starts) != 1 or len(ends) != 1 or starts[0] >= ends[0]:
        raise ValueError('Missing, duplicate or out-of-order object/section markers')
    entries = lines[starts[0]+1:ends[0]]
    if not any(re.match(rb'^\[\s*\d+\]\s+\S', line) for line in entries):
        raise ValueError('Actual object-file inventory is empty')
    blocked = re.search(OBJECT_FORBIDDEN, b'\n'.join(entries), re.IGNORECASE)
    if blocked:
        raise ValueError('Excluded object dependency: ' + blocked.group().decode('ascii'))

class LinkInventoryRegression(unittest.TestCase):
    def setUp(self):
        self.linked = b'/app/TifloAcostaNative:\n /usr/lib/libSystem.B.dylib\n'
        self.header = b'# Path: /app/TifloAcostaNative\n# Arch: arm64\n# Object files:\n'
        self.tail = b'# Sections:\n# Symbols:\n'
    def test_non_utf8_path_remains_fully_checked(self):
        verify(self.linked, self.header+b'[ 0] linker synthesized\n[ 1] /a/\xff/allowed.a(foo.o)\n'+self.tail)
    def test_non_utf8_cannot_hide_blocked_object(self):
        for name in (b'libkenlm',b'libflashlight',b'libopenjtalk',b'libcppjieba',b'MediaPipeTasks',b'MossIOS',b'PhononTTS'):
            with self.subTest(name=name), self.assertRaises(ValueError):
                verify(self.linked,self.header+b'[ 1] /a/\xff/'+name.upper()+b'.a(foo.o)\n'+self.tail)
    def test_forbidden_dynamic_runtime(self):
        for name in (b'MediaPipeTasks',b'MossIOS',b'PhononTTS'):
            with self.subTest(name=name), self.assertRaises(ValueError):
                verify(self.linked+b' /Frameworks/'+name+b'.framework/\xff\n',
                       self.header+b'[ 1] /a/allowed.o\n'+self.tail)
    def test_malformed_or_empty_inventory_fails_closed(self):
        for data in (b'',self.header,self.tail,self.header+self.tail,
                     self.header+self.header+b'[ 1] /a/ok.o\n'+self.tail,
                     self.tail+self.header+b'[ 1] /a/ok.o\n'):
            with self.subTest(data=data), self.assertRaises(ValueError):
                verify(self.linked,data)
        with self.assertRaises(ValueError):
            verify(b'',self.header+b'[ 1] /a/ok.o\n'+self.tail)
    def test_names_outside_object_section_are_not_object_entries(self):
        verify(self.linked,self.header+b'[ 1] /a/allowed.o\n'+self.tail+b'Symbol libkenlm\n')

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--linked', type=Path)
    parser.add_argument('--map', type=Path)
    parser.add_argument('--self-test', action='store_true')
    args = parser.parse_args()
    if args.self_test:
        if args.linked or args.map:
            parser.error('--self-test cannot be combined with inventory paths')
        unittest.main(argv=[__file__],verbosity=2)
    else:
        if args.linked is None or args.map is None:
            parser.error('--linked and --map are mandatory')
        verify(args.linked.read_bytes(), args.map.read_bytes())
        print('SAFE_LINK_INVENTORY_PASS: actual object and dynamic inventories verified bytewise')

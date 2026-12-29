#!/usr/bin/env python3
"""Synthetic structure tests; do not certify an actual AAB or native library."""
import contextlib
import importlib.util
import io
import pathlib
import tempfile
import unittest
from unittest.mock import patch
import zipfile

HERE=pathlib.Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("neural_check",HERE/"check-android-neural18-candidate.py")
mod=importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)

class TestCandidate(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root=pathlib.Path(self.temp.name)
        self.notices=self.root/"notices"
        self.notices.mkdir()
        self.dictionary="com/atilika/kuromoji/ipadic/dictionary.bin"
        with zipfile.ZipFile(self.root/"kuromoji-ipadic.jar","w") as z:
            z.writestr(self.dictionary,b"dictionary fixture")
        self.entries={"base/root/"+self.dictionary:b"dictionary fixture",
                      "base/dex/classes.dex":b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;"}
        for abi in mod.checks.ABIS:
            for library in mod.LIBRARIES:
                self.entries[f"base/lib/{abi}/{library}"]=b"placeholder"
        for abi in mod.MAGPIE_ABIS:
            self.entries[f"base/lib/{abi}/libtiflo_magpie_jni.so"]=b"placeholder"
        for name in mod.NOTICES:
            data=name.encode()
            (self.notices/(name+".txt")).write_bytes(data)
            self.entries["base/assets/"+name+".txt"]=data
        for name in mod.AGREEMENTS:
            data=b"PDF fixture "+name.encode()
            (self.notices/(name+".pdf")).write_bytes(data)
            self.entries["base/assets/"+name+".pdf"]=data

    def inspect(self, dynamic="Shared library: [libc.so]"):
        aab=self.root/"test.aab"
        with zipfile.ZipFile(aab,"w") as z:
            for path,data in self.entries.items():
                z.writestr(path,data)
        def output(args,**kwargs):
            if "-d" in args:return dynamic
            return "\n".join(mod.SYMBOLS+mod.MAGPIE_SYMBOLS)
        with patch.object(mod.checks,"check_bundle"),patch.object(mod.checks,"check_native"),patch.object(mod.subprocess,"check_output",side_effect=output),contextlib.redirect_stdout(io.StringIO()):
            mod.main(aab,self.root/"mapping.txt",self.root)

    def test_correct_structure(self):
        self.inspect()

    def test_missing_magpie(self):
        del self.entries["base/lib/arm64-v8a/libtiflo_magpie_jni.so"]
        with self.assertRaisesRegex(ValueError,"Missing Magpie"):
            self.inspect()

    def test_32_bit_magpie(self):
        self.entries["base/lib/x86/libtiflo_magpie_jni.so"]=b"placeholder"
        with self.assertRaisesRegex(ValueError,"Unexpected 32-bit"):
            self.inspect()

    def test_wrong_dictionary(self):
        self.entries["base/root/"+self.dictionary]=b"wrong resource"
        with self.assertRaisesRegex(ValueError,"IPADIC resource"):
            self.inspect()

    def test_wrong_dependency(self):
        with self.assertRaisesRegex(ValueError,"Unexpected Magpie shared dependencies"):
            self.inspect("Shared library: [libunrelated.so]")

    def test_missing_dynamic_dependency(self):
        with self.assertRaisesRegex(ValueError,"Unexpected Magpie shared dependencies"):
            self.inspect("nothing")

    def test_changed_original_agreement(self):
        self.entries["base/assets/"+mod.AGREEMENTS[0]+".pdf"]=b"wrong PDF"
        with self.assertRaisesRegex(ValueError,"Missing original PDF"):
            self.inspect()

    def test_debug_provider(self):
        self.entries["base/dex/classes2.dex"]=b"Lcom/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry;"
        with self.assertRaisesRegex(ValueError,"Debug-only"):
            self.inspect()

if __name__=="__main__":
    unittest.main()

#!/usr/bin/env python3
"""Synthetic test of the public/diagnostic boundary; no real approvals."""
import importlib.machinery
import contextlib
import io
from unittest.mock import patch
import zipfile
import pathlib
import unittest

mod=importlib.machinery.SourceFileLoader("public_check",str(pathlib.Path(__file__).with_name("check-android-neural18-public.py"))).load_module()

class PublicDexTest(unittest.TestCase):
    def setUp(self):
        self.runtime=b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;"
        self.registry=b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18PublicApprovalRegistry;"
        self.debug=b"Lcom/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry;"
        self.hashes={"0123456789abcdef"*4,"1234567890abcdef"*4}
        self.dex=[self.runtime,self.registry,*mod.candidate_check.CONSENT_MARKERS,
                  *[h.encode("ascii") for h in self.hashes]]
    def test_exact_registry_and_evidence(self):
        mod.verify_public_dex(self.dex,self.hashes)
    def test_candidate_cannot_publish(self):
        with self.assertRaisesRegex(ValueError,"public approval"):
            mod.verify_public_dex(self.dex[:1]+self.dex[2:],self.hashes)
    def test_debug_provider_refused(self):
        with self.assertRaisesRegex(ValueError,"Diagnostic"):
            mod.verify_public_dex(self.dex+[self.debug],self.hashes)
    def test_owner_qa_provider_refused(self):
        for marker in (b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18OwnerQARegistry;",
                       b"TIFLO_ANDROID18_OWNER_QA_NO_PUBLIC_APPROVAL"):
            with self.assertRaisesRegex(ValueError,"Diagnostic"):
                mod.verify_public_dex(self.dex+[marker],self.hashes)
    def test_missing_engine_review(self):
        with self.assertRaisesRegex(ValueError,"evidence"):
            mod.verify_public_dex(self.dex[:-1],self.hashes)
    def test_missing_assent(self):
        with self.assertRaisesRegex(ValueError,"assent"):
            mod.verify_public_dex([d for d in self.dex if d!=mod.candidate_check.CONSENT_MARKERS[0]],self.hashes)

candidate_fixtures = importlib.machinery.SourceFileLoader(
    "candidate_fixtures", str(pathlib.Path(__file__).with_name("test-check-android-neural18-candidate.py"))).load_module()

class PublicBundleTest(unittest.TestCase):
    def setUp(self):
        self.fixture=candidate_fixtures.TestCandidate()
        self.fixture.setUp()
        self.addCleanup(self.fixture.doCleanups)
        self.hashes={"0123456789abcdef"*4}
        self.fixture.entries["base/dex/classes.dex"] += (
            b"\0Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18PublicApprovalRegistry;\0"+
            next(iter(self.hashes)).encode())
    def inspect(self):
        f=self.fixture
        path=f.root/"public.aab"
        with zipfile.ZipFile(path,"w") as aab:
            for name,data in f.entries.items():
                aab.writestr(name,data)
        def output(args,**kwargs):
            if "-d" in args:return "Shared library: [libc.so]"
            return "\n".join(mod.candidate_check.SYMBOLS+mod.candidate_check.MAGPIE_SYMBOLS)
        with patch.object(mod,"reviewed_hashes",return_value=self.hashes), patch.object(mod.candidate_check,"LICENSE_PINS",f.pins), \
                patch.object(mod.candidate_check.checks,"check_bundle"),patch.object(mod.candidate_check.checks,"check_native"), \
                patch.object(mod.subprocess,"check_output",side_effect=output), contextlib.redirect_stdout(io.StringIO()):
            mod.inspect(path,f.root/"mapping.txt",f.root,f.root,f.root/"catalog.json")
    def test_exact_package(self):
        self.inspect()
    def test_missing_magpie(self):
        del self.fixture.entries["base/lib/arm64-v8a/libtiflo_magpie_jni.so"]
        with self.assertRaisesRegex(ValueError,"Missing neural library"):
            self.inspect()
    def test_changed_license_in_staging_and_bundle(self):
        name="supertonic-openrail-m.txt"
        self.fixture.entries["base/assets/"+name]=b"substituted"
        (self.fixture.notices/name).write_bytes(b"substituted")
        with self.assertRaisesRegex(ValueError,"Pinned license"):
            self.inspect()
    def test_missing_ipadic(self):
        del self.fixture.entries["base/root/"+self.fixture.dictionary]
        with self.assertRaisesRegex(ValueError,"IPADIC"):
            self.inspect()

if __name__=="__main__":
    unittest.main()

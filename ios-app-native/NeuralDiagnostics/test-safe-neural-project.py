#!/usr/bin/env python3
"""Local source contracts only, no SDK, signing, or real review evidence."""
import importlib.util
import json
import pathlib
import subprocess
import sys
import unittest

HERE=pathlib.Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("safe",HERE/"prepare-safe-neural-project.py")
m=importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

class SafeProject(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        subprocess.run([sys.executable,str(HERE.parent/"NeuralRuntimeCandidate/prepare-project.py")],check=True)
        cls.source=(HERE.parent/"project-neural-candidate.yml").read_text()
        cls.catalog=(HERE.parent/"Resources/reader-neural-voice-catalog.json").read_bytes()
    def test_exact_scope(self):
        doc=m.safe_catalog(self.catalog)
        self.assertEqual(len(doc["voices"]),86)
        self.assertEqual(len(doc["engines"]),4)
        self.assertEqual(doc["purpose"],"research-inventory-not-download-catalog")
        self.assertEqual(next(e for e in doc["engines"] if e["id"]=="kokoro")["model"]["bytes"],158664887)
        self.assertEqual(sum(bool(v.get("preview")) for v in doc["voices"]),35)
        self.assertNotIn("moss-nano",json.dumps(doc))
        self.assertNotIn("phonon-en",json.dumps(doc))
        self.assertNotIn("MediaPipe",next(e for e in doc["engines"] if e["id"]=="kokoro")["route"]["iosRuntime"])
        self.assertEqual(len(json.loads(self.catalog)["voices"]),98)
    def test_fail_closed(self):
        doc=json.loads(self.catalog)
        doc["voices"].pop()
        with self.assertRaises(ValueError): m.safe_catalog(json.dumps(doc))
        doc=json.loads(self.catalog)
        doc["voices"][0]["id"]="phonon-en:wrong"
        with self.assertRaises(ValueError): m.safe_catalog(json.dumps(doc))
        with self.assertRaises(ValueError):
            m.transform(self.source.replace("CODE_SIGNING_ALLOWED: NO","CODE_SIGNING_ALLOWED: YES"),pathlib.Path("/magpie"))
        with self.assertRaises(ValueError): m.transform(self.source+"\nMediaPipe",pathlib.Path("/magpie"))
    def test_linkage(self):
        result=m.transform(self.source,pathlib.Path("/magpie"))
        for item in m.FORBIDDEN:self.assertNotIn(item,result)
        self.assertIn("TIFLO_NEURAL_SAFE_DIAGNOSTIC",result)
        self.assertIn("TIFLO_MAGPIE_DIAGNOSTIC",result)
        self.assertIn("NeuralSafeDiagnosticBuild/reader-neural-voice-catalog.json",result)
        self.assertNotIn("path: Resources/reader-neural-voice-catalog.json",result)
        self.assertEqual(result.count("CODE_SIGNING_ALLOWED: NO"),3)
        self.assertEqual(result.count('deploymentTarget: "17.0"'),3)
        self.assertIn("com.tifloacosta.diagnostic.neuralsafe.tests",result)
        self.assertIn("ReaderNeuralMossAdapter.swift",result)
        self.assertIn("ReaderNeuralPhononLiteRTAdapter.swift",result)
        self.assertTrue(all(str(pathlib.Path("/magpie/build")/p) in result for p in m.ARCHIVES))

if __name__=="__main__":unittest.main()

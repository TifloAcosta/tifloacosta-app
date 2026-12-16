#!/usr/bin/env python3
"""Synthetic fixtures only: test the release gate and generated spec; no real approvals."""
import importlib.util
import json
import pathlib
import plistlib
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile

HERE=pathlib.Path(__file__).resolve().parent
MODULE=HERE/"prepare-reviewed-internal-project.py"
spec=importlib.util.spec_from_file_location("internal_project",MODULE)
m=importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

# The real source files are copied only into a disposable fixture tree.
# The xcrun checks are simulated solely for string transformation tests.
# No binary is installed, signed or uploaded by this test.
class Gates(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.work=pathlib.Path(self.temp.name)
        self.root=self.work/"ios-app-native"
        for p in ("Sources","Resources","NeuralRuntimeCandidate/Notices","NeuralDiagnostics"):
            (self.root/p).mkdir(parents=True)
        for p in ("project.yml","NeuralRuntimeCandidate/prepare-project.py","NeuralDiagnostics/prepare-joint-neural-project.py",
                  "Resources/reader-neural-voice-catalog.json","Sources/ReaderNeuralNotices.swift"):
            shutil.copyfile(HERE.parent/p,self.root/p)
        self.review=self.work/"review"
        (self.review/"evidence").mkdir(parents=True)
        def evidence(label):
            data=("SYNTHETIC TEST FIXTURE ONLY: "+label).encode()
            digest=m.chash(data)
            (self.review/"evidence"/digest).write_bytes(data)
            return digest
        engines={}
        for engine in m.COUNTS:
            engines[engine]={"status":"reviewed-internal",**{k:evidence(engine+k)
                for k in ("runtimeEvidence","readingEvidence","distributionEvidence")},
                "additionalPackageLicenses":[{"license":name,"evidenceSHA256":evidence(engine+str(i)+name)}
                    for i,name in enumerate(m.LICENSES.get(engine,[]))]}
        doc={"schema":1,"version":m.VERSION,"scope":"internal-testflight","group":m.GROUP,"engines":engines,
             "remainingReleaseReviews":{k:{"status":"reviewed-internal","evidenceSHA256":evidence(k)} for k in m.CHECKS}}
        self.evidence=self.review/m.EVIDENCE_NAME
        self.evidence.write_text(json.dumps(doc))
        names=json.loads(re.search(r"private let files=(\[[^\n]+\])",
            (self.root/"Sources/ReaderNeuralNotices.swift").read_text())[1])
        for name in names:
            filename=name+".txt"
            p=self.root/"NeuralRuntimeCandidate"/filename if filename==m.NOTICE_ATTRIBUTION else self.root/"NeuralRuntimeCandidate/Notices"/filename
            p.write_text("Synthetic notice "+name)
        source_pins=json.loads((HERE/"nvidia-agreement-pins.json").read_text())["documents"]
        pins=[]
        for row in source_pins:
            name=row["name"]
            p=self.root/"NeuralRuntimeCandidate/Notices"/(name+".pdf")
            p.write_bytes(b"synthetic pdf fixture")
            text=(p.with_suffix(".txt")).read_bytes()
            pins.append({"name":name,"pdfBytes":p.stat().st_size,"pdfSHA256":m.chash(p.read_bytes()),
                         "textBytes":len(text),"textSHA256":m.chash(text)})
        (self.root/"NeuralDiagnostics/nvidia-agreement-pins.json").write_text(json.dumps({"documents":pins}))
        (self.root/"NeuralDiagnostics/moss-pins.json").write_bytes(b"synthetic package inventory")
        # Generate the real diagnostic YAML on Linux using fake link-input files.
        magpie=self.work/"magpie"; moss=self.work/"moss"
        paths=["src/tts/magpietts/libnemo_speech_tts.a","src/tts/preproc/libnemo_speech_tts_preproc.a",
            "src/common/libnemo_speech_common.a","src/runtime/ggml/libnemo_speech_runtime_ggml.a",
            "ggml/src/libggml.a","ggml/src/libggml-cpu.a","ggml/src/ggml-blas/libggml-blas.a","ggml/src/libggml-base.a"]
        for p in [magpie/"build"/x for x in paths]+[magpie/"nemo/include/nemo_speech/tts.h",
                moss/"SentencePiece.xcframework/Info.plist",moss/"SentencePieceHeaders/sentencepiece_processor.h"]:
            p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text("fixture, not a native library")
        shim=self.work/"bin";shim.mkdir()
        (shim/"xcrun").write_text("#!/bin/sh\nexit 0\n")
        (shim/"xcrun").chmod(0o700)
        import os
        subprocess.run([sys.executable,str(self.root/"NeuralDiagnostics/prepare-joint-neural-project.py"),str(magpie),str(moss)],
                       env={**os.environ,"PATH":str(shim)+os.pathsep+os.environ["PATH"]},check=True,stdout=subprocess.DEVNULL)
        self.diag=self.root/"project-neural-joint-diagnostic.yml"
        self.original=(self.root/"project.yml").read_bytes()
    def test_catalog_exact(self):
        data=(self.root/"Resources/reader-neural-voice-catalog.json").read_bytes()
        m.validate_catalog(data)
        doc=json.loads(data)
        doc["voices"].pop()
        with self.assertRaises(ValueError):m.validate_catalog(json.dumps(doc))
    def test_review_fail_closed_and_no_output(self):
        self.assertEqual(m.validate_review(self.review),self.evidence.read_bytes())
        doc=json.loads(self.evidence.read_bytes())
        missing=doc["remainingReleaseReviews"].pop("mossPresetRights")
        self.evidence.write_text(json.dumps(doc))
        with self.assertRaises(ValueError):m.prepare(self.root,self.review,self.diag,"500202")
        self.assertFalse((self.root/"NeuralInternalBetaBuild").exists())
        doc["remainingReleaseReviews"]["mossPresetRights"]=missing
        self.evidence.write_text(json.dumps(doc))
        (self.review/"evidence"/missing["evidenceSHA256"]).write_text("tampered")
        with self.assertRaises(ValueError):m.validate_review(self.review)
    def test_prepared_unsigned_and_signed_spec(self):
        output=m.prepare(self.root,self.review,self.diag,"500202")
        actual=output.read_text()
        self.assertEqual(actual.count("TIFLO_NEURAL_INTERNAL_BETA"),1)
        self.assertNotIn("TIFLO_NEURAL_JOINT_DIAGNOSTIC",actual)
        self.assertNotIn("com.tifloacosta.diagnostic.neuraljoint",actual)
        self.assertEqual(actual.count("CODE_SIGNING_ALLOWED: NO"),2)
        self.assertEqual(actual.count('MARKETING_VERSION: "1.7.3"'),2)
        self.assertEqual(actual.count('CURRENT_PROJECT_VERSION: "500202"'),2)
        self.assertEqual((self.root/"project.yml").read_bytes(),self.original)
        signed=m.transform_spec(self.diag.read_text(),"500203",signed=True,app_profile="Existing App",extension_profile="Existing Share")
        self.assertEqual(signed.count("CODE_SIGNING_ALLOWED: YES"),2)
        self.assertEqual(signed.count("CODE_SIGN_STYLE: Manual"),2)
        self.assertIn("iCloud.com.tifloacosta.app",signed)
        self.assertIn("group.com.tifloacosta.app",signed)
        self.assertIn("CloudDocuments",signed)
        with self.assertRaises(ValueError):m.prepare(self.root,self.review,self.diag,"500202",signed=True,env={})
    def test_missing_notice(self):
        inventory=m.notice_inventory(self.root)
        self.assertEqual(len(inventory),82)
        (self.root/"NeuralRuntimeCandidate/Notices/mediapipe-pffft-license.txt").unlink()
        with self.assertRaises(ValueError):m.notice_inventory(self.root)
    def test_ipa_resources_and_identity(self):
        ipa=self.work/"candidate.ipa"
        files=m.notice_inventory(self.root)
        files[m.EVIDENCE_NAME]=self.evidence.read_bytes()
        files["reader-neural-voice-catalog.json"]=(self.root/"Resources/reader-neural-voice-catalog.json").read_bytes()
        files["moss-pins.json"]=(self.root/"NeuralDiagnostics/moss-pins.json").read_bytes()
        files["Frameworks/MediaPipeTasksCommon.framework/MediaPipeTasksCommon"]=b"synthetic fixture"
        def write(number="500202"):
            with zipfile.ZipFile(ipa,"w") as z:
                base="Payload/TifloAcosta.app/"
                for name,data in files.items():z.writestr(base+name,data)
                for p,ident in [("Info.plist","com.tifloacosta.app"),
                                ("PlugIns/Share.appex/Info.plist","com.tifloacosta.app.ShareExtension")]:
                    z.writestr(base+p,plistlib.dumps({"CFBundleIdentifier":ident,"CFBundleShortVersionString":"1.7.3","CFBundleVersion":number}))
        write();m.verify_ipa(self.root,self.review,ipa,"500202")
        write("500201")
        with self.assertRaises(ValueError):m.verify_ipa(self.root,self.review,ipa,"500202")
        files["mediapipe-pffft-license.txt"]=b"changed"
        write()
        with self.assertRaises(ValueError):m.verify_ipa(self.root,self.review,ipa,"500202")

if __name__=="__main__":
    unittest.main()

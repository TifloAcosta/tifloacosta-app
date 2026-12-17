#!/usr/bin/env python3
"""Synthetic temporary fixtures check fail-closed behavior; no approval artifact."""
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('gate',HERE/'prepare-reviewed-safe-internal-project.py')
gate=importlib.util.module_from_spec(spec);spec.loader.exec_module(gate)

class SafeReviewed(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        root=HERE.parent
        subprocess.run([sys.executable,str(root/'NeuralRuntimeCandidate/prepare-project.py')],check=True)
        cls.source=(root/'project-neural-candidate.yml').read_text()
        cls.catalog=gate.catalog_bytes((root/'Resources/reader-neural-voice-catalog.json').read_bytes())
    def fixture(self,root):
        evidence=root/'evidence';evidence.mkdir()
        def write(label):
            value=('UNIT TEST ONLY, NOT EVIDENCE: '+label).encode()
            digest=gate.prior.chash(value);(evidence/digest).write_bytes(value);return digest
        rows={}
        for engine in gate.COUNTS:
            rows[engine]={'status':'reviewed-internal',**{k:write(engine+k) for k in ('runtimeEvidence','readingEvidence','distributionEvidence')},'additionalPackageLicenses':[{'license':license_name,'evidenceSHA256':write(engine+str(i))} for i,license_name in enumerate(gate.LICENSES.get(engine,[]))]}
        review={'schema':1,'version':'1.7.3','scope':'internal-testflight-86','group':'Probadores TifloAcosta','diagnosticCommit':gate.DIAGNOSTIC_COMMIT,'diagnosticRun':gate.DIAGNOSTIC_RUN,'catalogSHA256':gate.prior.chash(self.catalog),'engines':rows,'scopeReviews':{key:{'status':'reviewed-internal','evidenceSHA256':write(key)} for key in gate.CHECKS}}
        return review
    def test_exact_catalog(self):
        data=json.loads(self.catalog)
        self.assertEqual(len(data['voices']),86)
        self.assertEqual({e['id'] for e in data['engines']},set(gate.COUNTS))
        self.assertEqual(sum(bool(v.get('preview')) for v in data['voices']),35)
    def test_gate_requires_exact_scope_and_real_bytes(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);p=root/gate.EVIDENCE_NAME
            with self.assertRaises((ValueError,FileNotFoundError)):gate.validate_review(root,self.catalog)
            review=self.fixture(root)
            def write():p.write_text(json.dumps(review))
            write();self.assertEqual(gate.validate_review(root,self.catalog),p.read_bytes())
            with self.assertRaises(ValueError):gate.validate_review(root,self.catalog+b' ')
            review['engines']['phonon-en']=review['engines']['kokoro'];write()
            with self.assertRaises(ValueError):gate.validate_review(root,self.catalog)
            del review['engines']['phonon-en'];review['scopeReviews'].pop('excludedEngineAbsence');write()
            with self.assertRaises(ValueError):gate.validate_review(root,self.catalog)
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);p=root/gate.EVIDENCE_NAME;review=self.fixture(root);p.write_text(json.dumps(review))
            (root/'evidence'/review['engines']['magpie']['runtimeEvidence']).write_text('tampered')
            with self.assertRaises(ValueError):gate.validate_review(root,self.catalog)
    def test_unsigned_reviewed_transform(self):
        text=gate.transform_spec(self.source,Path('/magpie'),'500202')
        self.assertIn('TIFLO_NEURAL_SAFE_INTERNAL_BETA',text)
        self.assertNotIn('TIFLO_NEURAL_SAFE_DIAGNOSTIC',text)
        self.assertIn('CURRENT_PROJECT_VERSION: "500202"',text)
        self.assertEqual(text.count('CODE_SIGNING_ALLOWED: NO'),2)
        self.assertEqual(text.count('deploymentTarget: "17.0"'),2)
        self.assertNotIn('SafeNeuralTests:',text)
        self.assertIn(gate.EVIDENCE_NAME,text)
        self.assertIn('PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.app\n',text)
        with self.assertRaises(ValueError):gate.transform_spec(self.source,Path('/magpie'),'0')
        with self.assertRaises(ValueError):gate.transform_spec(self.source+'\nMediaPipe',Path('/magpie'),'500202')
    def test_runtime_registry_is_separate_and_fails_closed(self):
        text=(HERE.parent/'NeuralRuntimeCandidate/ReaderNeuralSafeInternalRegistry.swift').read_text()
        self.assertIn('review.scope == "internal-testflight-86"',text)
        self.assertIn('catalog.voices.count == 86',text)
        self.assertIn('SHA256.hash(data:catalogData)',text)
        self.assertIn('ReaderNeuralMagpieAdapter.diagnosticPackages()',text)
        self.assertNotIn('ReaderNeuralMossAdapter',text)
        self.assertNotIn('ReaderNeuralPhononLiteRTAdapter',text)
        self.assertNotIn('ReaderNeuralJointDiagnosticRegistry.manifest()',text)

if __name__=='__main__':unittest.main()

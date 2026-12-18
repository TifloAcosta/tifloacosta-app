#!/usr/bin/env python3
"""Synthetic unit fixtures only. Not approval evidence or an App Store build."""
import copy
import importlib.util
import json
from pathlib import Path
import tempfile
import subprocess
import sys
import unittest

HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('public_gate',HERE/'prepare-reviewed-safe-public-18-project.py')
gate=importlib.util.module_from_spec(spec);spec.loader.exec_module(gate)

class PublicPreparation(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        root=HERE.parent
        subprocess.run([sys.executable,str(root/'NeuralRuntimeCandidate/prepare-project.py')],check=True)
        cls.source=(root/'project-neural-candidate.yml').read_text()
        cls.catalog=gate.catalog_bytes((root/'Resources/reader-neural-voice-catalog.json').read_bytes())

    def fixtures(self,root):
        beta=root/'beta';public=root/'public'
        for directory in (beta,public): (directory/'evidence').mkdir(parents=True)
        def write(directory,label):
            payload=('UNIT TEST ONLY, NOT EVIDENCE: '+label).encode()
            digest=gate.prior.chash(payload)
            (directory/'evidence'/digest).write_bytes(payload)
            return digest
        common={'schema':1,'catalogSHA256':gate.prior.chash(self.catalog),'diagnosticCommit':gate.DIAGNOSTIC_COMMIT,'diagnosticRun':gate.DIAGNOSTIC_RUN}
        b={**common,'version':'1.7.3','scope':'internal-testflight-86','group':'Probadores TifloAcosta','engines':{},'scopeReviews':{}}
        p={**common,'version':'1.8','scope':'appstore-public-18-86','audience':'APP_STORE','engines':{},'scopeReviews':{}}
        for e in gate.COUNTS:
            licenses=[]
            for i,license in enumerate(gate.LICENSES.get(e,[])):
                label=f'{e} package {i}'
                digest=write(beta,label)
                self.assertEqual(digest,write(public,label))
                licenses.append({'license':license,'evidenceSHA256':digest})
            for directory,doc,status in ((beta,b,'reviewed-internal'),(public,p,'reviewed-public')):
                doc['engines'][e]={'status':status,'additionalPackageLicenses':copy.deepcopy(licenses),**{key:write(directory,f'{status} {e} {key}') for key in ('runtimeEvidence','readingEvidence','distributionEvidence')}}
        for directory,doc,status,checks in ((beta,b,'reviewed-internal',gate.internal.CHECKS),(public,p,'reviewed-public',gate.CHECKS)):
            doc['scopeReviews']={key:{'status':status,'evidenceSHA256':write(directory,status+' '+key)} for key in checks}
        (beta/gate.internal.EVIDENCE_NAME).write_text(json.dumps(b))
        path=public/gate.EVIDENCE_NAME
        path.write_text(json.dumps(p))
        return beta,public,b,p,path

    def test_exact_1_8_unsigned_project(self):
        result=gate.transform_spec(self.source,Path('/magpie'),'500206')
        self.assertIn('MARKETING_VERSION: "1.8"',result)
        self.assertIn('CURRENT_PROJECT_VERSION: "500206"',result)
        self.assertIn('TIFLO_NEURAL_SAFE_PUBLIC_18',result)
        self.assertNotIn('TIFLO_NEURAL_SAFE_INTERNAL_BETA',result)
        self.assertEqual(result.count('CODE_SIGNING_ALLOWED: NO'),2)
        self.assertIn(gate.EVIDENCE_NAME,result)
        self.assertEqual(len(json.loads(self.catalog)['voices']),86)
        self.assertNotIn('MediaPipe',result)

    def test_independent_public_evidence(self):
        with tempfile.TemporaryDirectory() as tmp:
            beta,public,b,p,path=self.fixtures(Path(tmp))
            self.assertEqual(gate.validate_review(public,beta,self.catalog),path.read_bytes())
            with self.assertRaises((ValueError,FileNotFoundError)): gate.validate_review(beta,beta,self.catalog)
            wrong=copy.deepcopy(p);wrong['version']='1.7.3';path.write_text(json.dumps(wrong))
            with self.assertRaises(ValueError): gate.validate_review(public,beta,self.catalog)
            wrong=copy.deepcopy(p);wrong['scopeReviews'].pop('publicDistributionRights');path.write_text(json.dumps(wrong))
            with self.assertRaises(ValueError): gate.validate_review(public,beta,self.catalog)
            wrong=copy.deepcopy(p);wrong['engines']['magpie']['additionalPackageLicenses'][0]['evidenceSHA256']=p['engines']['magpie']['runtimeEvidence'];path.write_text(json.dumps(wrong))
            with self.assertRaises(ValueError): gate.validate_review(public,beta,self.catalog)
            wrong=copy.deepcopy(p);digest=b['engines']['magpie']['distributionEvidence'];(public/'evidence'/digest).write_bytes((beta/'evidence'/digest).read_bytes());wrong['engines']['magpie']['distributionEvidence']=digest;path.write_text(json.dumps(wrong))
            with self.assertRaises(ValueError): gate.validate_review(public,beta,self.catalog)
            path.write_text(json.dumps(p))
            (public/'evidence'/p['scopeReviews']['publicDistributionRights']['evidenceSHA256']).write_text('tampered')
            with self.assertRaises(ValueError): gate.validate_review(public,beta,self.catalog)
    def test_registry_requires_public_scope(self):
        source=(HERE.parent/'NeuralRuntimeCandidate/ReaderNeuralSafePublic18Registry.swift').read_text()
        self.assertIn('review.scope == "appstore-public-18-86"',source)
        self.assertIn('review.audience == "APP_STORE"',source)
        self.assertIn('publicDistributionRights',source)
        self.assertIn('manualReleaseAuthorization',source)
        self.assertNotIn('reviewed-internal',source)

if __name__=='__main__': unittest.main()

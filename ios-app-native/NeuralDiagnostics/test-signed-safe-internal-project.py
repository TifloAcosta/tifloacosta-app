#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import subprocess
import sys
import unittest
HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('signed',HERE/'prepare-signed-safe-internal-project.py')
signed=importlib.util.module_from_spec(spec);spec.loader.exec_module(signed)
class SafeSigning(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        subprocess.run([sys.executable,str(HERE.parent/'NeuralRuntimeCandidate/prepare-project.py')],check=True)
        source=(HERE.parent/'project-neural-candidate.yml').read_text()
        cls.unsigned=signed.gate.transform_spec(source,Path('/magpie'),'500202')
        cls.env={'TIFLO_SIGNING_EXISTING_ONLY':'1','TIFLO_SAFE_INTERNAL_SIGNING_ONLY':'1','TIFLO_IOS_MARKETING_VERSION':'1.7.3','TIFLO_IOS_BUILD_NUMBER':'500202','IOS_PROFILE_APP_NAME':'UNIT TEST ONLY APP','IOS_PROFILE_EXTENSION_NAME':'UNIT TEST ONLY EXTENSION'}
    def test_explicit_context_and_profiles(self):
        for key in self.env:
            env=dict(self.env);del env[key]
            with self.assertRaises(ValueError):signed.signed_spec(self.unsigned,'500202',env)
        with self.assertRaises(ValueError):signed.signed_spec(self.unsigned,'500203',self.env)
        with self.assertRaises(ValueError):signed.signed_spec(self.unsigned,'500202',{**self.env,'IOS_PROFILE_EXTENSION_NAME':self.env['IOS_PROFILE_APP_NAME']})
    def test_exact_signed_spec(self):
        result=signed.signed_spec(self.unsigned,'500202',self.env)
        self.assertEqual(result.count('CODE_SIGNING_ALLOWED: YES'),2)
        self.assertEqual(result.count('CODE_SIGN_STYLE: Manual'),2)
        self.assertEqual(result.count('deploymentTarget: "17.0"'),2)
        self.assertIn('TIFLO_NEURAL_SAFE_INTERNAL_BETA',result)
        self.assertEqual(result.count('remove-embedded-static-neural-frameworks.py'),1)
        self.assertIn('postBuildScripts:\n      - name: Excluir copias de bibliotecas neuronales estaticas',result)
        for bad in ('MediaPipe','TIFLO_NEURAL_SAFE_DIAGNOSTIC','TIFLO_MOSS_DIAGNOSTIC'):
            with self.assertRaises(ValueError):signed.signed_spec(self.unsigned+'\n'+bad,'500202',self.env)
    def test_runtime_exclusion_distinguishes_notice(self):
        self.assertTrue(signed.prohibited_runtime_path('Payload/App.app/Frameworks/MediaPipeTasksCommon.framework/MediaPipeTasksCommon'))
        self.assertTrue(signed.prohibited_runtime_path('Payload/App.app/moss-pins.json'))
        self.assertTrue(signed.prohibited_runtime_path('Payload/App.app/phonon-model.tflite'))
        self.assertFalse(signed.prohibited_runtime_path('Payload/App.app/MediaPipeLICENSE.txt'))
        self.assertFalse(signed.prohibited_runtime_path('Payload/App.app/Frameworks/onnxruntime.framework/onnxruntime'))
if __name__=='__main__':unittest.main()

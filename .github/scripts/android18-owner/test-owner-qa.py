#!/usr/bin/env python3
"""Actual-source staging and synthetic verification regressions; no APK claimed."""
import hashlib
import pathlib
import tempfile
import shutil
import unittest
from importlib.machinery import SourceFileLoader

HERE=pathlib.Path(__file__).resolve().parent
REPO=HERE.parent.parent.parent
stage=SourceFileLoader("owner_stage",str(HERE/"stage-owner-qa.py")).load_module()
verify=SourceFileLoader("owner_verify",str(HERE/"verify-owner-qa.py")).load_module()
NATIVE="android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/"
FILES=[
    "mobile/android/app/build.gradle",
    "mobile/android/app/src/main/java/com/tifloacosta/app/TifloAcostaApplication.java",
    "mobile/android/app/src/independentTest/AndroidManifest.xml",
    "android-native-prototype/library/build.gradle",
    "android-native-prototype/neural-runtime-candidate/gradle.gradle",
    "android-native-prototype/neural-runtime-candidate/prepare-magpie-runtime.sh",
    "android-native-prototype/neural-runtime-candidate/release/ReaderNeuralAndroid18RuntimeRegistry.kt",
    *[NATIVE+name+".kt" for name in ["ReaderNeuralApprovedManifest","ReaderNeuralAndroid18Scope",
          "ReaderNeuralInstallController","NativePrototypeActivity"]]
]
class StageTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root=pathlib.Path(self.temp.name)
        self.original={}
        for name in FILES:
            source=REPO/name
            self.original[name]=hashlib.sha256(source.read_bytes()).digest()
            target=self.root/name
            target.parent.mkdir(parents=True,exist_ok=True)
            shutil.copyfile(source,target)
    def test_refuses_normal_checkout(self):
        with self.assertRaisesRegex(ValueError,"disposable"):
            stage.stage(self.root)
    def test_exact_owner_isolation(self):
        (self.root/".git").write_text("gitdir: synthetic-test\n")
        stage.stage(self.root)
        staged=(self.root/(NATIVE+"ReaderNeuralApprovedManifest.kt")).read_text()
        self.assertIn("ownerQA:Boolean=false",staged)
        self.assertIn("return ReaderNeuralAndroid18OwnerQARegistry.manifest()",staged)
        self.assertIn("applicationIdSuffix \".pruebas18\"",(self.root/FILES[0]).read_text())
        self.assertIn("if (publicReview) throw",(self.root/FILES[4]).read_text())
        for name,digest in self.original.items():
            self.assertEqual(digest,hashlib.sha256((REPO/name).read_bytes()).digest())
    def test_changed_baseline_fails_closed(self):
        (self.root/".git").write_text("gitdir: synthetic-test")
        (self.root/(NATIVE+"ReaderNeuralApprovedManifest.kt")).write_text("different")
        with self.assertRaisesRegex(ValueError,"source shape"):
            stage.stage(self.root)

class ArtifactTest(unittest.TestCase):
    def setUp(self):
        self.badging=("package: name='com.tifloacosta.app.pruebas18' versionCode='1' versionName='1.8-owner-qa'\n"
            "application-label:'TifloAcosta Pruebas 1.8'\n"
            "launchable-activity: name='com.tifloacosta.nativeprototype.NativePrototypeActivity' label='TifloAcosta Pruebas 1.8'")
        self.manifest=('A: android:allowBackup=(type 0x12)0x0\nA: android:authorities="com.tifloacosta.app.pruebas18.fileprovider"\n'
            'A: android:authorities="com.tifloacosta.app.pruebas18.readerprovider"\nandroid.intent.action.SEND android.intent.action.SEND_MULTIPLE')
        self.dex=[b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18OwnerQARegistry;",
                  b"TIFLO_ANDROID18_OWNER_QA_NO_PUBLIC_APPROVAL",
                  b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18RuntimeRegistry;",
                  verify.PACKAGE.encode(),*verify.checks.CONSENT_MARKERS]
    def test_exact_identity(self):
        verify.identity(self.badging,self.manifest)
    def test_official_package_refused(self):
        with self.assertRaisesRegex(ValueError,"Wrong package"):
            verify.identity(self.badging.replace(".pruebas18",""),self.manifest)
    def test_production_provider_refused(self):
        with self.assertRaisesRegex(ValueError,"Non-isolated"):
            verify.identity(self.badging,self.manifest+'\nA: android:authorities="com.tifloacosta.app.fileprovider"')
    def test_production_push_refused(self):
        with self.assertRaisesRegex(ValueError,"push"):
            verify.identity(self.badging,self.manifest+"\ncom.tifloacosta.app.NativePushConsentReceiver")
    def test_exact_private_dex(self):
        verify.verify_dex(self.dex)
    def test_public_provider_refused(self):
        with self.assertRaisesRegex(ValueError,"Forbidden"):
            verify.verify_dex(self.dex+[b"Lcom/tifloacosta/nativeprototype/ReaderNeuralAndroid18PublicApprovalRegistry;"])
    def test_owner_marker_required(self):
        with self.assertRaisesRegex(ValueError,"Missing owner"):
            verify.verify_dex(self.dex[1:])
    def test_assent_required(self):
        with self.assertRaisesRegex(ValueError,"assent"):
            verify.verify_dex(self.dex[:-1])

if __name__=="__main__":
    unittest.main()

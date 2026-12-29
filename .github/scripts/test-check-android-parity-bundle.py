import importlib.util
import pathlib
import tempfile
import unittest
from unittest.mock import patch
import zipfile

spec = importlib.util.spec_from_file_location(
    "checker", pathlib.Path(__file__).with_name("check-android-parity-bundle.py"))
checker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checker)


class PackageGateTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = pathlib.Path(self.temp.name)
        self.aab = self.root / "example.aab"
        self.mapping = self.root / "mapping.txt"
        self.mapping.write_text("example.Foo -> a:\n")
        self.manifest = self.root / "manifest.xml"
        self.xml = """<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.tifloacosta.app">
            <uses-permission android:name="android.permission.RECORD_AUDIO" android:maxSdkVersion="2147483647"/>
            <uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
            <application><activity android:name="com.tifloacosta.nativeprototype.NativePrototypeActivity">
              <intent-filter><action android:name="android.intent.action.MAIN"/>
              <category android:name="android.intent.category.LAUNCHER"/></intent-filter>
            </activity></application></manifest>"""
        self.manifest.write_text(self.xml)

    def tearDown(self):
        self.temp.cleanup()

    def bundle(self, missing=None, dex=b"dex\n035\0", extra=None):
        with zipfile.ZipFile(self.aab, "w") as archive:
            for abi in checker.ABIS:
                for library in checker.LIBRARIES:
                    entry = f"base/lib/{abi}/{library}"
                    if entry != missing:
                        archive.writestr(entry, b"fixture")
            archive.writestr("base/dex/classes.dex", dex)
            if extra:
                archive.writestr(*extra)

    @patch.object(checker, "check_native")
    def test_valid_inventory(self, native):
        self.bundle()
        checker.check_manifest(self.manifest)
        checker.check_bundle(self.aab, self.mapping)
        self.assertEqual(native.call_count, 12)

    def test_wrong_package(self):
        self.manifest.write_text(self.xml.replace("com.tifloacosta.app", "com.tifloacosta.app.pruebas"))
        with self.assertRaisesRegex(ValueError, "official package"):
            checker.check_manifest(self.manifest)

    def test_disabled_microphone(self):
        self.manifest.write_text(self.xml.replace("2147483647", "18"))
        with self.assertRaisesRegex(ValueError, "permission is disabled"):
            checker.check_manifest(self.manifest)

    def test_missing_native_launcher(self):
        self.manifest.write_text(self.xml.replace("android.intent.category.LAUNCHER", "other"))
        with self.assertRaisesRegex(ValueError, "native launcher"):
            checker.check_manifest(self.manifest)

    @patch.object(checker, "check_native")
    def test_missing_shazam_library(self, native):
        self.bundle(missing="base/lib/x86/libsigx.so")
        with self.assertRaisesRegex(ValueError, "Required native library absent"):
            checker.check_bundle(self.aab, self.mapping)

    @patch.object(checker, "check_native")
    def test_hmef_descriptor_in_feature(self, native):
        self.bundle(extra=("feature/dex/classes2.dex", b"dex\n035\0Lorg/apache/poi/hmef/Thing;"))
        with self.assertRaisesRegex(ValueError, "HMEF descriptor"):
            checker.check_bundle(self.aab, self.mapping)

    def test_hmef_mapping(self):
        self.bundle()
        self.mapping.write_text("org.apache.poi.hmef.HMEFMessage -> a.b:\n")
        with self.assertRaisesRegex(ValueError, "HMEF present"):
            checker.check_bundle(self.aab, self.mapping)

    @patch.object(checker, "check_native")
    def test_raw_sdk_forbidden(self, native):
        self.bundle(extra=("base/assets/lib.aar", b"fixture"))
        with self.assertRaisesRegex(ValueError, "raw AAR"):
            checker.check_bundle(self.aab, self.mapping)

    def test_wrong_elf_abi(self):
        data = bytearray(b"\x7fELF" + b"\x02\x01" + bytes(14))
        data[18:20] = (62).to_bytes(2, "little")
        with self.assertRaisesRegex(ValueError, "Wrong ABI"):
            checker.check_native(data, "arm64-v8a", "fixture.so")


if __name__ == "__main__":
    unittest.main()

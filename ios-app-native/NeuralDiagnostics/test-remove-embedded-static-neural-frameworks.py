#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import plistlib
import tempfile
import unittest

spec = importlib.util.spec_from_file_location("static", Path(__file__).with_name("remove-embedded-static-neural-frameworks.py"))
static = importlib.util.module_from_spec(spec)
spec.loader.exec_module(static)

class StaticFrameworkTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.app = Path(self.temp.name) / "Test.app"
        self.app.mkdir()
        (self.app / "Info.plist").write_bytes(plistlib.dumps({"CFBundleExecutable": "Test"}))
        (self.app / "Test").write_bytes(b"test")
        self.framework = self.app / "Frameworks" / "onnxruntime.framework"
        self.framework.mkdir(parents=True)
        (self.framework / "Info.plist").write_bytes(plistlib.dumps({"CFBundleExecutable":"onnxruntime","MinimumOSVersion":"15.1"}))

    def test_strip_empty_static_copy(self):
        static.clean(self.app, lambda _: b"/app/Test:\n /usr/lib/libSystem.B.dylib")
        self.assertFalse(self.framework.exists())
        self.assertEqual((self.app / "Test").read_bytes(), b"test")

    def test_strip_static_archive_only(self):
        (self.framework / "onnxruntime").write_bytes(b"!<arch>\n")
        static.clean(self.app, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        self.assertFalse(self.framework.exists())

    def test_dont_remove_dynamic_dependency(self):
        with self.assertRaises(ValueError):
            static.clean(self.app, lambda _: b"App:\n @rpath/onnxruntime.framework/onnxruntime (compatibility version 1.0.0)")
        self.assertTrue(self.framework.exists())

    def test_dont_remove_resources_or_dynamic_binary(self):
        unexpected = self.framework / "PrivacyInfo.xcprivacy"
        unexpected.write_bytes(b"resource")
        with self.assertRaises(ValueError):
            static.clean(self.app, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        unexpected.unlink()
        (self.framework / "onnxruntime").write_bytes(b"dynamic")
        with self.assertRaises(ValueError):
            static.clean(self.app, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        self.assertTrue(self.framework.exists())

    def test_require_link_map_evidence_for_both_sdks(self):
        data = b"# Object files:\n[1] /a/onnxruntime.framework/onnxruntime(foo.o)\n[2] /a/SherpaOnnxC.framework/SherpaOnnxC(bar.o)\n# Sections:\n"
        static.verify_link_map(data)
        with self.assertRaises(ValueError):
            static.verify_link_map(data.replace(b"SherpaOnnxC", b"other"))

    def test_reject_ipa_containing_static_copy(self):
        base = "Payload/Test.app/"
        with self.assertRaises(ValueError):
            static.verify_ipa_names([base+"Frameworks/onnxruntime.framework/Info.plist"],base)
        static.verify_ipa_names([base+"Test"],base)

if __name__ == "__main__":
    unittest.main()

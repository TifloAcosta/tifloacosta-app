#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import plistlib
import tempfile
import unittest
from unittest.mock import patch
from types import SimpleNamespace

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
        info = {"CFBundleExecutable":"onnxruntime","CFBundleIdentifier":"com.microsoft.onnxruntime","CFBundleShortVersionString":"1.28.2","MinimumOSVersion":"13.0"}
        (self.framework / "Info.plist").write_bytes(plistlib.dumps(info))
        self.source = Path(self.temp.name) / "artifacts"
        self.original = self.source / "onnxruntime-libs" / "OnnxruntimeIOS" / "onnxruntime.xcframework" / "ios-arm64" / "onnxruntime.framework"
        self.original.mkdir(parents=True)
        (self.original / "Info.plist").write_bytes(plistlib.dumps(info))
        (self.original / "onnxruntime").write_bytes(b"!<arch>\n")

    def test_strip_empty_static_copy(self):
        static.clean(self.app, self.source, lambda _: b"/app/Test:\n /usr/lib/libSystem.B.dylib")
        self.assertFalse(self.framework.exists())
        self.assertEqual((self.app / "Test").read_bytes(), b"test")

    def test_strip_static_archive_only(self):
        (self.framework / "onnxruntime").write_bytes(b"!<arch>\n")
        static.clean(self.app, self.source, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        self.assertFalse(self.framework.exists())

    def test_dont_remove_dynamic_dependency(self):
        with self.assertRaises(ValueError):
            static.clean(self.app, self.source, lambda _: b"App:\n @rpath/onnxruntime.framework/onnxruntime (compatibility version 1.0.0)")
        self.assertTrue(self.framework.exists())

    def test_dont_remove_resources_or_dynamic_binary(self):
        unexpected = self.framework / "PrivacyInfo.xcprivacy"
        unexpected.write_bytes(b"resource")
        with self.assertRaises(ValueError):
            static.clean(self.app, self.source, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        unexpected.unlink()
        (self.framework / "onnxruntime").write_bytes(b"dynamic")
        with patch.object(static.subprocess, "check_output", return_value="not a dylib"), patch.object(static.subprocess, "run", return_value=SimpleNamespace(returncode=0,stdout="",stderr="")):
            with self.assertRaises(ValueError):
                static.clean(self.app, self.source, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        self.assertTrue(self.framework.exists())

    def test_reject_nonstatic_original(self):
        (self.original / "onnxruntime").write_bytes(b"dynamic")
        with self.assertRaises(ValueError):
            static.clean(self.app, self.source, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        self.assertTrue(self.framework.exists())

    def test_reject_unexpected_original_resource(self):
        (self.original / "PrivacyInfo.xcprivacy").write_bytes(b"resource")
        with self.assertRaises(ValueError):
            static.clean(self.app, self.source, lambda _: b"App:\n /usr/lib/libSystem.B.dylib")
        self.assertTrue(self.framework.exists())

    def test_wrapper_without_code_or_exports(self):
        stub = self.framework / "onnxruntime"
        stub.write_bytes(b"stub")
        with patch.object(static.subprocess, "check_output", side_effect=["MH_MAGIC_64 ARM64 DYLIB", "Section\n sectname __text\n size 0x0\n flags 0x80000400\n"]), patch.object(static.subprocess, "run", return_value=SimpleNamespace(returncode=0,stdout="",stderr="")):
            static.verify_generated_stub(stub)

    def test_wrapper_with_executable_instructions(self):
        stub = self.framework / "onnxruntime"
        stub.write_bytes(b"stub")
        with patch.object(static.subprocess, "check_output", side_effect=["MH_MAGIC_64 ARM64 DYLIB", "Section\n sectname __text\n size 0x4\n flags 0x80000400\n"]), patch.object(static.subprocess, "run", return_value=SimpleNamespace(returncode=0,stdout="",stderr="")):
            with self.assertRaises(ValueError):
                static.verify_generated_stub(stub)

    def test_wrapper_with_exported_symbol(self):
        stub = self.framework / "onnxruntime"
        stub.write_bytes(b"stub")
        with patch.object(static.subprocess, "check_output", side_effect=["MH_MAGIC_64 ARM64 DYLIB", "No sections"]), patch.object(static.subprocess, "run", return_value=SimpleNamespace(returncode=0,stdout="0000000000 T _unexpected",stderr="")):
            with self.assertRaises(ValueError):
                static.verify_generated_stub(stub)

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

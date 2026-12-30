import hashlib
import importlib.util
import json
import pathlib
import tempfile
import unittest

spec=importlib.util.spec_from_file_location("review",pathlib.Path(__file__).with_name("prepare-reviewed-public18.py"))
module=importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

class ReviewTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root=pathlib.Path(self.temp.name)
        (self.root/"evidence").mkdir()
        self.catalog=self.root/"catalog.json"
        self.catalog.write_bytes(b"fixture catalog only")
        self.target=self.root/"generated.kt"
        self.review={
            "schema":1,"version":"1.8","scope":"google-play-public-18-86","audience":"GOOGLE_PLAY",
            "packagingCommit":module.CANDIDATE_COMMIT,"packagingRun":module.CANDIDATE_RUN,
            "catalogSHA256":module.sha(self.catalog.read_bytes()),
            "scopeReviews":{key:{"status":"reviewed-public","evidenceSHA256":self.fixture(key)} for key in module.SCOPES},
            "engines":{key:{"status":"reviewed-public","runtimeEvidence":self.fixture(key+" runtime"),
                "readingEvidence":self.fixture(key+" reading"),"distributionEvidence":self.fixture(key+" distribution"),
                "additionalPackageLicenses":[{"license":"NVIDIA-Open-Model-License","evidenceSHA256":self.fixture(key+str(i))}
                     for i in range(3)] if key=="magpie" else []} for key in module.ENGINES}}
    def fixture(self,name):
        data=("SYNTHETIC UNIT TEST ONLY "+name).encode()
        digest=hashlib.sha256(data).hexdigest()
        (self.root/"evidence"/digest).write_bytes(data)
        return digest
    def run_review(self):
        (self.root/"review.json").write_text(json.dumps(self.review))
        module.prepare(self.root,self.catalog,self.target)
    def test_exact_review_emits_four_engine_records(self):
        self.run_review()
        out=self.target.read_text()
        for engine in module.ENGINES:
            self.assertIn('"'+engine+'" to Engine(',out)
        self.assertNotIn("SYNTHETIC UNIT TEST",out)
    def test_reject_ios_audience(self):
        self.review["audience"]="APP_STORE"
        with self.assertRaises(ValueError):self.run_review()
        self.assertFalse(self.target.exists())
    def test_reject_stale_packaging_review(self):
        self.review["packagingCommit"]="031a7d3eaf7a8b64ce33989ffb47c5749a802273"
        self.review["packagingRun"]=52625506314
        with self.assertRaises(ValueError):self.run_review()
        self.assertFalse(self.target.exists())
    def test_missing_engine(self):
        del self.review["engines"]["magpie"]
        with self.assertRaises(ValueError):self.run_review()
    def test_missing_physical_test(self):
        del self.review["scopeReviews"]["physicalAndroidPlayback"]
        with self.assertRaises(ValueError):self.run_review()
    def test_missing_evidence(self):
        digest=self.review["engines"]["magpie"]["runtimeEvidence"]
        (self.root/"evidence"/digest).unlink()
        with self.assertRaises(ValueError):self.run_review()
    def test_wrong_bytes(self):
        digest=self.review["engines"]["kokoro"]["readingEvidence"]
        (self.root/"evidence"/digest).write_bytes(b"changed")
        with self.assertRaises(ValueError):self.run_review()
    def test_catalog_changed(self):
        self.catalog.write_bytes(b"different")
        with self.assertRaises(ValueError):self.run_review()
    def test_same_evidence_is_not_three_reviews(self):
        self.review["engines"]["kokoro"]["readingEvidence"]=self.review["engines"]["kokoro"]["runtimeEvidence"]
        with self.assertRaises(ValueError):self.run_review()
    def test_license_required(self):
        self.review["engines"]["magpie"]["additionalPackageLicenses"].pop()
        with self.assertRaises(ValueError):self.run_review()

if __name__=="__main__":
    unittest.main()

#!/usr/bin/env python3
"""Generate compiled Android 1.8 approvals from independently reviewed evidence.

The successful integrated package run attests packaging only. The supplied
review must also include actual Android device/reading/distribution records.
No study/beta/iOS evidence is accepted as approval by this entry point.
"""
import hashlib
import json
import pathlib
import re
import sys

ENGINES = {"kokoro", "kitten-pico-es", "supertonic3", "magpie"}
SCOPES = {"retainedNativeLinkage", "retainedLicenseNotices", "excludedEngineAbsence",
          "retainedRuntimeScope", "publicDistributionRights", "manualReleaseAuthorization",
          "physicalAndroidPlayback", "talkBackAndExports"}
CANDIDATE_COMMIT = "031a7d3eaf7a8b64ce33989ffb47c5749a802273"
CANDIDATE_RUN = 52625506314

def require(condition, message):
    if not condition:
        raise ValueError(message)

def sha(data):
    return hashlib.sha256(data).hexdigest()

def verified_hash(directory, value):
    require(isinstance(value, str) and re.fullmatch(r"[a-f0-9]{64}", value)
            and len(set(value)) > 1, "Invalid evidence hash")
    file = directory / "evidence" / value
    require(file.is_file() and not file.is_symlink() and 0 < file.stat().st_size <= 64 * 1024 * 1024,
            "Missing actual review evidence: " + value)
    require(sha(file.read_bytes()) == value, "Evidence content mismatch: " + value)
    return value

def prepare(directory, catalog, target):
    directory = pathlib.Path(directory)
    source = directory / "review.json"
    require(source.is_file() and not source.is_symlink() and source.stat().st_size <= 65536,
            "Missing Android review.json")
    review = json.loads(source.read_text(encoding="utf-8"))
    require(review.get("schema") == 1 and review.get("version") == "1.8"
            and review.get("scope") == "google-play-public-18-86" and review.get("audience") == "GOOGLE_PLAY"
            and review.get("packagingCommit") == CANDIDATE_COMMIT and review.get("packagingRun") == CANDIDATE_RUN,
            "Wrong platform, public scope, version or verified candidate")
    require(review.get("catalogSHA256") == sha(pathlib.Path(catalog).read_bytes()), "Catalog changed since review")
    require(set(review.get("scopeReviews", {})) == SCOPES, "Incomplete scope review")
    for row in review["scopeReviews"].values():
        require(row.get("status") == "reviewed-public", "Unreviewed release requirement")
        verified_hash(directory, row.get("evidenceSHA256"))
    require(set(review.get("engines", {})) == ENGINES, "Exact four engines required")
    entries = []
    for name in sorted(ENGINES):
        row = review["engines"][name]
        require(row.get("status") == "reviewed-public", "Unreviewed engine: " + name)
        hashes = [verified_hash(directory, row.get(field)) for field in
                  ("runtimeEvidence", "readingEvidence", "distributionEvidence")]
        require(len(set(hashes)) == 3, "Runtime, reading and distribution require distinct evidence: " + name)
        licenses = row.get("additionalPackageLicenses", [])
        require([item.get("license") for item in licenses] ==
                (["NVIDIA-Open-Model-License"] * 3 if name == "magpie" else []),
                "Incorrect additional package license inventory: " + name)
        extra = [verified_hash(directory, item.get("evidenceSHA256")) for item in licenses]
        quote = lambda value: '"' + value + '"'
        entries.append('        "' + name + '" to Engine(' + ", ".join(map(quote, hashes)) +
                       ", listOf(" + ", ".join(map(quote, extra)) + "))")
    body = """package com.tifloacosta.nativeprototype

import com.tifloacosta.nativeprototype.ReaderNeuralAndroid18PublicApprovalFactory.Engine

// Generated from hash-verified independent Android public review records.
@androidx.annotation.Keep
internal class ReaderNeuralAndroid18PublicApprovalRegistry : ReaderNeuralApprovedManifest.PublicProvider {
    override fun publicApprovals() = ReaderNeuralAndroid18PublicApprovalFactory.approvals(mapOf(
""" + ",\n".join(entries) + "\n    ))\n}\n"
    target = pathlib.Path(target)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(body, encoding="utf-8")

if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit("usage: prepare-reviewed-public18.py REVIEW_DIR CATALOG_JSON OUTPUT_KT")
    prepare(*sys.argv[1:])

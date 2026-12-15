# Joint neural integration candidate — 2026-12-15

Base: f27c512b40236d78857aa300758f3ec8120f65d5. The source and test changes from the six diagnostic branches are combined in this branch. Their workflows and run-request markers are intentionally not copied: avoid accidental simultaneous builds or release changes. The registry combines the three new adapter hooks, guarded by their original flags. No new flag is enabled; no new model approval is granted; no signing or distribution workflow is altered.

Evidence (isolated tests, not app certification):
- MOSS: 49404323307, seven languages and iPhoneOS build, before new adapter/package changes.
- Magpie: 49494581427, iPhoneOS ARM64 static link plus Mac CPU corpus of thirteen combinations, before new adapter/bridge changes.
- Phonon: 49502582599, five voices successful on ARM64 simulator. Kokoro LiteRT failed to initialize.
- Supertonic and Kitten: 49507358902, 19 + 4 native simulator syntheses and cancellation/recovery; unsigned iPhoneOS build. Kitten fixture used independently verified extracted matrices.
- Kokoro ONNX: 49509174722, 18 of 22 additional voices generated audio using Swift phonemizers and ONNX Runtime on Mac. Hindi blocked by unsupported U+0266 and apostrophe in two samples; four Hindi voices remain in scope. This evidence is not a native iOS runtime validation. Existing 32-voice candidate language gate unchanged.

Next: validate each updated adapter on its own diagnostic branch, resolve Hindi without silently deleting symbols, complete exact model authorization and tokenizer install source, wire native dependencies and build conditions in a separate unsigned candidate configuration, run 102-entry and four-use-path tests, review all notices and accessibility, then verify exact audit and signed internal-only build. No changes to main, development, Android or budget. Do not treat this combined source snapshot as a distributable build.

## Authorized scope adjustment — 2026-12-15
Final Hindi experiment 49573822596 completed at 15:21 UTC with Hindi-specific failure: U+0266 to h allowed all four Hindi voices to synthesize the first sample, but the second sample remained blocked by ASCII apostrophe. All 18 non-Hindi additional voices generated both samples. No more Hindi remediation for this release, per Tony's explicit instruction. Target is six engines and 98 voices: Kokoro 50 (exclude only SIDs 31–34: hf_alpha, hf_beta, hm_omega, hm_psi), Phonon 5, Supertonic 19, Kitten 4, MOSS 7, Magpie 13. Preserve original model pins, 54-row tensor and immutable SIDs; defer Hindi from exposed catalog, previews, candidate approvals and release gates, not from original model inventory. No silent substitution. Scope decision recorded; catalog/runtime/tests still require implementation and validation. Phonon independent reader test 49564342620 succeeded for all five voices, WAV, cancellation/recovery and unsigned iPhoneOS build. No TestFlight upload until all remaining gates pass.

Applied exact iOS scope projection: 98 entries and 40 unchanged previews, shared canonical research catalog and Android remain untouched. Preserve all 54 model SIDs, explicitly exclude four deferred SIDs in iOS runtime selection. Do not equate this scope check with functional validation or grant new approvals.

## Kokoro iOS functional result and joint wiring
Scope run 49582373361 succeeded. Native engine simulator run 49586575879, job 152692085027, succeeded: 37 WAV renders, all SIDs 35–52, rejection of SIDs 31–34, cancellation and recovery. Preserve the exact three source blobs at speech-swift e2fbb6d3de66ab5cb60440608ce1567e12778e87; only the unsigned joint diagnostic enables the extended frontend. All 50 retained Kokoro identities can be registered by that diagnostic; this is not full reading-fidelity certification. Additional notices are discoverable only when actually packaged. Existing sign-only project and distribution gates remain unchanged.

## Installation and native Kitten archive
The candidate's exact NPZ importer is shared with the simulator test rather than substituting pre-extracted matrices; compare all four against independent verified matrices. The redirect allowlist now includes the exact 16 MOSS files, two Magpie weights and the tested Phonon source only. This does not authorize distribution or cover Magpie tokenizer archive extraction, or certify live HTTP endpoints. No arbitrary host/path permission added. Phonon full immutable revision and actual redirects remain to be confirmed.

## Fixed Magpie archive members
Run 49625087771 verified all ten final members; earlier TAR occurrences of the Hindi dictionary/config are superseded in the original archive. Download only the exact byte ranges of the verified final files, with per-member size and SHA256 checked by existing transactional model store. For resume, offset is relative to the member and translated to absolute archive position; HTTP 206 and exact total/range/strong ETag on resume are mandatory. No generic archive extractor or redistribution host. This path remains diagnostic until installation and distribution approvals complete.

## Unsigned joint registry
All six engines can be evaluated together with 98 exact catalog IDs through the existing installer and adapter interface. New MOSS/Magpie/Phonon packages use a separate diagnostic identity namespace and only the unsigned joint bundle ID may resolve them. No license approval objects were fabricated; public and signed candidate configurations retain their prior gates. Live installation and synthesis in the joint app, source terms, notice packaging and signing remain to be verified.

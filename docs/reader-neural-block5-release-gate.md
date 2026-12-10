# TifloLector block 5 — release gate (10 December 2026)

Research is not an approved runtime or permission to distribute. Keep the approved package manifest and runtime adapter registries empty until the release gates below are met. Preserve iOS 17 and Android API 26 minimums; eligible hardware may receive additional variants without excluding older devices from the application.

## Evidence already obtained

- Sherpa 2.0.4 official AAR and iOS static framework pinned by SHA256; four Android architectures and 16 KiB ELF alignment; iOS unsigned device build and simulator synthesis.
- Isolated English Kokoro v0_19 and actual reader owner/PCM contract tests on both platforms. This is not a licensed distributable configuration.
- Spanish Kokoro v1.0 INT8: 28 ef_dora, 29 em_alex, 53 em_santa verified in ONNX metadata. 12 valid PCM clips per platform with precomputed phonemes (48540789541). Android end-to-end from text using one ORT 1.28.2 shared library (48543555541). iOS G2P isolated parity with Linux (48546718785). Combined iOS research workflow added; pending execution.
- G2P Northlight revision 2df88f5dbfbafc2dc6f23ea126a779578096bcea, encoder 7,442,863 bytes, decoder 8,760,593, tokenizer 56,791. Kokoro files revision 57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2: model 114,202,993, voices 28,200,960, tokens 687. Combined data **158,664,880 bytes** before license documents and metadata (151.32 MiB). Disk space is not RAM consumption.
- On both mobile emulators, synthesis was slower than or near real time. Do not promise continuous reading or use those figures to establish a physical-device compatibility threshold.
- MediaPipe conditional AAB extraction demonstrated API26 base only, API28 base plus engine. Does not demonstrate installation, actual Play delivery, or synthesis. Keep candidate; don't raise app minimum.

## Distribution security

- Existing production transfer rejects redirects. Confirmed upstream HF individual files match all pinned hashes; initial URLs return 302/307. Official source documents us.aws.cdn.hf.co as a CDN edge: https://huggingface.co/docs/hub/models-downloading. Test exact observed host and no broad wildcard, no bypass of TLS, no cookies/authorization/referrer, no secret query logging, maximum four hops, all sizes/SHA256 verified before activation. Test strong ETag and exact 206 Content-Range with new signed URLs. Never trust URL expiration or a CDN hostname alone as evidence of file integrity. Reject unexpected hosts and malformed Location; no redirects to user-defined URLs, local addresses or HTTP. If validator unavailable, restart safely rather than append unverified data.
- No production redirect support change until diagnostic succeeds and both platform policy tests cover malicious destinations, stale links, cancellations, wrong hashes, and partial file cleanup. Prefer official public sources and no additional hosting cost.

## Licenses — provisional inventory

- Kokoro original: Apache 2.0 declaration at https://huggingface.co/hexgrad/Kokoro-82M/blob/main/README.md. Exact INT8 package LICENSE size 11,358 and SHA256 cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30. Verify voice/model credits and notices from actual conversion chain, not solely repository badge.
- G2P Apache 2.0, Pankaj Garg 2026. At fixed revision, LICENSE SHA256 c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7, NOTICE 08223cff9d4e9f3ff798a34e4068df715d1ff834886f38cf5480b3b669a228cd, LICENSES.md 29f09288751f1e3ace00eeca649a73fbfbe96b7911a8378c6904a5e9acc5aeca. Upstream declares training lexicons CMUdict and French LIUM BSD-2, UniDic BSD-3 election, Santiago SLR34 Apache 2 (independently confirmed https://www.openslr.org/34/), Google homograph data and Electra Apache, Qwen synthetic English homograph sentences Apache. WikiPron CC-BY-SA evaluation only per author; no GPL sources trained on per author. Archive exact applicable notices, verify independently upstream and include readable credits in app/model distribution. No need to redistribute evaluation data, training corpus or executable G2P code downloaded at runtime.
- G2P Spanish training is Latin American seseo/yeismo; do not label Castilian-specific. French, English and Japanese isolated word inference not language release approval. Japanese unseen kanji explicitly limited upstream.
- Verify Sherpa AAR and XCFramework transitive licenses, exact ORT 1.28.2 binary notices and original Kokoro voice attributions. Do not approve model or runtime until complete.

## Integration and performance acceptance

1. Production adapter invokes same verified runtime; no duplicate ORT library, strict package lease, clean close and cancellation, no silent fallback, no network transmission of user text. Test release device ARM64 and all distributed Android ABIs; keep correct minimum OS and guard optional engines before allocation. Gate every model variant separately.
2. General text normalizer: numbers, dates, currency, punctuation, abbreviations, accented names, supported language boundaries, long fragments. Unsupported text must not be silently skipped. Compare spoken fidelity, not only nonzero PCM.
3. Exercise preview, long reading, pause/resume, navigation, marking, audio export and DAISY; cancel during synthesis, release memory, switch engine, close book and reopen; maintain exact position. Validate voice selection, accessible incompatible-device messages in all supported app languages.
4. Measure peak and steady RSS/PSS/swap, bitmap memory, repeated open/close, multiple books, process recovery and time to first clip. Android Play requirements communicated 9 December 2026 effective 15 February 2027: compare official P90 metrics and applicable DEX/R8 threshold (coordination #371). Synthetic/emulator readings are diagnostic only. Physical devices must establish safe per-variant RAM/storage requirements and sustained realtime reading; don't exclude more powerful models solely due to base devices.
5. No deployment, TestFlight or Play upload until authorization. No additional cost. No unapproved manifest entries or enabled voices. 

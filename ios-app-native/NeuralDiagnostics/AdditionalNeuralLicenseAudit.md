# Additional neural license audit — 2026-12-15

Scope: evidence collection for iOS internal 1.7.3; not an approval to distribute. Preserve the existing 21 notices and Kitten attribution. Do not modify the sign-only workflow or public build gates.

Verified exact Git object identities:
- NeMo-Speech.cpp abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8: Apache-2.0 LICENSE, NOTICE, THIRD_PARTY_NOTICES.md and miniaudio notice.
- llama.cpp gitlink bd4f514db14d87fded667787a7a963bfbaa98e89: MIT license.
- SentencePiece 31646a467d2051eb904e0b45de3a73e91fe1c1e3: main license and bundled Abseil, protobuf-lite, Darts and esaxx notices.
- MediaPipe dd1d0716a979cc3c94803df6c65c0cde3c53726e: source license only; binary SDK and transitive LiteRT notices remain to be checked.
- The existing pinned Supertonic OpenRAIL-M license and Kitten model card are included in the extra collection script.

Magpie and the nano codec: model cards declare NVIDIA Open Model License. The codec's exact model revision fc00890b604aa2de298d2641ffc6c5f6caf8c4d7 was checked. The Magpie exact revision 19806879b16d3f2ccf28fb112b1bcd16a3c7923e and full agreement still require captured immutable evidence. The official agreement dated 2025-10-24 allows royalty-free use subject to its conditions. Redistribution requires providing the agreement and a Notice attribution: "Licensed by NVIDIA Corporation under the NVIDIA Open Model License". See https://www.nvidia.com/en-us/agreements/enterprise-software/nvidia-open-model-license/. Preserve separate component terms, guardrails and applicable use conditions. Verify the tokenizer dictionaries' own rights and the exact binary link map. KenLM LGPL and optional dependency mentions in upstream notices do not prove inclusion; confirm actual build flags and symbols, rather than assuming either inclusion or exclusion.

MOSS: public TTS model page declares Apache-2.0; exact model and codec revisions 1a901c370ea95b087bb36ed0b6e227c51c9801ef and ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae still require verified model cards/licenses, including original reference-voice rights. Do not infer the codec license from the TTS license.

Kokoro and Phonon: independently review the exact LiteRT model revisions and MediaPipe binary/transitive notices. Existing ONNX/Sherpa Kokoro notices do not cover another model format automatically. Supertonic: review OpenRAIL-M restrictions, exact converted model attribution, and linked dependencies. Kitten: model card pinned, full upstream notice and local G2P review remain required.

Run prepare-extra-notices.py NEW_DIRECTORY to collect 13 pinned documents independently of existing app packaging. The collector does not download weights, alter approvals, sign or publish. Before internal TestFlight, review all remaining licenses, include the required copies and notices in the exact build and model installation path, and verify accessible display. No approval based only on filenames or a source license.

2026-12-15: Magpie live install and full original transfer regression passed in 49647922663 job 152912392247. Exact model metadata confirms both MOSS repositories Apache-2.0; both NVIDIA repositories declare other (NVIDIA Open Model License). Phonon exact tested binary revision e01ceb6d4b3ddbf46f4853a1d8795b02a2d3b550 predates README; Gradium original 31M English card at 52433c46975bfa13144c56204c9f4ee1c5b148aa declares Apache-2.0. Capture later conversion card only if its binary SHA256 and size are identical to the tested original. Still requires review of voice provenance and native dependencies.

## Reviewed exact model cards, 2026-12-15
Verified artifact 16930979792 SHA256 41d74654ca905766a2c8338fea3f11fdedfb47e10cf8f7ed2ab3f09c341d4007. Full immutable card pins in model-license-card-pins.json. Phonon conversion explicitly lists the five bundled voices and Apache-2.0; documented revision ee374c33f0f6f8ed1d9f761e21cdb97df6accfe8 contains the exact tested binary. Both MOSS ONNX cards declare Apache-2.0 independently. Magpie v2607 declares commercial use and five supplied voices; NVIDIA TTS references current web agreement while codec links June 2024 agreement PDF. Preserve both applicable agreement texts/attributions; verify exact dictionary rights, MOSS reference voice provenance and native dependency notices before any distribution. The cards are now reviewed, but this is not blanket legal clearance. Full Kokoro 50-voice native test requested; no signature or upload.

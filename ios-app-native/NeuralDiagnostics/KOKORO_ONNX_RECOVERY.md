# Kokoro ONNX recovery: 2026-12-15

The exact LiteRT model failed to initialize in MediaPipe with missing tokenizer (run 49502582599); the five Phonon voices passed. Do not retry the same binary without a correction.

The existing candidate uses pinned Kokoro ONNX/Sherpa with exact 54 speaker IDs and a local G2P frontend. Its diagnostic language gate currently admits 32 English, Spanish and French voices; the remaining 22 cover Hindi, Italian, Japanese, Portuguese and Mandarin. This guarded workflow preserves the existing independent 22-voice diagnostic, running pinned Swift phonemizers plus exact model inference via ONNX Runtime. It runs only on an explicit marker push once the current Mac diagnostic has ended. The report is retained even on failure. No signing or distribution.

This test is not a native iOS end-to-end certification and does not change the app language gate. All 54 voices remain in scope. Review phonemizer license and exact upstream sources, investigate unsupported tokens without silently dropping text, complete native iOS phonemizer/adapter tests for every voice, and check pronunciation, reading, preview, export and offline operation. The old LiteRT and new ONNX evidence must not be conflated.

# Magpie candidate reader integration

This branch prepares the thirteen approved-catalog combinations, exact TTS/codec identities and ten tokenizer member identities, serialized C handle lifetime, cancellation, and conversion of native 22050 Hz signed PCM to TifloLector's 24000 Hz WAV. No approval entries or signing flags are added.

TIFLO_MAGPIE_DIAGNOSTIC remains disabled. Before enabling it, wire the native static libraries and both Swift and C preprocessor conditions, verify the binary link map, provide a reviewed tokenizer installation path (the existing official downloader extracts pinned tar ranges, not independently downloadable member URLs), and confirm licensing of dictionaries and model weights. Tokenizer identity here checks name, size and digest; source authorization remains the compiled manifest's responsibility. The two GGUF model sources are matched exactly. No arbitrary download or redistribution is authorized.

Run the existing native bridge diagnostics, add iOS adapter/lease and WAV tests, and verify device performance plus preview, reading, audio and DAISY paths. The current isolated static link and Mac synthesis results do not prove these new Swift changes. No change to public release, signing or Android.

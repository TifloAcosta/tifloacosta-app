#!/usr/bin/env python3
"""Stage pinned ONNX and source code for the unsigned diagnostic only."""
import hashlib, pathlib, urllib.request, runpy
here = pathlib.Path(__file__).resolve().parent
fetch = runpy.run_path(str(here.parents[1] / "NeuralRuntimeCandidate/verify-supertonic-sherpa.py"))["fetch"]
assets = here / "Assets"
assets.mkdir(exist_ok=False)
model = "https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/"
g2p = "https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/"
for local, url, size, sha in [
    ("model_int8.onnx", model+"model.int8.onnx", 114202993, "75635ea3b85a32d00094dcdd61a258aba87c160f7c264c304a7b3ae9d734195e"),
    ("voices.bin", model+"voices.bin", 28200960, "1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29"),
    ("tokens.txt", model+"tokens.txt", 687, "6ebb6bb288f20f3ae8d004d3c2ca27697da27c037d75e81a60e2a6a663f95425"),
    ("g2p_encoder_int8.onnx", g2p+"onnx/g2p_encoder_int8.onnx", 7442863, "096c71ce8373bd6d4c364b9fb2b20d8bad069fe3377e8753bd0fe15547d4be7d"),
    ("g2p_decoder_int8.onnx", g2p+"onnx/g2p_decoder_int8.onnx", 8760593, "c49ed6acd4df71eb97cd9c85c91bdb9eb8b2dfbc603c3ce76773e8177b089b1f"),
    ("g2p_tokenizer.json", g2p+"g2p_tokenizer.json", 56791, "c91cf2b63537edbcd03a45bb27dc5be86ca8f870b972870e791655d9d947f124")
]:
    fetch(url, assets/local, (size,sha))
sources = here/"App"/"PinnedFrontend"
sources.mkdir(exist_ok=False)
base = "https://raw.githubusercontent.com/soniqo/speech-swift/e2fbb6d3de66ab5cb60440608ce1567e12778e87/"
for path, sha, dest in [
    ("Sources/KokoroTTS/LatinPhonemizer.swift", "e4805ca8474865b3b4d09b65358c37ce7fc6580c", sources/"LatinPhonemizer.swift"),
    ("Sources/KokoroTTS/JapanesePhonemizer.swift", "72d7922cc8cf5047fa54de9cb7c05996922e7204", sources/"JapanesePhonemizer.swift"),
    ("Sources/KokoroTTS/ChinesePhonemizer.swift", "2877aebade8e6425173f03ad83b4d467cddf1dc4", sources/"ChinesePhonemizer.swift"),
    ("LICENSE", "8340a9931225e516119c90f53e09abfe8413dd6a", assets/"speech-swift-LICENSE.txt")
]:
    with urllib.request.urlopen(base+path, timeout=60) as r:
        if not r.geturl().startswith("https://"): raise ValueError("Non-HTTPS redirect")
        data=r.read(1000001)
    if not data or len(data)>1000000 or hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()!=sha:
        raise ValueError("Frontend blob mismatch "+path)
    dest.write_bytes(data)
print("Pinned Kokoro model and three frontend sources prepared")

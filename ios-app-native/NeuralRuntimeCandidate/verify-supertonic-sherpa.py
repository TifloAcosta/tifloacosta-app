#!/usr/bin/env python3
"""Diagnostic only: verify pinned Sherpa Supertonic 3 assets and all catalog voices."""
import hashlib
import json
import math
import pathlib
import sys
import urllib.request

BASE = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/"
LICENSE = "https://huggingface.co/Supertone/supertonic-3/resolve/3cadd1ee6394adea1bd021217a0e650ede09a323/LICENSE"
PINS = {
    "duration_predictor.int8.onnx": (3700147, "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"),
    "text_encoder.int8.onnx": (36416150, "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"),
    "vector_estimator.int8.onnx": (78400833, "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"),
    "vocoder.int8.onnx": (25991073, "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"),
    "tts.json": (8253, "42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09"),
    "unicode_indexer.bin": (262144, "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"),
    "voice.bin": (517168, "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8"),
}
LICENSE_PIN = (15007, "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f")
TEXT = {
    "es": "Hola, esta es una prueba de lectura.",
    "en": "This is a reading test.",
    "de": "Dies ist ein Lesetest.",
    "fr": "Ceci est un test de lecture.",
    "it": "Questa è una prova di lettura.",
    "pt": "Este é um teste de leitura.",
    "ko": "이것은 읽기 테스트입니다.",
    "ja": "これは読み上げのテストです。",
    "hi": "यह पढ़ने का परीक्षण है।",
    "ar": "هذا اختبار للقراءة.",
}

def fetch(url, path, pin):
    size, digest = pin
    with urllib.request.urlopen(url, timeout=90) as response:
        if not response.geturl().startswith("https://"):
            raise ValueError("Non-HTTPS redirect")
        data = response.read(size + 1)
    if len(data) != size or hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("Pinned asset mismatch: " + path.name)
    path.write_bytes(data)
    print("Verified", path.name, size, digest, flush=True)

def main():
    import sherpa_onnx
    import numpy as np
    root = pathlib.Path(sys.argv[1])
    root.mkdir()
    report = pathlib.Path(sys.argv[2])
    for name, pin in PINS.items():
        fetch(BASE + name, root / name, pin)
    fetch(LICENSE, root / "OpenRAIL-M.txt", LICENSE_PIN)
    catalog = json.loads(pathlib.Path("ios-app-native/Resources/reader-neural-voice-catalog.json").read_text())
    voices = [v for v in catalog["voices"] if v["engine"] == "supertonic3"]
    expected = {(f"{sex}{i}", "es") for sex in ("F", "M") for i in range(1, 6)}
    expected |= set(zip(("F2","F3","F4","F5","M1","M2","M3","M4","M5"), ("en","de","fr","it","pt","ko","ja","hi","ar")))
    assert len(voices) == 19 and {(v["providerVoice"], v["providerLocale"]) for v in voices} == expected
    tts = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            supertonic=sherpa_onnx.OfflineTtsSupertonicModelConfig(
                duration_predictor=str(root / "duration_predictor.int8.onnx"),
                text_encoder=str(root / "text_encoder.int8.onnx"),
                vector_estimator=str(root / "vector_estimator.int8.onnx"),
                vocoder=str(root / "vocoder.int8.onnx"),
                tts_json=str(root / "tts.json"),
                unicode_indexer=str(root / "unicode_indexer.bin"),
                voice_style=str(root / "voice.bin"),
            ), num_threads=2)))
    results = []
    for voice in voices:
        name, lang = voice["providerVoice"], voice["providerLocale"]
        sid = int(name[1:]) - 1 + (5 if name[0] == "M" else 0)
        config = sherpa_onnx.GenerationConfig()
        config.sid = sid
        config.num_steps = 5
        config.extra["lang"] = lang
        audio = tts.generate(TEXT[lang], config)
        samples = np.asarray(audio.samples, dtype=np.float32)
        rate = int(audio.sample_rate)
        assert 8000 <= rate <= 96000 and rate // 10 <= samples.size <= rate * 30, voice["id"]
        assert np.isfinite(samples).all() and float(np.max(np.abs(samples))) > 0.0001, voice["id"]
        result = {"id": voice["id"], "sid": sid, "sampleRate": rate, "samples": int(samples.size), "peak": float(np.max(np.abs(samples)))}
        results.append(result)
        print(json.dumps(result), flush=True)
    report.write_text(json.dumps({"scope": "Sherpa Python diagnostic only; not iOS installation or distribution approval", "results": results}, indent=2))
if __name__ == "__main__":
    main()

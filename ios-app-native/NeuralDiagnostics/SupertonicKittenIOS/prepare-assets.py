#!/usr/bin/env python3
"""Prepare exact local model assets for unsigned simulator tests only."""
import pathlib
import runpy
import sys
import urllib.request
import hashlib

HERE = pathlib.Path(__file__).resolve().parent
CANDIDATE = HERE.parents[1] / "NeuralRuntimeCandidate"
supertonic = runpy.run_path(str(CANDIDATE / "verify-supertonic-sherpa.py"))
kitten = runpy.run_path(str(CANDIDATE / "verify-model-assets.py"))
assets = HERE / "Assets"
assets.mkdir(exist_ok=False)
super_root = assets / "Supertonic"
super_root.mkdir()
for name, pin in supertonic["PINS"].items():
    local = name.replace(".int8.onnx", "_int8.onnx")
    supertonic["fetch"](supertonic["BASE"] + name, super_root / local, pin)
supertonic["fetch"](supertonic["LICENSE"], super_root / "OpenRAIL-M.txt", supertonic["LICENSE_PIN"])
kitten_root = assets / "Kitten"
kitten_root.mkdir()
base = "https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/"
for local, remote in {"model.onnx":"kitten_tts_2_pico_es_int4.onnx", "voices.npz":"voices_es.npz", "vocab.json":"vocab.json"}.items():
    digest, size = kitten["ASSETS"]["kitten"][local]
    supertonic["fetch"](base + remote, kitten_root / local, (size, digest))
kitten["verify"](kitten_root.resolve(), kitten["ASSETS"]["kitten"])
kitten["export_kitten_voices"](kitten_root, kitten_root / "Matrices")
# The same exact frontend used by the app's Kitten adapter.
g2p = assets / "G2P"
g2p.mkdir()
base = "https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/"
for local, remote, size, digest in [
    ("g2p_encoder_int8.onnx", "onnx/g2p_encoder_int8.onnx", 7442863, "096c71ce8373bd6d4c364b9fb2b20d8bad069fe3377e8753bd0fe15547d4be7d"),
    ("g2p_decoder_int8.onnx", "onnx/g2p_decoder_int8.onnx", 8760593, "c49ed6acd4df71eb97cd9c85c91bdb9eb8b2dfbc603c3ce76773e8177b089b1f"),
    ("g2p_tokenizer.json", "g2p_tokenizer.json", 56791, "c91cf2b63537edbcd03a45bb27dc5be86ca8f870b972870e791655d9d947f124")
]:
    supertonic["fetch"](base + remote, g2p / local, (size, digest))
# Preserve pinned model-card evidence, not a distribution authorization.
with urllib.request.urlopen("https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/README.md", timeout=30) as response:
    if not response.geturl().startswith("https://"):
        raise ValueError("Non-HTTPS redirect")
    card = response.read(250001)
if len(card)>250000 or hashlib.sha256(card).hexdigest() != "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56":
    raise ValueError("Kitten model card mismatch")
(kitten_root / "KittenML-model-card.md").write_bytes(card)
print("Pinned Supertonic, Kitten and G2P assets ready for iOS diagnostic only.")

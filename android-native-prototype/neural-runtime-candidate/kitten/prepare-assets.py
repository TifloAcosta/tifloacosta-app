#!/usr/bin/env python3
"""Download exact iOS Kitten Pico ES and G2P inputs; isolated Android diagnostic only."""
import hashlib
import pathlib
import sys
import urllib.request

KITTEN = "https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/"
G2P = "https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/"
PINS = [
    (KITTEN, "kitten_tts_2_pico_es_int4.onnx", "model.onnx", 3967605, "53b72529e05b3bd92c754185cada01b9414947a6795a24540d792dcf2b7ad92c"),
    (KITTEN, "voices_es.npz", "voices.npz", 2089950, "832e908c27bc7f8e63dbd96e2a9b15c8e45c7c67b9fe2aff27435887ea2e7c07"),
    (KITTEN, "vocab.json", "vocab.json", 1313, "f96ba7baac25095152c28d9d23bca33685cd7411aad802f9fb1c9a3d2b06d046"),
    (G2P, "onnx/g2p_encoder_int8.onnx", "g2p_encoder_int8.onnx", 7442863, "096c71ce8373bd6d4c364b9fb2b20d8bad069fe3377e8753bd0fe15547d4be7d"),
    (G2P, "onnx/g2p_decoder_int8.onnx", "g2p_decoder_int8.onnx", 8760593, "c49ed6acd4df71eb97cd9c85c91bdb9eb8b2dfbc603c3ce76773e8177b089b1f"),
    (G2P, "g2p_tokenizer.json", "g2p_tokenizer.json", 56791, "c91cf2b63537edbcd03a45bb27dc5be86ca8f870b972870e791655d9d947f124"),
]

def fetch(url, path, limit, digest, exact=True):
    with urllib.request.urlopen(url, timeout=90) as response:
        if not response.geturl().startswith("https://"):
            raise ValueError("Non-HTTPS redirect")
        data = response.read(limit + 1)
    if len(data) > limit or (exact and len(data) != limit) or hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(f"Pin mismatch: {path.name}")
    path.write_bytes(data)
    print(f"Verified {path.name}, {len(data)} bytes")

def main(root):
    root.mkdir(exist_ok=False)
    model = root / "models"
    model.mkdir()
    for base, remote, local, size, digest in PINS:
        fetch(base + remote, model / local, size, digest)
    fetch(KITTEN + "README.md", root / "KittenML-model-card.md", 250000, "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56", False)
    fetch(G2P + "LICENSE", root / "G2P-LICENSE.txt", 10636, "c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7")

if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]))

#!/usr/bin/env python3
"""Stage two pinned model-license documents for the integrated candidate.
No model weights or claims of public distribution approval.
"""
import hashlib
import pathlib
import sys
import urllib.request

root = pathlib.Path(sys.argv[1])
notices = root / "notices"
assert notices.is_dir()
entries = [
    ("supertonic-openrail-m.txt", "https://huggingface.co/Supertone/supertonic-3/resolve/3cadd1ee6394adea1bd021217a0e650ede09a323/LICENSE", 15007, "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f", True),
    ("kitten-model-card.txt", "https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/README.md", 250000, "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56", False),
]
for name,url,cap,digest,exact in entries:
    with urllib.request.urlopen(url,timeout=90) as response:
        assert response.geturl().startswith("https://")
        data = response.read(cap + 1)
    assert len(data) <= cap and (not exact or len(data) == cap)
    assert hashlib.sha256(data).hexdigest() == digest, name
    (notices / name).write_bytes(data)
(notices / "KittenML-Attribution.txt").write_text("Kitten TTS 2 Pico — KittenML\nSpanish voice assets: Elena, Mateo, Pablo and Sofía.\nUpstream model: https://huggingface.co/KittenML/kitten-tts-2-pico\nRevision: a5632deac7d92f6178db814d933eba746a97f2dc\nModel card: https://huggingface.co/KittenML/kitten-tts-2-pico/blob/a5632deac7d92f6178db814d933eba746a97f2dc/README.md\nModel-card SHA-256: ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56\nLicense declared by the upstream model card: Apache License, Version 2.0.\nhttps://www.apache.org/licenses/LICENSE-2.0\n\nTifloAcosta extracts the selected voice matrix locally from the unchanged\nupstream voices archive and adjusts the output level if audio exceeds full scale.\nThe separate Spanish phonemizer is credited in the bundled G2P notices.\n",encoding="utf-8")
print("Additional pinned candidate notices verified: Supertonic and Kitten.")

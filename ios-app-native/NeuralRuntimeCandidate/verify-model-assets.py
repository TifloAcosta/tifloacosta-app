#!/usr/bin/env python3
"""Verify local inputs from the recorded neural diagnostics before native tests.

The Magpie check covers the F16 model and codec only. The tokenizer still needs
its own inventory. This tool neither downloads files nor approves distribution.
"""
import argparse
import hashlib
import tempfile
from pathlib import Path

# Evidence: Kitten 48133604866, Supertonic 48134124459, MOSS 48133619263,
# Magpie 48133629322. The MOSS directories keep graph sidecars beside the graphs.
ASSETS = {
    "supertonic": {
        "onnx/duration_predictor.onnx": ("c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db", None),
        "onnx/text_encoder.onnx": ("c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff", None),
        "onnx/vector_estimator.onnx": ("883ac868ea0275ef0e991524dc64f16b3c0376efd7c320af6b53f5b780d7c61c", None),
        "onnx/vocoder.onnx": ("085de76dd8e8d5836d6ca66826601f615939218f90e519f70ee8a36ed2a4c4ba", None),
        "LICENSE": ("0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f", None),
        "onnx/tts.json": ("42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09", None),
        "onnx/unicode_indexer.json": ("9bf7346e43883a81f8645c81224f786d43c5b57f3641f6e7671a7d6c493cb24f", None),
        "voice_styles/F1.json": ("bbdec6ee00231c2c742ad05483df5334cab3b52fda3ba38e6a07059c4563dbc2", None),
        "voice_styles/F2.json": ("7c722c6a72707b1a77f035d67f0d1351ba187738e06f7683e8c72b1df3477fc6", None),
        "voice_styles/F3.json": ("12f6ef2573baa2defa1128069cb59f203e3ab67c92af77b42df8a0e3a2f7c6ab", None),
        "voice_styles/F4.json": ("c2fa764c1225a76dfc3e2c73e8aa4f70d9ee48793860eb34c295fff01c2e032b", None),
        "voice_styles/F5.json": ("45966e73316415626cf41a7d1c6f3b4c70dbc1ba2bee5c1978ef0ce33244fc8d", None),
        "voice_styles/M1.json": ("e35604687f5d23694b8e91593a93eec0e4eca6c0b02bb8ed69139ab2ea6b0a5b", None),
        "voice_styles/M2.json": ("b76cbf62bac707c710cf0ae5aba5e31eea1a6339a9734bfae33ab98499534a50", None),
        "voice_styles/M3.json": ("ea1ac35ccb91b0d7ecad533a2fbd0eec10c91513d8951e3b25fbba99954e159b", None),
        "voice_styles/M4.json": ("ca8eefad4fcd989c9379032ff3e50738adc547eeb5e221b82593a6d7b3bac303", None),
        "voice_styles/M5.json": ("dd22b92740314321f8ae11c5e87f8dd60d060f15dd3a632b5adf77f471f77af2", None),
    },
    "moss": {
        "MOSS-TTS-Nano-100M-ONNX/browser_poc_manifest.json": ("097d80e993dc29f0bae427590b4f77084a161cb578b50d82c29f455d5faa9eee", 503354),
        "MOSS-TTS-Nano-100M-ONNX/moss_tts_decode_step.onnx": ("698cbc2fc1c2feca16e5895614ed52bbb32ded10f236c076f477b2e69abf32d8", 291483),
        "MOSS-TTS-Nano-100M-ONNX/moss_tts_global_shared.data": ("bce8312c3df6a44545302cae229b61054fe0672e0b252ba59cba47adeed831dc", 440813568),
        "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_cached_step.onnx": ("aa9035fefc1c138a951a8bcfc0374fb03a25f1ece67f7f7f53bce349b84a1dd5", 53685),
        "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_decoder.onnx": ("51aa754301b38550a5f9adda0ad93bd3dc95819afb511e6dcabf4a90b345a454", 49231),
        "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_fixed_sampled_frame.onnx": ("40cdb00efc171c450cf91468e01429caa41b0252222cd308e978f58fe354afa8", 471262),
        "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_shared.data": ("bae7782032c0fb12490ab42afe009f87ae6c75a0f0596fc7b5c08e4d5ee93916", 229678080),
        "MOSS-TTS-Nano-100M-ONNX/moss_tts_prefill.onnx": ("d56126dcd0574c2f15d98fc6b35eda68d0386b5bd9c5e38e28548d6f2ea8f3db", 283305),
        "MOSS-TTS-Nano-100M-ONNX/tokenizer.model": ("c353ee1479b536bf414c1b247f5542b6607fb8ae91320e5af1781fee200fddff", 470897),
        "MOSS-TTS-Nano-100M-ONNX/tts_browser_onnx_meta.json": ("3edf25232dcd0af3d061c837e9a968a39e2f8592e06777d740503c4f2244f95c", 4487),
        "MOSS-Audio-Tokenizer-Nano-ONNX/codec_browser_onnx_meta.json": ("3e291c883bb7d11ff2fe8e964e3e495519760358859f35c951254c7741592731", 17036),
        "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_decode_full.onnx": ("0fbbafe3fd4afa2a019af5c5ced204af6e2d1db044fa40f021525d2aee95b4ac", 681902),
        "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_decode_shared.data": ("e69d52e0f4e84ca27850557ee54face46632d3a5a16c89bd246c7c408466dcad", 44198912),
        "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_decode_step.onnx": ("9527c86a29e1837edec1f74db57d5eeaadb3a715af3382703566460afed25855", 351400),
        "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_encode.data": ("aa751265b2bab2887eac224484546b194875aa7494b607115439b3dc6b228a2c", 44507136),
        "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_encode.onnx": ("eadea4a645abdcf98714c7aead122ee2ce7da6e080f9f80b977cd1ca8e19473a", 815775),
    },
    "magpie": {
        "magpie_tts_multilingual_357m.v2607.f16.gguf": ("30d27551fc4a050e8095139f0185796024493373e83d49443c8ddba33c514e68", None),
        "nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf": ("cc86d36d821a27cdc1d4ef600a3e2b0dabe76e88fcc2a8652d9543134c07ef2d", None),
    },
    "kitten": {
        "model.onnx": ("53b72529e05b3bd92c754185cada01b9414947a6795a24540d792dcf2b7ad92c", 3967605),
        "voices.npz": ("832e908c27bc7f8e63dbd96e2a9b15c8e45c7c67b9fe2aff27435887ea2e7c07", 2089950),
        "vocab.json": ("f96ba7baac25095152c28d9d23bca33685cd7411aad802f9fb1c9a3d2b06d046", 1313),
    },
}


def verify(root: Path, assets: dict) -> None:
    for name, (expected_digest, expected_size) in assets.items():
        path = root / name
        if not path.is_file() or path.resolve() != root / name:
            raise ValueError(f"Missing regular asset: {name}")
        if expected_size is not None and path.stat().st_size != expected_size:
            raise ValueError(f"Unexpected size: {name}")
        with path.open("rb") as source:
            digest = hashlib.file_digest(source, "sha256").hexdigest()
        if digest != expected_digest:
            raise ValueError(f"SHA-256 mismatch: {name}")


def export_kitten_voices(root: Path, destination: Path) -> None:
    import numpy as np

    # Native diagnostic artifact 16755054010 from run 49298033419.
    expected = {
        "elena": "cf8dd81492f8abee15d207743aaa23d2ee5d4c825ebeed03ac264bedf32fea95",
        "mateo": "fce203963fa919e87e22c390ce5832f9527fee1d9140c7b9464947b36e175780",
        "pablo": "4252607dda288d7ab8c23b5c072319a36bea43a264a2348dbb289cb969409dec",
        "sofia": "2af5752abe38204daf89718cfdc2de2c9a03a3e31511b79104e54f1b0be67ff4",
    }
    names = set(expected)
    if destination.exists():
        raise ValueError("Voice output directory already exists")
    with np.load(root / "voices.npz", allow_pickle=False) as archive:
        if len(archive.files) != len(names) or set(archive.files) != names:
            raise ValueError("Unexpected Kitten voice inventory")
        with tempfile.TemporaryDirectory(dir=destination.parent) as stage:
            staged = Path(stage) / "voices"
            staged.mkdir()
            for name in sorted(names):
                matrix = archive[name]
                if matrix.shape != (510, 256) or matrix.dtype != np.dtype("float32") or not np.isfinite(matrix).all():
                    raise ValueError(f"Invalid Kitten voice matrix: {name}")
                data = matrix.astype("<f4", copy=False).tobytes(order="C")
                digest = hashlib.sha256(data).hexdigest()
                if digest != expected[name]:
                    raise ValueError(f"Unexpected converted SHA-256: {name}")
                (staged / f"{name}.f32").write_bytes(data)
                print(f"{digest}  {name}.f32  {len(data)} bytes")
            staged.rename(destination)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("engine", choices=ASSETS)
    parser.add_argument("root", type=Path)
    parser.add_argument("--kitten-voices", type=Path, help="Export four verified raw voice matrices for native tests")
    args = parser.parse_args()
    if args.kitten_voices and args.engine != "kitten":
        parser.error("--kitten-voices requires the kitten engine")
    assets = ASSETS[args.engine]
    try:
        root = args.root.resolve(strict=True)
        verify(root, assets)
        if args.kitten_voices:
            export_kitten_voices(root, args.kitten_voices)
    except (OSError, ValueError, ImportError) as error:
        parser.exit(1, f"{error}\n")
    print(f"{args.engine}: {len(assets)} pinned diagnostic assets verified.")


if __name__ == "__main__":
    main()

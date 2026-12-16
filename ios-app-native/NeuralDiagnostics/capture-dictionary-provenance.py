#!/usr/bin/env python3
"""Collect bounded, immutable third-party provenance evidence; never authorize distribution."""
import hashlib
import json
import pathlib
import sys
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent
HF_REV = "61a0a4494a40e85adecebaa02b4aa6c70b5fef0d"
NEMO_REV = "a6ad2e07411695f6bf8fb17522b8cf55288c36cd"
CMU_REV = "74790861f652b15e4ac49015a90074ad62a27690"
MOSS_REV = "dc75ef90620157bc73cd2950614c79b4eba3ee01"
HF = f"https://huggingface.co/nvidia/magpie_tts_multilingual_357m/resolve/{HF_REV}/"
NEMO = f"https://raw.githubusercontent.com/NVIDIA-NeMo/Speech/{NEMO_REV}/"
CMU = f"https://raw.githubusercontent.com/cmusphinx/cmudict/{CMU_REV}/"
MOSS = f"https://raw.githubusercontent.com/OpenMOSS/MOSS-TTS-Nano/{MOSS_REV}/"
FILES = {
    "pt_br_prondict-v1.0.dict": ["pt_BR/pt_br_prondict-v1.0.dict"],
    "heteronyms-052722": ["heteronyms-052722"],
    "ipa_dict_nv23.05.txt": ["zh/24finals/ipa_dict_nv23.05.txt", "zh/36finals/ipa_dict_nv23.05.txt"],
    "es_ES_nv230301.dict": ["es_ES/es_ES_nv230301.dict"],
    "de_nv230119.heteronym": ["de/de_nv230119.heteronym"],
    "de_nv230119.dict": ["de/de_nv230119.dict"],
    "ipa_cmudict-0.7b_nv23.01.txt": ["ipa_cmudict-0.7b_nv26.07.txt"],
    "hindi_phoneme_merged_phoneme_dict.dict": ["hi_IN/hi_prondict-v0.3_nostress_fixed.dict"],
}
HF_NAMES = {
    "heteronyms-052722", "ipa_dict_nv23.05.txt", "es_ES_nv230301.dict",
    "de_nv230119.heteronym", "de_nv230119.dict", "ipa_cmudict-0.7b_nv23.01.txt",
}
LIMIT = 16 * 1024 * 1024

def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "TifloAcosta-provenance-audit/1"})
    with urllib.request.urlopen(request, timeout=30) as response:
        data = response.read(LIMIT + 1)
    if len(data) > LIMIT:
        raise ValueError("Bounded download exceeded")
    return data

def sha(data):
    return hashlib.sha256(data).hexdigest()

def compare(data, member):
    return len(data) == member["size"] and sha(data) == member["sha256"]

def main(out):
    out.mkdir(parents=True, exist_ok=False)
    members = json.loads((ROOT / "magpie-tokenizer-member-ranges.json").read_text())["members"]
    pinned = {m["name"].split("_", 1)[-1]: m for m in members}
    report = {"scope": "identity and document evidence only; no approval", "dictionary_comparisons": [], "documents": [], "errors": []}
    def capture(url, name=None):
        try:
            data = fetch(url)
        except Exception as exc:
            report["errors"].append({"url": url, "error": str(exc)})
            return None
        if name:
            (out / name).write_bytes(data)
            report["documents"].append({"name": name, "url": url, "size": len(data), "sha256": sha(data)})
        return data

    for name, candidates in FILES.items():
        member = pinned[name]
        urls = [NEMO + "scripts/tts_dataset_files/" + path for path in candidates]
        if name in HF_NAMES:
            urls.insert(0, HF + "tokenizer/" + name)
        for url in urls:
            data = capture(url)
            if data is not None:
                report["dictionary_comparisons"].append({
                    "name": name, "source": url, "size": len(data), "sha256": sha(data),
                    "archive_member_sha256": member["sha256"], "exact_match": compare(data, member),
                    "notice_header_only": [line[:512] for line in data[:4096].decode("utf-8", errors="replace").splitlines() if line.startswith(("#", ";"))][:20],
                })
    for name, url in {
        "nemo-source-license.txt": NEMO + "LICENSE",
        "cmudict-license.txt": CMU + "LICENSE",
        "cmudict-readme.txt": CMU + "README",
        "nvidia-tokenizer-release-model-card.md": HF + "README.md",
        "moss-source-license.txt": MOSS + "LICENSE",
        "moss-source-readme.md": MOSS + "README.md",
        "moss-runtime-preset-source.py": MOSS + "moss_tts_nano_runtime.py",
        "moss-defaults-source.py": MOSS + "moss_tts_nano/defaults.py",
    }.items():
        capture(url, name)
    # The publisher identifies the default reference audio, but neither a file
    # hash nor a repository license establishes the recorded speaker's consent.
    audio = capture(MOSS + "assets/audio/zh_1.wav")
    if audio is not None:
        report["moss_reference_identity"] = {"name": "Junhao / zh_1.wav", "sha256": sha(audio), "size": len(audio), "speaker_rights": "not established by this check"}
    report["unmatched_dictionary_names"] = sorted(set(FILES) - {row["name"] for row in report["dictionary_comparisons"] if row["exact_match"]})
    (out / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    for row in report["dictionary_comparisons"]:
        print(row["name"], "EXACT" if row["exact_match"] else "DIFFERENT", row["source"])
    print("Unmatched:", ", ".join(report["unmatched_dictionary_names"]) or "none")
    print("Retrieval errors:", len(report["errors"]))
    print("This result is not a license grant, signing approval or distribution authorization.")

if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: capture-dictionary-provenance.py OUTPUT_DIR")
    main(pathlib.Path(sys.argv[1]))

#!/usr/bin/env bash
# Build-time only, anonymous and pinned. No downloaded executable at app runtime.
set -euo pipefail
out="$1"
mkdir -p "$out/headers" "$out/notices"
out="$(cd "$out" && pwd)"
fetch() {
  local url="$1" file="$2" sha="$3" cap="$4"
  if [[ ! -f "$file" ]] || ! printf '%s  %s\n' "$sha" "$file" | sha256sum -c --status; then
    rm -f "$file.part"
    curl -fsSL --proto '=https' --proto-redir '=https' --max-time 240 --max-filesize "$cap" "$url" -o "$file.part"
    printf '%s  %s\n' "$sha" "$file.part" | sha256sum -c
    mv "$file.part" "$file"
  fi
}
fetch https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar "$out/sherpa.aar" 1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc 100000000
fetch https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.28.2/onnxruntime-android-1.28.2.zip "$out/ort.zip" 01518867f78241138b6aa25925802e843a4fa9085af8d303d49e35bbb52aff4d 300000000
python3 - "$out" <<'PY'
import pathlib,sys,zipfile,hashlib,urllib.request
root=pathlib.Path(sys.argv[1])
with zipfile.ZipFile(root/"ort.zip") as z:
    seen=set()
    for item in z.infolist():
        parts=pathlib.PurePosixPath(item.filename).parts
        if len(parts)<2 or parts[-2]!="headers" or not parts[-1].endswith(".h"):continue
        assert item.file_size<5000000 and parts[-1] not in seen
        (root/"headers"/parts[-1]).write_bytes(z.read(item));seen.add(parts[-1])
    assert "onnxruntime_c_api.h" in seen
# Verify source notices against Git blob IDs obtained from the exact tags.
entries=[
("sherpa-license.txt","https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v2.0.4/LICENSE","d645695673349e3947e8e5ae42332d0ac3164cd7"),
("onnxruntime-license.txt","https://raw.githubusercontent.com/microsoft/onnxruntime/v1.28.2/LICENSE","48bc6bb4996ac924359e8e28b9ae88970e5ed3fc"),
("onnxruntime-third-party-notices.txt","https://raw.githubusercontent.com/microsoft/onnxruntime/v1.28.2/ThirdPartyNotices.txt","fbd9f9a95f6013d8ecaef81e02b0033e5882a675")]
entries += [
("kaldi-native-fbank-license.txt","https://raw.githubusercontent.com/csukuangfj/kaldi-native-fbank/v1.23.3/LICENSE","d645695673349e3947e8e5ae42332d0ac3164cd7"),
("kaldi-native-io-license.txt","https://raw.githubusercontent.com/csukuangfj/kaldi_native_io/v1.23.2/LICENSE","ee06cfc772ef1c8ed22f28527fe4cee5aa06b246"),
("kissfft-copying-license.txt","https://raw.githubusercontent.com/mborgerding/kissfft/febd4caeed32e33ad8b2e0bb5ea77542c40f18ec/COPYING","6b4b622e7bd7053be8531deaf4242603bca4c85b"),
("kissfft-bsd-license.txt","https://raw.githubusercontent.com/mborgerding/kissfft/febd4caeed32e33ad8b2e0bb5ea77542c40f18ec/LICENSES/BSD-3-Clause","b8d56812171eb511e50d06698700f8e8b5fb6c41"),
("kissfft-unlicense-license.txt","https://raw.githubusercontent.com/mborgerding/kissfft/febd4caeed32e33ad8b2e0bb5ea77542c40f18ec/LICENSES/Unlicense","95e1b746154a72b872480fac2c0c0c3cec915189"),
("openfst-license.txt","https://raw.githubusercontent.com/csukuangfj/openfst/v1.8.5-2026-11-21/COPYING","d0d7ee0b8011b1a38155219ba1497e03238c5faa"),
("utf8proc-license.txt","https://raw.githubusercontent.com/JuliaStrings/utf8proc/v2.12.0/LICENSE.md","f18b1f3abdcb55e82ecdd84f476e7f366b00183b"),
("kaldifst-license.txt","https://raw.githubusercontent.com/k2-fsa/kaldifst/v1.9.2/LICENSE","ee06cfc772ef1c8ed22f28527fe4cee5aa06b246"),
("kaldi-decoder-license.txt","https://raw.githubusercontent.com/k2-fsa/kaldi-decoder/v0.6.5/LICENSE","d645695673349e3947e8e5ae42332d0ac3164cd7"),
("kaldi-hmm-gmm-license.txt","https://raw.githubusercontent.com/csukuangfj/kaldi-hmm-gmm/v1.4.0/LICENSE","ee06cfc772ef1c8ed22f28527fe4cee5aa06b246"),
("simple-sentencepiece-license.txt","https://raw.githubusercontent.com/pkufool/simple-sentencepiece/v0.7/LICENSE","261eeb9e9f8b2b4b0d119366dda99c6fd7d35c64"),
("hclust-cpp-license.txt","https://raw.githubusercontent.com/csukuangfj/hclust-cpp/2026-02-25/LICENSE","ab8b4db7d73569ad5dfaa282ca77541effebfb40")
]
for name,url,digest in entries:
    with urllib.request.urlopen(url,timeout=60) as r: data=r.read(1000001)
    assert len(data)<=1000000
    assert hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()==digest,name
    (root/"notices"/name).write_bytes(data)
# Original model and linguistic notices from pinned revisions.
hf=[
("kokoro-license.txt","csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/LICENSE",11358,"cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30"),
("kokoro-original-readme.txt","hexgrad/Kokoro-82M/resolve/f3ff3571791e39611d31c381e3a41a3af07b4987/README.md",6348,"91dcabced89db6f109b8786642f50402d3ee87450e8189589b6f85520e7f4d78"),
("kokoro-original-voices.txt","hexgrad/Kokoro-82M/resolve/f3ff3571791e39611d31c381e3a41a3af07b4987/VOICES.md",7625,"ec7e4941ad7e194af61e3455928528a9ff5360c7c505e412efab27d6a69ea106"),
("g2p-license.txt","northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/LICENSE",10636,"c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7"),
("g2p-notice.txt","northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/NOTICE",18739,"08223cff9d4e9f3ff798a34e4068df715d1ff834886f38cf5480b3b669a228cd"),
("g2p-licenses.txt","northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/LICENSES.md",18703,"29f09288751f1e3ace00eeca649a73fbfbe96b7911a8378c6904a5e9acc5aeca")]
for name,path,size,digest in hf:
    with urllib.request.urlopen("https://huggingface.co/"+path,timeout=60) as r: data=r.read(size+1)
    assert len(data)==size and hashlib.sha256(data).hexdigest()==digest,name
    (root/"notices"/name).write_bytes(data)
print("Pinned Android native candidate and 21 full notices prepared. No models or production approvals.")
PY

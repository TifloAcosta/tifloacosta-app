#!/usr/bin/env python3
"""Targeted evidence for remaining source questions; no model weights, synthesis or signing."""
import collections
import hashlib
import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent
NEMO = "https://raw.githubusercontent.com/NVIDIA-NeMo/Speech/a6ad2e07411695f6bf8fb17522b8cf55288c36cd/scripts/tts_dataset_files/"
MP = "https://dl.google.com/cpdc/20261202-152103/MediaPipeTasksCommon-1.3.0.xcframework.zip"
MP_SHA = "a60b7c89a32e8abfda9f0872dc9123c6f1553c9f2f428a7907783f046ffc563a"
def digest(data):
    return hashlib.sha256(data).hexdigest()

def download(url, limit, destination=None):
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent":"TifloAcosta-source-audit/1"}), timeout=80) as r:
        if not r.geturl().startswith("https://"):
            raise ValueError("Non-HTTPS redirect")
        if destination is None:
            data = r.read(limit+1)
            if not data or len(data)>limit:
                raise ValueError("Download bound")
            return data
        h=hashlib.sha256()
        size=0
        with destination.open("wb") as w:
            while chunk:=r.read(1024*1024):
                size+=len(chunk)
                if size>limit: raise ValueError("Download bound")
                h.update(chunk)
                w.write(chunk)
        return size,h.hexdigest()

def archive_member(work, info, pin):
    dest=work/"member"
    headers=work/"headers"
    start,end=pin["start"],pin["end"]
    count=end-start+1
    subprocess.run(["curl","--silent","--show-error","--fail","--location","--max-redirs","5",
                    "--proto","=https","--proto-redir","=https","--connect-timeout","20","--max-time","180",
                    "--max-filesize",str(count),"--header","Accept-Encoding: identity",
                    "--range",f"{start}-{end}","--dump-header",str(headers),"--output",str(dest),info["source"]],check=True)
    raw=headers.read_bytes().replace(b"\r\n",b"\n")
    final=[b for b in raw.split(b"\n\n") if b.startswith(b"HTTP/")][-1].decode("latin-1").splitlines()
    if not re.match(r"HTTP/\S+ 206(?: |$)",final[0]): raise ValueError("Expected HTTP 206")
    fields={}
    for line in final[1:]:
        key,value=line.split(":",1)
        key=key.lower()
        if key in fields and key in ("content-range","content-length","content-encoding"): raise ValueError("Duplicate header")
        fields[key]=value.strip()
    if fields.get("content-range")!=f"bytes {start}-{end}/{info['archiveBytes']}":raise ValueError("Wrong Content-Range")
    if fields.get("content-encoding","identity").lower()!="identity":raise ValueError("Compressed response")
    data=dest.read_bytes()
    if len(data)!=pin["size"] or digest(data)!=pin["sha256"]:raise ValueError("Wrong member")
    dest.unlink(); headers.unlink()
    return data

def lines(data):
    # Compare nonempty entries without changing Unicode spelling, punctuation or spacing within each row.
    return collections.Counter(s.strip() for s in data.decode("utf-8-sig").splitlines() if s.strip() and not s.lstrip().startswith(("#",";")))

def compare_hindi(work):
    info=json.loads((ROOT/"magpie-tokenizer-member-ranges.json").read_text())
    pin=next(x for x in info["members"] if x["name"].endswith("hindi_phoneme_merged_phoneme_dict.dict"))
    cmupin=next(x for x in info["members"] if x["name"].endswith("ipa_cmudict-0.7b_nv23.01.txt"))
    merged=archive_member(work,info,pin)
    hindi=download(NEMO+"hi_IN/hi_prondict-v0.3_nostress_fixed.dict",5*1024*1024)
    if hashlib.sha1(b"blob "+str(len(hindi)).encode()+b"\0"+hindi).hexdigest()!="c9f338cfc58fa954c26b424303d6fc5fd834c9e4":
        raise ValueError("Source Hindi Git blob mismatch")
    cmu=download(NEMO+"ipa_cmudict-0.7b_nv26.07.txt",4*1024*1024)
    if len(cmu)!=cmupin["size"] or digest(cmu)!=cmupin["sha256"]:raise ValueError("Source CMU mismatch")
    m,h,c=map(lines,(merged,hindi,cmu))
    union=h|c
    return {"merged_rows":sum(m.values()),"distinct_merged_rows":len(m),"distinct_hindi_rows":len(h),
            "distinct_cmu_rows":len(c),"merged_rows_in_hindi_or_cmu":len(set(m)&set(union)),
            "distinct_merged_rows_not_in_sources":len(set(m)-set(union)),
            "distinct_source_rows_not_in_merged":len(set(union)-set(m)),
            "same_distinct_rows_as_union":set(m)==set(union),"same_row_multiset_as_sum":m==h+c,
            "merged_sha256":digest(merged),"source_hindi_sha256":digest(hindi),"source_cmu_sha256":digest(cmu),
            "scope":"Entry correspondence only; no dictionary contents or claims of third-party authorization."}

def check_moss():
    model=json.loads((ROOT/"moss-pins.json").read_text())["files"]
    pin=next(x for x in model if x["name"]=="browser_poc_manifest.json")
    data=download(f"https://huggingface.co/{pin['repo']}/resolve/{pin['revision']}/{pin['name']}",1024*1024)
    if len(data)!=pin["bytes"] or digest(data)!=pin["sha256"]:raise ValueError("Manifest pin mismatch")
    j=json.loads(data)
    voices=j["builtin_voices"]
    junhao=[v for v in voices if v.get("voice")=="Junhao"]
    if len(junhao)!=1:raise ValueError("Unexpected preset")
    codes=junhao[0]["prompt_audio_codes"]
    assert codes and all(isinstance(row,list) and len(row)==16 and all(type(i) is int for i in row) for row in codes)
    bridge=(ROOT/"MossIOS/MossIOSBridge.mm").read_text()
    assert 'isEqualToString:@"Junhao"' in bridge and 'v[@"prompt_audio_codes"]' in bridge
    return {"exact_model_manifest_sha256":digest(data),"original_preset_count":len(voices),"app_fixed_preset":"Junhao",
            "encoded_prompt_rows":len(codes),"raw_audio_files_in_pinned_install":[x["name"] for x in model if x["name"].lower().endswith((".wav",".mp3",".flac",".ogg",".m4a"))],
            "scope":"Only the fixed publisher preset is selected by the native bridge. Original model manifest has other presets. No reference audio is fetched; individual speaker rights are not established by this check."}

def check_mediapipe(work):
    zpath=work/"common.zip"
    size,sha=download(MP,1024*1024*1024,zpath)
    if sha!=MP_SHA:raise ValueError("MediaPipe SDK checksum mismatch")
    with zipfile.ZipFile(zpath) as z:
        matches=[i for i in z.infolist() if "/ios-arm64/" in i.filename and i.filename.endswith("/MediaPipeTasksCommon.framework/MediaPipeTasksCommon")]
        if len(matches)!=1:raise ValueError("Unexpected device framework entries: "+str(len(matches)))
        i=matches[0]
        if i.file_size>512*1024*1024:raise ValueError("Binary size bound")
        data=z.read(i)
        path=work/"device.bin"
        path.write_bytes(data)
        markers={"OpenCV":[b"OpenCV",b"opencv",b"cv::"],"LiteRT":[b"LiteRt",b"litert",b"TfLite"],"LiteRT-LM":[b"litert_lm",b"LiteRT-LM"],"XNNPACK":[b"XNNPACK",b"xnnpack",b"xnn_create"],"Abseil":[b"absl::",b"absl/"],"protobuf":[b"protobuf"],"Eigen":[b"Eigen",b"eigen"],"SentencePiece":[b"sentencepiece"],"FFmpeg":[b"FFmpeg",b"libavcodec"],"KenLM":[b"kenlm",b"KenLM"],"GPL":[b"GNU General Public License",b"LGPL",b"GPLv3"],"KleidiAI":[b"kleidiai",b"KleidiAI"],"Flatbuffers":[b"flatbuffers"],"miniaudio":[b"miniaudio"],"PFFFT":[b"pffft"],"KissFFT":[b"kissfft",b"kiss_fft"]}
        observations={name:[s.decode("ascii") for s in values if s in data] for name,values in markers.items()}
        versions=sorted(set(x.decode("ascii") for x in re.findall(rb"OpenCV[ /-]{1,3}[0-9]+\.[0-9]+\.[0-9]+",data)))[:20]
        objdump=next((x for x in [shutil.which("llvm-objdump"),*(shutil.which(f"llvm-objdump-{v}") for v in range(20,13,-1))] if x),None)
        used=[]
        if objdump:
            result=subprocess.run([objdump,"--macho","--dylibs-used",str(path)],capture_output=True,text=True,timeout=60)
            if result.returncode==0:used=result.stdout.splitlines()[1:100]
        path.unlink()
    zpath.unlink()
    return {"archive_bytes":size,"archive_sha256":sha,"device_binary_sha256":digest(data),"device_binary_bytes":len(data),
            "positive_string_markers":observations,"opencv_version_markers":versions,"dynamic_dependencies":used,
            "scope":"Positive strings are clues, not a complete link map. Locals are stripped per upstream iOS BUILD. Missing markers do not exclude components."}

def main(out):
    out.mkdir(exist_ok=False)
    report={}
    with tempfile.TemporaryDirectory() as tmp:
        work=pathlib.Path(tmp)
        for key,fn in [("magpie_hindi",lambda:compare_hindi(work)),("moss_preset",check_moss),("mediapipe_common",lambda:check_mediapipe(work))]:
            try:
                report[key]=fn()
                print(key,json.dumps(report[key],ensure_ascii=False),flush=True)
            except Exception as exc:
                report[key]={"error":str(exc)}
                print(key,"ERROR",str(exc),flush=True)
    (out/"report.json").write_text(json.dumps(report,indent=2,ensure_ascii=False)+"\n")
    if any("error" in v for v in report.values()):raise SystemExit("One or more targeted evidence checks failed")
    print("All evidence collection succeeded; no distribution or signing authorization implied.")
if __name__=="__main__":
    if len(sys.argv)!=2:raise SystemExit("usage: verify-remaining-neural-provenance.py OUTPUT_DIR")
    main(pathlib.Path(sys.argv[1]))

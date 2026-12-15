#!/usr/bin/env python3
"""Collect immutable upstream model cards and candidate license files, not approval."""
import hashlib,json,pathlib,sys,urllib.request,urllib.error
out=pathlib.Path(sys.argv[1])
out.mkdir(exist_ok=False)
repos=[
("moss-tts","OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX","1a901c370ea95b087bb36ed0b6e227c51c9801ef"),
("moss-codec","OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX","ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae"),
("magpie-tts","nvidia/magpie_tts_multilingual_357m","19806879b16d3f2ccf28fb112b1bcd16a3c7923e"),
("magpie-codec","nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps","fc00890b604aa2de298d2641ffc6c5f6caf8c4d7"),
("phonon","litert-community/phonon-31m-en","e01ceb6d4b3ddbf46f4853a1d8795b02a2d3b550"),
("phonon-original","gradium/phonon-31m-en","52433c46975bfa13144c56204c9f4ee1c5b148aa")]
def read(url,maxbytes=1000000):
    with urllib.request.urlopen(url,timeout=45) as r:
        if not r.geturl().startswith("https://"): raise ValueError("Non HTTPS")
        data=r.read(maxbytes+1)
        if not data or len(data)>maxbytes: raise ValueError("Unexpected document length")
        return data
evidence=[]
for key,repo,rev in repos:
    meta=json.loads(read(f"https://huggingface.co/api/models/{repo}/revision/{rev}"))
    full=meta["sha"]
    if not full.startswith(rev) or len(full)!=40: raise ValueError("Revision mismatch")
    files=[f["rfilename"] for f in meta.get("siblings",[])]
    print(key,"revision",full,"declared license",meta.get("cardData",{}).get("license"),"license candidates",[f for f in files if "license" in f.lower() or "notice" in f.lower()])
    candidates=[f for f in files if "/" not in f and (f.lower()=="readme.md" or f.lower().startswith(("license","notice","copying","attribution")))]
    if not any(f.lower()=="readme.md" for f in candidates):
        if key!="phonon": raise ValueError("Missing card: "+key)
        # Exact tested binary revision predates its card. Preserve metadata
        # and verify the current documented conversion refers to identical bytes.
        (out/"phonon-tested-revision.json").write_text(json.dumps(meta,indent=2)+"\n")
        current=json.loads(read(f"https://huggingface.co/api/models/{repo}?blobs=true"))
        tested=json.loads(read(f"https://huggingface.co/api/models/{repo}/revision/{full}?blobs=true"))
        def binary(m):
            entry=next(f for f in m["siblings"] if f["rfilename"]=="phonon_int8.litertlm")
            return entry.get("lfs",{}).get("sha256"),entry.get("size")
        pin=("b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe",87205888)
        if binary(tested)!=pin or binary(current)!=pin:
            raise ValueError("Documented and tested Phonon binaries must have identical immutable content")
        documented=current["sha"]
        if len(documented)!=40: raise ValueError("Missing documented revision")
        card_url=f"https://huggingface.co/{repo}/resolve/{documented}/README.md"
        data=read(card_url)
        if b"Apache-2.0" not in data or b"Gradium" not in data: raise ValueError("Missing conversion attribution")
        (out/"phonon-conversion-README.md").write_bytes(data)
        evidence.append(dict(repo=repo,revision=documented,name="phonon-conversion-README.md",url=card_url,bytes=len(data),sha256=hashlib.sha256(data).hexdigest(),testedBinaryRevision=full,testedBinarySHA256=pin[0]))
        print("PHONON_DOCUMENTED_IDENTICAL_BINARY",documented)
    for name in candidates:
        if not all(c.isascii() and (c.isalnum() or c in "._-") for c in name): raise ValueError("Unsafe name")
        url=f"https://huggingface.co/{repo}/resolve/{full}/{name}"
        data=read(url)
        filename=key+"-"+name
        (out/filename).write_bytes(data)
        evidence.append(dict(repo=repo,revision=full,name=filename,url=url,bytes=len(data),sha256=hashlib.sha256(data).hexdigest()))
    if key=="phonon":
        print("PHONON_FULL_REVISION",full)
(out/"evidence.json").write_text(json.dumps(evidence,indent=2)+"\n")
print("Collected",len(evidence),"immutable documents for manual review; no distribution approval.")

#!/usr/bin/env python3
"""Identify individually downloadable exact members; never extract or redistribute.
Run on the already-pinned upstream ranges, with bounded anonymous HTTPS.
"""
import hashlib, io, json, pathlib, re, subprocess, sys, tarfile
root=pathlib.Path(__file__).resolve().parent
out=pathlib.Path(sys.argv[1])
out.mkdir(exist_ok=False)
model=next(m for m in json.loads((root/"magpie-model-pins.json").read_text())["models"] if m["repo"]=="nvidia/magpie_tts_multilingual_357m")
artifact=next(a for a in model["artifacts"] if a["role"]=="tokenizer")
url="https://huggingface.co/"+model["repo"]+"/resolve/"+model["revision"]+"/"+artifact["filename"]
def digest(data): return hashlib.sha256(data).hexdigest()
segments=[]
totals=set()
for i,r in enumerate(artifact["ranges"]):
    begin,end=r["start"],r["end"]
    count=end-begin+1
    dest=out/("segment-"+str(i)+".tmp")
    headers=out/("headers-"+str(i)+".tmp")
    subprocess.run(["curl","--silent","--show-error","--fail","--location","--max-redirs","5",
                    "--proto","=https","--proto-redir","=https","--connect-timeout","20","--max-time","180",
                    "--max-filesize",str(count),"--header","Accept-Encoding: identity",
                    "--range",f"{begin}-{end}","--dump-header",str(headers),"--output",str(dest),url],check=True)
    # Inspect the final response, not the intermediary signed redirect.
    raw=headers.read_bytes().replace(b"\r\n",b"\n")
    blocks=[b for b in raw.split(b"\n\n") if b.startswith(b"HTTP/")]
    final=blocks[-1].decode("latin-1").splitlines()
    if not re.match(r"HTTP/\S+ 206(?: |$)",final[0]): raise ValueError("Expected HTTP 206")
    h={}
    for line in final[1:]:
        key,value=line.split(":",1)
        key=key.lower()
        if key in h and key in ("content-range","content-length","content-encoding"): raise ValueError("Duplicate response header")
        h[key]=value.strip()
    match=re.fullmatch(r"bytes (\d+)-(\d+)/(\d+)",h.get("content-range",""))
    if not match or tuple(map(int,match.groups()[:2]))!=(begin,end): raise ValueError("Incorrect Content-Range")
    total=int(match.group(3))
    if total<=end or h.get("content-encoding","identity").lower()!="identity": raise ValueError("Invalid archive size/encoding")
    if "content-length" in h and int(h["content-length"])!=count: raise ValueError("Wrong length")
    data=dest.read_bytes()
    if len(data)!=count: raise ValueError("Wrong segment size")
    segments.append(data)
    totals.add(total)
    # No signed redirect headers or model data in artifacts.
    dest.unlink(); headers.unlink()
if len(totals)!=1 or sum(map(len,segments))!=artifact["size"] or digest(b"".join(segments))!=artifact["sha256"]:
    raise ValueError("Exact original ranged archive hash mismatch")
expected={m["name"]:m for m in artifact["members"]}
seen={}
for r,data in zip(artifact["ranges"],segments):
    stopped=False
    with tarfile.open(fileobj=io.BytesIO(data),mode="r:") as archive:
        for member in archive:
            if member.name.rsplit("/",1)[-1]==r.get("stop_before"):
                stopped=True
                break
            # The upstream extractor accepts relative "./" prefixes.
            # Normalize only that harmless prefix, never arbitrary subdirectories.
            name=member.name
            while name.startswith("./"): name=name[2:]
            if name not in expected:
                print("Skipping non-package TAR entry:",repr(member.name),"size",member.size)
                continue
            if "/" in name or "\\" in name or name in (".",".."):
                raise ValueError("Unsafe member path")
            pin=expected[name]
            offset=member.offset_data
            print("MEMBER_METADATA",repr(name),"type",repr(member.type),"size",member.size,
                  "expected",pin["size"],"offset",offset,"duplicate",name in seen)
            # Original NVIDIA extraction uses the final occurrence of a member.
            # Record the final regular-file occurrence, but do not accept it
            # unless every exact pin and range check passes below.
            if not member.isfile() or offset<512 or offset+member.size>len(data):
                raise ValueError("Invalid archive member: "+name)
            if set(member.pax_headers)-{"mtime","atime","ctime"}:
                raise ValueError("Unexpected PAX data")
            actual=digest(data[offset:offset+member.size])
            print("MEMBER_DIGEST",name,actual,"matches",actual==pin["sha256"])
            if member.size!=pin["size"] or actual!=pin["sha256"]:
                seen.pop(name,None)
                print("Member does not match the final pinned bytes:",name)
                continue
            seen[name]={**pin,"start":r["start"]+offset,"end":r["start"]+offset+member.size-1}
    if r.get("stop_before") and not stopped: raise ValueError("Missing expected stop marker")
if set(seen)!=set(expected): raise ValueError("Missing pinned tokenizer members: "+repr(sorted(set(expected)-set(seen))))
rows=sorted(seen.values(),key=lambda m:m["start"])
for a,b in zip(rows,rows[1:]):
    if a["end"]>=b["start"]: raise ValueError("Overlapping exact ranges")
result={"source":url,"archiveBytes":totals.pop(),"evidence":"Exact original two-range SHA256 and all ten member digests verified; not distribution approval","archiveRangeSHA256":artifact["sha256"],"members":rows}
(out/"magpie-tokenizer-member-ranges.json").write_text(json.dumps(result,indent=2)+"\n")
print("MAGPIE_TOKENIZER_RANGE_MAP",json.dumps(result,separators=(",",":")))
print("Verified exact 10 members; no redistribution or full model download.")

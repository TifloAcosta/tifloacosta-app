#!/usr/bin/env python3
"""Compare the license headers in both exact PFFFT source files, without compilation."""
import base64, hashlib, io, json, pathlib, re, sys, urllib.request, zipfile
rev="7c3b5a7dc510a0f513b9c5b6dc5b56f7aeeda422"
base="https://bitbucket.org/jpommier/pffft/"
api="https://api.bitbucket.org/2.0/repositories/jpommier/pffft/"
out=pathlib.Path(sys.argv[1])
out.mkdir(exist_ok=False)
def fetch(url,limit):
    with urllib.request.urlopen(url,timeout=30) as r:
        if not r.geturl().startswith("https://"):raise ValueError("Non HTTPS")
        data=r.read(limit+1)
    if not data or len(data)>limit:raise ValueError("Invalid size")
    return data
def sha(data):return hashlib.sha256(data).hexdigest()
data=fetch(base+"get/"+rev+".zip",8*1024*1024)
commit=json.loads(fetch(api+"commit/"+rev,512*1024))
if commit["hash"]!=rev:raise ValueError("Wrong immutable publisher revision")
report={"revision":rev,"current_archive_sha256":sha(data),"historical_archive_sha256":"20f48fbbd5737d9a7db419f216c8d01ec8fdead48442c04774425a4c6b8b3949","files":[]}
notices=[]
with zipfile.ZipFile(io.BytesIO(data)) as z:
    roots={n.split("/")[0] for n in z.namelist() if n}
    if roots!={"jpommier-pffft-"+rev[:12]}:raise ValueError("Wrong source archive root")
    for name in ("pffft.h","pffft.c"):
        member=z.getinfo(next(iter(roots))+"/"+name)
        if member.file_size>2*1024*1024:raise ValueError("Source bound")
        original=z.read(member)
        matches=[]
        for url in (base+"raw/"+rev+"/"+name,api+"src/"+rev+"/"+name):
            try:
                raw=fetch(url,2*1024*1024)
                matches.append({"url":url,"sha256":sha(raw),"match":raw==original})
            except Exception as exc:
                matches.append({"url":url,"error":str(exc)})
        if not any(x.get("match") for x in matches):raise ValueError("No matching exact raw file "+name)
        # The older revision embeds the FFTPACK notice in source, not a root LICENSE.
        headers=re.findall(rb"/\*.*?\*/",original[:16384],re.DOTALL)
        licenses=[h.strip() for h in headers if b"Redistribution" in h and b"UCAR" in h and b"Copyright" in h]
        if not licenses:raise ValueError("No complete copyright/license header "+name)
        for notice in licenses:
            if notice not in notices:notices.append(notice)
        report["files"].append({"name":name,"archive_sha256":sha(original),"raw":matches,"license_header_sha256":[sha(h) for h in licenses]})
result=b"\n\n".join(notices)+b"\n"
(out/"mediapipe-pffft-license.txt").write_bytes(result)
report["license_sha256"]=sha(result)
(out/"report.json").write_text(json.dumps(report,indent=2)+"\n")
print("PFFFT_SOURCE_HEADER_REPORT",json.dumps(report))
print("PFFFT_LICENSE_BASE64",base64.b64encode(result).decode())

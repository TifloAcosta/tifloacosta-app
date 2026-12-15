#!/usr/bin/env python3
"""Inventory exactly the two Google SDK archives actually linked by the app.
Do not export SDK binaries or imply license clearance if notices are absent."""
import hashlib,json,pathlib,re,sys,tempfile,urllib.request,zipfile
out=pathlib.Path(sys.argv[1])
out.mkdir(exist_ok=False)
pins=[
("Audio","cd80ed33773236eb3ff54a26bb50d9342ce7a020971034a4a21cc6f43a9ff282"),
("Common","a60b7c89a32e8abfda9f0872dc9123c6f1553c9f2f428a7907783f046ffc563a")
]
inventory=[]
for label,expected in pins:
    url=f"https://dl.google.com/cpdc/20261202-152103/MediaPipeTasks{label}-1.3.0.xcframework.zip"
    with tempfile.TemporaryDirectory() as work:
        path=pathlib.Path(work)/"sdk.zip"
        digest=hashlib.sha256()
        total=0
        with urllib.request.urlopen(url,timeout=90) as r,path.open("wb") as w:
            if not r.geturl().startswith("https://"): raise ValueError("Non HTTPS")
            while chunk:=r.read(1024*1024):
                total+=len(chunk)
                if total>1024*1024*1024: raise ValueError("SDK size limit")
                digest.update(chunk)
                w.write(chunk)
        if digest.hexdigest()!=expected: raise ValueError("SDK checksum mismatch "+label)
        print("Verified",label,total,expected)
        with zipfile.ZipFile(path) as z:
            seen=set()
            docs=[]
            entries=[]
            for info in z.infolist():
                name=info.filename
                p=pathlib.PurePosixPath(name)
                if p.is_absolute() or ".." in p.parts or name in seen:
                    raise ValueError("Unsafe or duplicate archive entry")
                seen.add(name)
                if info.is_dir(): continue
                entries.append(dict(path=name,bytes=info.file_size))
                leaf=p.name.lower()
                if not re.search(r"licen[cs]e|notice|copyright|acknowledg|copying|third.party|\.xcprivacy$",leaf): continue
                if info.file_size>16*1024*1024: raise ValueError("Notice exceeds limit")
                data=z.read(info)
                filename=label+"-"+str(len(docs))+"-"+re.sub(r"[^a-zA-Z0-9._-]","_",p.name)
                (out/filename).write_bytes(data)
                docs.append(dict(path=name,saved=filename,bytes=len(data),sha256=hashlib.sha256(data).hexdigest()))
                print("NOTICE",label,name,len(data))
            inventory.append(dict(sdk=label,source=url,sha256=expected,bytes=total,entries=entries,notices=docs))
(out/"inventory.json").write_text(json.dumps({"scope":"Exact SDK inventory; review required even if no notices found","archives":inventory},indent=2)+"\n")
print("SDK evidence captured; missing notices are unresolved, not waived.")

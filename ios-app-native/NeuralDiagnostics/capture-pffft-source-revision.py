#!/usr/bin/env python3
"""Compare original PFFFT source-revision LICENSE via archive and direct publisher endpoints."""
import base64, hashlib, io, json, pathlib, sys, urllib.request, zipfile
expected="20f48fbbd5737d9a7db419f216c8d01ec8fdead48442c04774425a4c6b8b3949"
rev="7c3b5a7dc510"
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
report={"rev":rev,"historical_archive_sha256":expected,"errors":[]}
try:
    data=fetch(base+"get/"+rev+".zip",8*1024*1024)
    report["current_archive_sha256"]=sha(data)
    report["historical_archive_match"]=sha(data)==expected
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        names=z.namelist()
        roots={n.split("/")[0] for n in names if n}
        if len(roots)!=1 or not next(iter(roots)).endswith(rev):raise ValueError("Archive root does not match pinned revision")
        root=next(iter(roots))
        report["archive_root"]=root
        members=[n for n in names if n==root+"/LICENSE"]
        if len(members)!=1:raise ValueError("Expected one root LICENSE")
        i=z.getinfo(members[0])
        if i.file_size>64*1024:raise ValueError("License exceeds bound")
        notice=z.read(i)
        if b"Redistribution" not in notice or b"UCAR" not in notice:raise ValueError("Unexpected license text")
        report["archive_license_sha256"]=sha(notice)
        (out/"archive-license.txt").write_bytes(notice)
except Exception as exc:
    report["errors"].append({"stage":"archive","error":str(exc)})
    notice=None
try:
    commit=json.loads(fetch(api+"commit/"+rev,512*1024))
    full=commit["hash"]
    if not full.startswith(rev):raise ValueError("Revision mismatch")
    report["publisher_full_commit"]=full
except Exception as exc:
    report["errors"].append({"stage":"commit","error":str(exc)})
    full=rev
raws=[base+"raw/"+full+"/LICENSE",api+"src/"+full+"/LICENSE"]
matches=[]
for url in raws:
    try:
        raw=fetch(url,64*1024)
        if b"Redistribution" not in raw or b"UCAR" not in raw:raise ValueError("Unexpected license text")
        match=notice is not None and raw==notice
        matches.append({"url":url,"sha256":sha(raw),"matches_archive_license":match})
        if match:
            (out/"mediapipe-pffft-license.txt").write_bytes(raw)
            print("PFFFT_LICENSE_SHA256",sha(raw))
            print("PFFFT_LICENSE_BASE64",base64.b64encode(raw).decode())
    except Exception as exc:
        report["errors"].append({"stage":url,"error":str(exc)})
report["raw_source_comparisons"]=matches
report["source_notice_verified"] = notice is not None and (report.get("historical_archive_match") or any(x["matches_archive_license"] for x in matches))
if report["source_notice_verified"] and notice is not None and not (out/"mediapipe-pffft-license.txt").is_file():
    (out/"mediapipe-pffft-license.txt").write_bytes(notice)
    print("PFFFT_LICENSE_SHA256",sha(notice))
    print("PFFFT_LICENSE_BASE64",base64.b64encode(notice).decode())
(out/"report.json").write_text(json.dumps(report,indent=2)+"\n")
print("PFFFT_SOURCE_REPORT",json.dumps(report))
if not report["source_notice_verified"]:raise SystemExit("No independently verified original notice; retained observations for review.")

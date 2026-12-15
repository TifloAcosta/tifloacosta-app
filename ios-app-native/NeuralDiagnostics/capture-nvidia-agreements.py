#!/usr/bin/env python3
"""Capture complete vendor agreements and accessible text for review.
No model download, signing, or distribution. Pin evidence after manual review.
"""
import hashlib,json,pathlib,subprocess,sys,urllib.request,re
out=pathlib.Path(sys.argv[1])
out.mkdir(exist_ok=False)
docs=[
("nvidia-open-model-license-2025","https://www.nvidia.com/content/dam/en-zz/Solutions/license-agreements/enterprise-software/nvidia-open-model-license-agreements-24-10-2025.pdf",["October 24, 2025","NVIDIA Open Model License","Redistribution"]),
("nvidia-open-model-license-2024","https://developer.download.nvidia.com/licenses/nvidia-open-model-license-agreement-june-2024.pdf",["NVIDIA Open Model License","Redistribution"]),
("nvidia-trustworthy-ai-terms","https://www.nvidia.com/content/dam/en-zz/Solutions/license-agreements/trustworthy-ai/Trustworthy%20AI%20terms%20published-2024-07-01.pdf",["Ethical Use","Prohibited Uses"])
]
def sha(data): return hashlib.sha256(data).hexdigest()
evidence=[]
for name,url,required in docs:
    with urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"TifloAcosta-license-evidence/1.0"}),timeout=45) as r:
        if not r.geturl().startswith("https://"): raise ValueError("Non HTTPS")
        pdf=r.read(8*1024*1024+1)
    if not pdf.startswith(b"%PDF-") or len(pdf)>8*1024*1024: raise ValueError("Invalid PDF "+name)
    pdfpath=out/(name+".pdf")
    txtpath=out/(name+".txt")
    pdfpath.write_bytes(pdf)
    subprocess.run(["pdftotext","-enc","UTF-8",str(pdfpath),str(txtpath)],check=True)
    data=txtpath.read_bytes()
    normalized=re.sub(r"\s+"," ",data.decode("utf-8")).casefold()
    if not all(re.sub(r"\s+"," ",s).casefold() in normalized for s in required):
        raise ValueError("Unexpected agreement content "+name)
    evidence.append(dict(name=name,url=url,pdfBytes=len(pdf),pdfSHA256=sha(pdf),textBytes=len(data),textSHA256=sha(data)))
    print("CAPTURED",name,len(pdf),sha(pdf),len(data),sha(data))
notice=b"Licensed by NVIDIA Corporation under the NVIDIA Open Model License\n"
(out/"nvidia-model-notice.txt").write_bytes(notice)
(out/"evidence.json").write_text(json.dumps({"scope":"Official agreement evidence; manual review pending","documents":evidence,"noticeSHA256":sha(notice)},indent=2)+"\n")
print("Three full agreements and attribution captured; no distribution authorization.")

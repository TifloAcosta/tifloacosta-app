#!/usr/bin/env python3
"""Verify the exact agreement originals and accessible texts before staging.
Fail closed if source or extraction changes. No distribution authorization."""
import hashlib,json,pathlib,subprocess,sys
here=pathlib.Path(__file__).resolve().parent
target=pathlib.Path(sys.argv[1])
if target.exists(): raise ValueError("Use new directory")
subprocess.run([sys.executable,str(here/"capture-nvidia-agreements.py"),str(target)],check=True)
pins=json.loads((here/"nvidia-agreement-pins.json").read_text())["documents"]
for p in pins:
    for ext,kind in [("pdf","pdf"),("txt","text")]:
        data=(target/(p["name"]+"."+ext)).read_bytes()
        if len(data)!=p[kind+"Bytes"] or hashlib.sha256(data).hexdigest()!=p[kind+"SHA256"]:
            raise ValueError("Original agreement or extraction changed: "+p["name"]+"."+ext)
assert (target/"nvidia-model-notice.txt").read_bytes()==b"Licensed by NVIDIA Corporation under the NVIDIA Open Model License\n"
print("All three original NVIDIA agreements and accessible texts match the captured evidence.")

#!/usr/bin/env python3
"""Retrieve exact publisher PFFFT archive and capture original LICENSE only."""
import base64, hashlib, io, pathlib, sys, urllib.request, zipfile
expected="20f48fbbd5737d9a7db419f216c8d01ec8fdead48442c04774425a4c6b8b3949"
suffix="bitbucket.org/jpommier/pffft/get/7c3b5a7dc510.zip"
urls=["https://"+suffix,
      "https://mirror.bazel.build/"+suffix,
      "https://storage.googleapis.com/mirror.tensorflow.org/"+suffix,
      "https://storage.googleapis.com/tensorstore-bazel-mirror/"+suffix]
out=pathlib.Path(sys.argv[1])
out.mkdir(exist_ok=False)
for url in urls:
    try:
        with urllib.request.urlopen(url,timeout=25) as r:
            if not r.geturl().startswith("https://"):raise ValueError("Non HTTPS")
            data=r.read(8*1024*1024+1)
        if len(data)>8*1024*1024 or hashlib.sha256(data).hexdigest()!=expected:raise ValueError("Archive digest mismatch")
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            p="jpommier-pffft-7c3b5a7dc510/LICENSE"
            i=z.getinfo(p)
            if i.file_size>64*1024:raise ValueError("License exceeds bound")
            license=z.read(i)
        if not license.strip():raise ValueError("Empty notice")
        (out/"mediapipe-pffft-license.txt").write_bytes(license)
        print("PFFFT_LICENSE_SHA256",hashlib.sha256(license).hexdigest())
        print("PFFFT_LICENSE_BASE64",base64.b64encode(license).decode())
        print("PFFFT_ARCHIVE_SOURCE",url)
        break
    except Exception as exc:
        print("PFFFT source unavailable",url,str(exc))
else:
    raise SystemExit("Exact archive could not be verified; do not infer exact notice identity.")

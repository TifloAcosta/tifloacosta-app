import hashlib,json,pathlib
root=pathlib.Path(__file__).resolve().parent
pins=json.loads((root/"KOKORO_FRONTEND_PINS.json").read_text())
for item in pins["files"]:
    data=(root/"KokoroPinnedFrontend"/item["name"]).read_bytes()
    blob=hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()
    if blob!=item["blob"]:
        raise ValueError("Pinned source mismatch: "+item["name"])
print("All three tested frontend source blobs match exactly.")

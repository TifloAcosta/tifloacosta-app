#!/usr/bin/env python3
"""Stage exact upstream model cards for accessible offline notice review.
Does not authorize distribution, replace licenses, or download weights."""
import hashlib,json,pathlib,sys,urllib.request
here=pathlib.Path(__file__).resolve().parent
target=pathlib.Path(sys.argv[1])
target.mkdir(exist_ok=False)
pins=json.loads((here/"model-license-card-pins.json").read_text())
assert len(pins["cards"])==6
for card in pins["cards"]:
    name=card["name"].replace("-README.md","-model-card.txt")
    if pathlib.Path(name).name!=name or not name.endswith("-model-card.txt"):
        raise ValueError("Unsafe notice name")
    with urllib.request.urlopen(card["source"],timeout=45) as response:
        if not response.geturl().startswith("https://"): raise ValueError("Non HTTPS")
        data=response.read(card["bytes"]+1)
    if len(data)!=card["bytes"] or hashlib.sha256(data).hexdigest()!=card["sha256"]:
        raise ValueError("Immutable card mismatch: "+name)
    data.decode("utf-8")
    (target/name).write_bytes(data)
    print("Verified",name,card["bytes"],card["sha256"])
# Model-card evidence is not a substitute for complete governing agreements.
print("Six exact model cards ready for offline notice review; no distribution authorization.")

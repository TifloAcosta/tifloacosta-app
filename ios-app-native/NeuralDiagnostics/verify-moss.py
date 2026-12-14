"""Load verified MOSS ONNX graphs and record tensor contracts, not synthesis."""
import hashlib
import json
import pathlib
import sys
import urllib.request
import onnxruntime as ort

root = pathlib.Path(sys.argv[1])
root.mkdir()
pins = json.loads(pathlib.Path(__file__).with_name("moss-pins.json").read_text())
for item in pins["files"]:
    directory = root / item["repo"].split("/")[-1]
    directory.mkdir(exist_ok=True)
    file = directory / item["name"]
    url = "https://huggingface.co/" + item["repo"] + "/resolve/" + item["revision"] + "/" + item["name"]
    digest = hashlib.sha256()
    size = 0
    with urllib.request.urlopen(url, timeout=120) as response, file.open("xb") as target:
        assert response.geturl().startswith("https://")
        while chunk := response.read(1024 * 1024):
            size += len(chunk)
            assert size <= item["bytes"]
            digest.update(chunk)
            target.write(chunk)
    assert size == item["bytes"] and digest.hexdigest() == item["sha256"], item["name"]
    print("Verified", item["name"], size, flush=True)
results = []
opts = ort.SessionOptions()
opts.intra_op_num_threads = 2
opts.inter_op_num_threads = 1
for path in sorted(root.glob("*/*.onnx")):
    session = ort.InferenceSession(str(path), sess_options=opts, providers=["CPUExecutionProvider"])
    entry = {"graph": path.name, "inputs": [{"name": t.name, "type": t.type, "shape": t.shape} for t in session.get_inputs()], "outputs": [{"name": t.name, "type": t.type, "shape": t.shape} for t in session.get_outputs()]}
    results.append(entry)
    print(json.dumps(entry), flush=True)
    del session
(root / "moss-contracts.json").write_text(json.dumps({"scope": "ONNX graph loading and tensor contracts, not synthesis or iOS certification", "graphs": results}, indent=2))
assert len(results) == 8

"""Evaluate the pinned Kokoro model with the native Swift frontend.
Do not silently remove unsupported phonemes or certify reading fidelity.
"""
import hashlib,json,pathlib,sys,urllib.request
import numpy as np
import onnxruntime as ort

root=pathlib.Path(sys.argv[1])
samples=json.loads((root/"phonemes.json").read_text())
base="https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/"
pins={"model.int8.onnx":(114202993,"75635ea3b85a32d00094dcdd61a258aba87c160f7c264c304a7b3ae9d734195e"),"voices.bin":(28200960,"1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29"),"tokens.txt":(687,"6ebb6bb288f20f3ae8d004d3c2ca27697da27c037d75e81a60e2a6a663f95425")}
for name,(expected,digest) in pins.items():
    size=0; h=hashlib.sha256()
    with urllib.request.urlopen(base+name,timeout=90) as r,(root/name).open("xb") as f:
        assert r.geturl().startswith("https://")
        while chunk:=r.read(1048576):
            size+=len(chunk); assert size<=expected
            h.update(chunk); f.write(chunk)
    assert size==expected and h.hexdigest()==digest,name
tokens={}
for line in (root/"tokens.txt").read_text().splitlines():
    token,idx=line.rsplit(" ",1)
    tokens[" " if token in ("","<space>") else token]=int(idx)
voices=np.fromfile(root/"voices.bin",dtype="<f4").reshape(54,510,256)
assert np.isfinite(voices).all()
opts=ort.SessionOptions();opts.intra_op_num_threads=2
session=ort.InferenceSession(str(root/"model.int8.onnx"),sess_options=opts,providers=["CPUExecutionProvider"])
names=[x.name for x in session.get_inputs()]
id_name=next(x for x in names if x in ("tokens","input_ids"))
style_name=next(x for x in names if x in ("style","ref_s"))
assert "speed" in names and len(names)==3
ranges={"hi":range(31,35),"it":range(35,37),"ja":range(37,42),"pt-BR":range(42,45),"zh-CN":range(45,53)}
report=[]
for sample in samples:
    locale=sample["locale"]; phonemes=sample["phonemes"]
    original=phonemes
    # Opt-in research experiment only. Preserve the original result by default.
    # U+0266 -> h is a candidate representation, not a pronunciation approval.
    # Never discard apostrophes or other unsupported symbols silently.
    if locale=="hi" and "--hindi-h-experiment" in sys.argv[2:]:
        phonemes=phonemes.replace("\u0266","h")
        assert len(phonemes)==len(original)
        if phonemes!=original:
            print("HINDI_EXPERIMENT",json.dumps({"text":sample["text"],"original":original,"candidate":phonemes},ensure_ascii=False),flush=True)
    unknown=sorted(set(phonemes)-set(tokens))
    if unknown:
        report.append({"locale":locale,"text":sample["text"],"originalPhonemes":original,"testedPhonemes":phonemes,"unsupported":unknown,"status":"blocked"});continue
    ids=[tokens[x] for x in phonemes]
    assert 0<len(ids)<510
    for sid in ranges[locale]:
        out=session.run(None,{id_name:np.array([[0]+ids+[0]],dtype=np.int64),style_name:voices[sid,len(ids)-1][None,:], "speed":np.array([1.0],dtype=np.float32)})[0]
        assert out.size>1000 and np.isfinite(out).all()
        peak=float(np.max(np.abs(out)))
        assert peak>0.0001
        report.append({"locale":locale,"sid":sid,"text":sample["text"],"originalPhonemes":original,"testedPhonemes":phonemes,"samples":int(out.size),"peak":peak,"status":"audio-generated"})
(root/"report.json").write_text(json.dumps(report,ensure_ascii=False,indent=2))
print(json.dumps(report,ensure_ascii=False))
passed={x["sid"] for x in report if x["status"]=="audio-generated"}
assert passed==set(range(31,53)), "Some candidate voices have no valid synthesis; inspect report"
assert all(x["status"]=="audio-generated" for x in report),"Some phrases contain unsupported phonemes"

#!/usr/bin/env python3
"""Block 3 diagnostic generation only. Requires previously provisioned local runtimes
and pinned assets. Never installs, downloads, uploads or approves audio. Run under
an isolated network namespace; use --self-test without any third-party packages.
"""
import argparse
import hashlib
import io
import json
import math
import os
from pathlib import Path
import re
import socket
import struct
import subprocess
import sys
import tempfile
import unicodedata
import wave

PINS = {
  "supertonic3": {
    "onnx/duration_predictor.onnx": "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db",
    "onnx/text_encoder.onnx": "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff",
    "onnx/vector_estimator.onnx": "883ac868ea0275ef0e991524dc64f16b3c0376efd7c320af6b53f5b780d7c61c",
    "onnx/vocoder.onnx": "085de76dd8e8d5836d6ca66826601f615939218f90e519f70ee8a36ed2a4c4ba",
    "LICENSE": "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f",
    "onnx/tts.json": "42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09",
    "onnx/unicode_indexer.json": "9bf7346e43883a81f8645c81224f786d43c5b57f3641f6e7671a7d6c493cb24f",
    "voice_styles/F1.json": "bbdec6ee00231c2c742ad05483df5334cab3b52fda3ba38e6a07059c4563dbc2",
    "voice_styles/F2.json": "7c722c6a72707b1a77f035d67f0d1351ba187738e06f7683e8c72b1df3477fc6",
    "voice_styles/F3.json": "12f6ef2573baa2defa1128069cb59f203e3ab67c92af77b42df8a0e3a2f7c6ab",
    "voice_styles/F4.json": "c2fa764c1225a76dfc3e2c73e8aa4f70d9ee48793860eb34c295fff01c2e032b",
    "voice_styles/F5.json": "45966e73316415626cf41a7d1c6f3b4c70dbc1ba2bee5c1978ef0ce33244fc8d",
    "voice_styles/M1.json": "e35604687f5d23694b8e91593a93eec0e4eca6c0b02bb8ed69139ab2ea6b0a5b",
    "voice_styles/M2.json": "b76cbf62bac707c710cf0ae5aba5e31eea1a6339a9734bfae33ab98499534a50",
    "voice_styles/M3.json": "ea1ac35ccb91b0d7ecad533a2fbd0eec10c91513d8951e3b25fbba99954e159b",
    "voice_styles/M4.json": "ca8eefad4fcd989c9379032ff3e50738adc547eeb5e221b82593a6d7b3bac303",
    "voice_styles/M5.json": "dd22b92740314321f8ae11c5e87f8dd60d060f15dd3a632b5adf77f471f77af2"
  },
  "kitten-pico-es": {
    "model.onnx": "53b72529e05b3bd92c754185cada01b9414947a6795a24540d792dcf2b7ad92c",
    "voices.npz": "832e908c27bc7f8e63dbd96e2a9b15c8e45c7c67b9fe2aff27435887ea2e7c07",
    "vocab.json": "f96ba7baac25095152c28d9d23bca33685cd7411aad802f9fb1c9a3d2b06d046"
  },
  "moss-nano": {
    "MOSS-TTS-Nano-100M-ONNX/browser_poc_manifest.json": "097d80e993dc29f0bae427590b4f77084a161cb578b50d82c29f455d5faa9eee",
    "MOSS-TTS-Nano-100M-ONNX/moss_tts_decode_step.onnx": "698cbc2fc1c2feca16e5895614ed52bbb32ded10f236c076f477b2e69abf32d8",
    "MOSS-TTS-Nano-100M-ONNX/moss_tts_global_shared.data": "bce8312c3df6a44545302cae229b61054fe0672e0b252ba59cba47adeed831dc",
    "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_cached_step.onnx": "aa9035fefc1c138a951a8bcfc0374fb03a25f1ece67f7f7f53bce349b84a1dd5",
    "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_decoder.onnx": "51aa754301b38550a5f9adda0ad93bd3dc95819afb511e6dcabf4a90b345a454",
    "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_fixed_sampled_frame.onnx": "40cdb00efc171c450cf91468e01429caa41b0252222cd308e978f58fe354afa8",
    "MOSS-TTS-Nano-100M-ONNX/moss_tts_local_shared.data": "bae7782032c0fb12490ab42afe009f87ae6c75a0f0596fc7b5c08e4d5ee93916",
    "MOSS-TTS-Nano-100M-ONNX/moss_tts_prefill.onnx": "d56126dcd0574c2f15d98fc6b35eda68d0386b5bd9c5e38e28548d6f2ea8f3db",
    "MOSS-TTS-Nano-100M-ONNX/tokenizer.model": "c353ee1479b536bf414c1b247f5542b6607fb8ae91320e5af1781fee200fddff",
    "MOSS-TTS-Nano-100M-ONNX/tts_browser_onnx_meta.json": "3edf25232dcd0af3d061c837e9a968a39e2f8592e06777d740503c4f2244f95c",
    "MOSS-Audio-Tokenizer-Nano-ONNX/codec_browser_onnx_meta.json": "3e291c883bb7d11ff2fe8e964e3e495519760358859f35c951254c7741592731",
    "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_decode_full.onnx": "0fbbafe3fd4afa2a019af5c5ced204af6e2d1db044fa40f021525d2aee95b4ac",
    "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_decode_shared.data": "e69d52e0f4e84ca27850557ee54face46632d3a5a16c89bd246c7c408466dcad",
    "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_decode_step.onnx": "9527c86a29e1837edec1f74db57d5eeaadb3a715af3382703566460afed25855",
    "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_encode.data": "aa751265b2bab2887eac224484546b194875aa7494b607115439b3dc6b228a2c",
    "MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_encode.onnx": "eadea4a645abdcf98714c7aead122ee2ce7da6e080f9f80b977cd1ca8e19473a"
  },
  "magpie": {
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/magpie_tts_multilingual_357m.v2607.f16.gguf": "30d27551fc4a050e8095139f0185796024493373e83d49443c8ddba33c514e68",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict": "6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict": "3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json": "36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722": "b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt": "252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict": "94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym": "771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict": "5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt": "7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa",
    "nvidia/magpie_tts_multilingual_357m/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/tokenizer/model_config.yaml": "9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4",
    "nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps/fc00890b604aa2de298d2641ffc6c5f6caf8c4d7/nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf": "cc86d36d821a27cdc1d4ef600a3e2b0dabe76e88fcc2a8652d9543134c07ef2d"
  }
}
CATALOG = Path(__file__).resolve().parents[1] / "shared/reader-neural-voice-catalog.json"
COUNTS = {"supertonic3":19, "kitten-pico-es":4, "moss-nano":7, "magpie":13}
TEXTS = {
    "es":"El niño guardó la llave azul. Después abrió la ventana. Finalmente cerró el libro.",
    "en":"The boy saved the blue key. Then he opened the window. Finally he closed the book.",
    "de":"Der Junge verwahrte den blauen Schlüssel. Dann öffnete er das Fenster. Schließlich schloss er das Buch.",
    "fr":"Le garçon a gardé la clé bleue. Puis il a ouvert la fenêtre. Enfin il a fermé le livre.",
    "it":"Il ragazzo ha conservato la chiave blu. Poi ha aperto la finestra. Infine ha chiuso il libro.",
    "pt":"O menino guardou a chave azul. Depois abriu a janela. Finalmente fechou o livro.",
    "ko":"소년은 파란 열쇠를 보관했다. 그다음 창문을 열었다. 마지막으로 책을 닫았다.",
    "ja":"少年は青い鍵をしまいました。それから窓を開けました。最後に本を閉じました。",
    "hi":"लड़के ने नीली चाबी रखी। फिर उसने खिड़की खोली। अंत में उसने किताब बंद की।",
    "ar":"احتفظ الصبي بالمفتاح الأزرق. ثم فتح النافذة. وأخيرا أغلق الكتاب.",
    "zh":"男孩收好了蓝色钥匙。然后他打开窗户。最后他合上了书。",
    "vi":"Cậu bé cất chiếc chìa khóa màu xanh. Sau đó cậu mở cửa sổ. Cuối cùng cậu đóng sách."
}
def require(ok, message):
    if not ok:
        raise ValueError(message)

def cases(engine):
    rows = [v for v in json.loads(CATALOG.read_text(encoding="utf-8"))["voices"] if v["engine"]==engine]
    require(len(rows)==COUNTS[engine] and len({v["id"] for v in rows})==len(rows),"catalog identities changed")
    return rows

def verify_files(root, pins):
    for name, expected in pins.items():
        path = root / name
        require(path.is_file() and path.resolve().is_relative_to(root.resolve()),"missing or unsafe asset: "+name)
        with path.open("rb") as f:
            require(hashlib.file_digest(f,"sha256").hexdigest()==expected,"asset hash mismatch: "+name)

def offline_guard():
    require(sys.platform.startswith("linux"),"Linux network isolation required")
    require(os.environ.get("HOST_NET_NS") and os.readlink("/proc/self/ns/net")!=os.environ["HOST_NET_NS"],"isolated network namespace required")
    require(all(name=="lo" for _,name in socket.if_nameindex()),"external network interface")
    require(not any(len(line.split())>1 and line.split()[1]=="00000000" for line in Path("/proc/net/route").read_text().splitlines()),"default route present")
    os.environ.update(HF_HUB_OFFLINE="1",HF_HUB_DISABLE_TELEMETRY="1",OMP_NUM_THREADS="2",OPENBLAS_NUM_THREADS="2")

def pcm_candidate(samples, rate, channels=1, source_pcm=False):
    # Preserve pre-gain peaks and near-full-scale counts, including stereo channels.
    require(isinstance(rate,int) and 8000<=rate<=48000 and channels in (1,2),"unexpected format")
    a=[float(x) for x in samples]
    require(0<len(a)<=rate*channels*30 and len(a)%channels==0,"invalid sample length")
    require(all(math.isfinite(x) for x in a),"non-finite sample")
    peak=max(abs(x) for x in a)
    near=sum(abs(x)>=.999 for x in a)/len(a)
    rms=math.sqrt(sum(x*x for x in a)/len(a))
    require(rms>1e-6 and peak>0,"silent source")
    mono=[sum(a[i:i+channels])/channels for i in range(0,len(a),channels)]
    mono_rms=math.sqrt(sum(x*x for x in mono)/len(mono))
    require(mono_rms>1e-6,"silent mono downmix")
    gain=min(10**(-23/20)/mono_rms,.95/max(abs(x) for x in mono),4.)
    raw=struct.pack("<"+"h"*len(mono),*(round(x*gain*32767) for x in mono))
    out=io.BytesIO()
    with wave.open(out,"wb") as w:
        w.setparams((1,2,rate,0,"NONE","not compressed"))
        w.writeframes(raw)
    blob=out.getvalue()
    require(44<len(blob)<=4*1024*1024,"preview too large")
    with wave.open(io.BytesIO(blob),"rb") as w:
        require(w.getparams()[:4]==(1,2,rate,len(mono)) and w.readframes(len(mono))==raw,"WAV roundtrip failed")
    return {"bytes":len(blob),"sha256":hashlib.sha256(blob).hexdigest(),
            "durationSeconds":len(mono)/rate,"mimeType":"audio/wav",
            "sourcePeak":peak,"sourceNearFullScaleRatio":near,"sourceRms":rms,
            "sourceAlreadyPCM":source_pcm,"amplitudeReview":peak>=.999,
            "gain":gain,"rightsApproved":False,"status":"diagnostic-only",
            "audioRetained":False,"fidelityApproved":False}

def read_pcm(path, expected_rate, expected_channels):
    require(path.is_file() and path.stat().st_size<=6*1024*1024,"invalid input WAV size")
    with wave.open(str(path),"rb") as w:
        rate,n=w.getframerate(),w.getnframes()
        require(rate==expected_rate and w.getnchannels()==expected_channels and w.getsampwidth()==2 and 0<n<=rate*30,"unexpected WAV")
        raw=w.readframes(n)
        require(len(raw)==2*n*expected_channels,"truncated source WAV")
    return [x/32768 for x in struct.unpack("<"+"h"*(n*expected_channels),raw)],rate

def supertonic(root, rows):
    import numpy as np
    from supertonic import TTS
    from importlib.metadata import version
    require(version("supertonic")=="1.3.1","runtime version mismatch")
    verify_files(root/"assets",PINS["supertonic3"])
    tts=TTS(model="supertonic-3",model_dir=root/"assets",auto_download=False)
    require(int(tts.sample_rate)==44100,"unexpected sample rate")
    for v in rows:
        a,_=tts.synthesize(TEXTS[v["locale"]],lang=v["providerLocale"],voice_style=tts.get_voice_style(voice_name=v["providerVoice"]))
        a=np.asarray(a)
        require(a.ndim==1 or (a.ndim==2 and a.shape[0]==1),"unexpected audio shape")
        yield v,pcm_candidate(a.reshape(-1),44100),{"modelRevision":"aafc6e32416a594460b32413efc49d7fe4ce6d46"}

def kitten(root, rows):
    import numpy as np
    import onnxruntime as ort
    import epitran
    from importlib.metadata import version
    require(version("epitran")=="1.26.0" and version("onnxruntime")=="1.21.0","runtime version mismatch")
    verify_files(root,PINS["kitten-pico-es"])
    ort.disable_telemetry_events()
    opts=ort.SessionOptions()
    opts.intra_op_num_threads=2
    opts.inter_op_num_threads=1
    opts.enable_mem_pattern=False
    opts.graph_optimization_level=ort.GraphOptimizationLevel.ORT_DISABLE_ALL
    session=ort.InferenceSession(str(root/"model.onnx"),sess_options=opts,providers=["CPUExecutionProvider"])
    vocab=json.loads((root/"vocab.json").read_text(encoding="utf-8"))
    # Reuse the prior experimental Iberian frontend, not a validated locale.
    frontend=epitran.Epitran("spa-Latn-eu")
    phrase="La lectora abrió el libro en la página guardada. Después continuó leyendo."
    ipa=""
    for word in re.findall(r"[^\W\d_]+|[^\w\s]|\s+",phrase.lower(),re.UNICODE):
        if word.isspace(): ipa+=" "
        elif word.isalpha(): ipa+=frontend.transliterate(word)
        elif word not in "¿¡": ipa+=word
    ipa=unicodedata.normalize("NFC",ipa).translate(str.maketrans({"á":"ˈa","é":"ˈe","í":"ˈi","ó":"ˈo","ú":"ˈu"}))
    for a,b in (("t͡ʃ","ʧ"),("tʃ","ʧ"),("d͡ʒ","ʤ"),("dʒ","ʤ")):
        if b in vocab: ipa=ipa.replace(a,b)
    require(not(set(ipa)-set(vocab)),"unmapped IPA")
    tokens=[vocab[ch] for ch in ipa]
    require(0<len(tokens)<=350,"invalid token count")
    ids=np.asarray([[0,*tokens,0]],dtype=np.int64)
    with np.load(root/"voices.npz",allow_pickle=False) as voices:
        require(set(voices.files)=={v["providerVoice"] for v in rows},"voice pack mismatch")
        for v in rows:
            pack=voices[v["providerVoice"]]
            require(pack.shape==(510,256) and pack.dtype==np.float32,"voice pack shape")
            a,durations=session.run(["waveform","durations"],{"input_ids":ids,"style":pack[len(tokens):len(tokens)+1],"speed":np.array([1.0],dtype=np.float32)})
            require(a.dtype==np.float32 and durations.dtype==np.int64 and durations.size==ids.size and (durations>=0).all(),"invalid model outputs")
            yield v,pcm_candidate(a.reshape(-1),24000),{"frontend":"spa-Latn-eu-experimental","pronunciationReview":True,"modelSha256":PINS["kitten-pico-es"]["model.onnx"]}

def cli_candidates(engine,root,rows):
    verify_files(root/"models",PINS[engine])
    if engine=="moss-nano":
        source=root/"source"
        require(subprocess.check_output(["git","-C",str(source),"rev-parse","HEAD"],text=True).strip()=="dc75ef90620157bc73cd2950614c79b4eba3ee01","source revision mismatch")
        require(not subprocess.check_output(["git","-C",str(source),"status","--porcelain"],text=True).strip(),"dirty source")
    else:
        # A previously provisioned local binary must be explicitly supplied.
        # Validate its original release archive and the binary extracted from it.
        import tarfile
        archive=root/"runtime.tar.gz"
        with archive.open("rb") as f:
            require(hashlib.file_digest(f,"sha256").hexdigest()=="3613e32436ed8a760b6faafdb70121c53fe2a39341df33182fd946685d712e68","runtime archive hash mismatch")
        binaries=[p for p in (root/"runtime").rglob("nemo-speech") if p.is_file()]
        require(len(binaries)==1,"missing or ambiguous local runtime")
        cli=binaries[0]
        with tarfile.open(archive,"r:gz") as t:
            members=[m for m in t.getmembers() if m.isfile() and Path(m.name).name=="nemo-speech"]
            require(len(members)==1,"unexpected archive members")
            with t.extractfile(members[0]) as f: expected=hashlib.file_digest(f,"sha256").hexdigest()
        with cli.open("rb") as f: require(hashlib.file_digest(f,"sha256").hexdigest()==expected,"runtime binary mismatch")
        os.environ["NEMO_SPEECH_MODEL_DIR"]=str(root/"models")
    with tempfile.TemporaryDirectory(prefix="reader-preview-") as tmp:
        target=Path(tmp)/"candidate.wav"
        for v in rows:
            lang=v["providerLocale"]
            text=TEXTS[v["locale"].split("-")[0]]
            if engine=="moss-nano":
                cmd=[sys.executable,str(source/"infer_onnx.py"),"--model-dir",str(root/"models"),"--text",text,"--voice",v["providerVoice"],"--execution-provider","cpu","--cpu-threads","2","--seed","42","--max-new-frames","900","--disable-wetext-processing","--output-audio-path",str(target)]
                rate,channels=48000,2
            else:
                cmd=[str(cli),"synthesize",text,"--device","cpu","--language",lang,"--speaker",v["providerVoice"],"--output",str(target)]
                rate,channels=22050,1
            try:
                subprocess.run(cmd,check=True,timeout=240,capture_output=True,cwd=root)
                a,rate=read_pcm(target,rate,channels)
                yield v,pcm_candidate(a,rate,channels,True),{"providerLocale":lang,"preQuantizationPeakUnknown":True,"pronunciationReview":True}
            finally:
                target.unlink(missing_ok=True)

def self_test():
    require(sum(len(cases(e)) for e in COUNTS)==43,"coverage")
    a=[.1*math.sin(i*.1) for i in range(8000)]
    result=pcm_candidate(a,8000)
    require(result["durationSeconds"]==1 and not result["amplitudeReview"] and not result["rightsApproved"],"normal sample")
    peak=pcm_candidate([x*15 for x in a],8000)
    require(peak["amplitudeReview"] and peak["sourcePeak"]>1,"original peaks retained")
    stereo=pcm_candidate([x for s in a for x in (s,s)],8000,2,True)
    require(stereo["sha256"]==result["sha256"] and stereo["sourceAlreadyPCM"],"stereo conversion")
    for bad,rate,channels in [([],8000,1),([0]*8000,8000,1),([float("nan")],8000,1),([.1]*240001,8000,1),([.1],8000,2),([.1,-.1]*8000,8000,2),([.1],100,1)]:
        try: pcm_candidate(bad,rate,channels)
        except ValueError: pass
        else: raise AssertionError("invalid input accepted")
    with tempfile.TemporaryDirectory() as d:
        root=Path(d)
        p=root/"fixture"
        p.write_bytes(b"fixture")
        verify_files(root,{"fixture":hashlib.sha256(b"fixture").hexdigest()})
        try: verify_files(root,{"fixture":"0"*64})
        except ValueError: pass
        else: raise AssertionError("wrong hash accepted")
    print("BLOCK3_PREVIEW_SELF_TEST_OK: 43 catalog identities; PCM, amplitude, stereo, bounds and hash controls")

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test",action="store_true")
    parser.add_argument("--engine",choices=COUNTS)
    parser.add_argument("--root",type=Path)
    args=parser.parse_args()
    if args.self_test:
        self_test()
        return
    require(args.engine and args.root and args.root.is_dir(),"preprovisioned runtime and asset directory required")
    offline_guard()
    rows=cases(args.engine)
    root=args.root.resolve()
    iterator=supertonic(root,rows) if args.engine=="supertonic3" else kitten(root,rows) if args.engine=="kitten-pico-es" else cli_candidates(args.engine,root,rows)
    seen=set()
    for v,meta,details in iterator:
        require(v["id"] not in seen,"duplicate candidate")
        seen.add(v["id"])
        print("PREVIEW_CANDIDATE",json.dumps({**meta,**details,"voiceId":v["id"],"locale":v["locale"],"providerLocale":v["providerLocale"]},ensure_ascii=True),flush=True)
    require(seen=={v["id"] for v in rows},"incomplete generation")
    print("PREVIEW_CANDIDATE_SUMMARY",json.dumps({"engine":args.engine,"count":len(seen),"approval":False}),flush=True)
if __name__=="__main__":
    main()

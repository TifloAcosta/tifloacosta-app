"""Generate exact Junhao token rows for original multilingual diagnostics."""
import json
import pathlib
import sys
import sentencepiece as spm

root=pathlib.Path(sys.argv[1])
tts=root/"MOSS-TTS-Nano-100M-ONNX"
manifest=json.loads((tts/"browser_poc_manifest.json").read_text())
cfg=manifest["tts_config"]
templates=manifest["prompt_templates"]
assert cfg["n_vq"]==16 and cfg["audio_codebook_sizes"]==[1024]*16
voice=next(v for v in manifest["builtin_voices"] if v["voice"]=="Junhao")
reference=voice["prompt_audio_codes"]
assert reference and all(len(r)==16 and all(0<=x<1024 for x in r) for r in reference)
sp=spm.SentencePieceProcessor(model_file=str(tts/"tokenizer.model"))
phrases={"es":"Hoy continuamos leyendo el libro.","en":"Today we continue reading the book.","de":"Heute lesen wir das Buch weiter.","fr":"Aujourd'hui, nous continuons à lire le livre.","it":"Oggi continuiamo a leggere il libro.","pt":"Hoje continuamos a ler o livro.","zh":"今天我们继续读这本书。"}
def text_rows(tokens):
    return [[token]+[cfg["audio_pad_token_id"]]*16 for token in tokens]
for locale,text in phrases.items():
    tokens=sp.encode(text,out_type=int)
    assert tokens
    rows=text_rows(templates["user_prompt_prefix_token_ids"]+[cfg["audio_start_token_id"]])
    rows += [[cfg.get("audio_user_slot_token_id",8)]+r for r in reference]
    rows += text_rows([cfg["audio_end_token_id"]]+templates["user_prompt_after_reference_token_ids"]+tokens+templates["assistant_prompt_prefix_token_ids"]+[cfg["audio_start_token_id"]])
    assert len(rows)<=2048
    maximum=min(375,manifest["generation_defaults"]["max_new_frames"])
    (root/f"{locale}.rows").write_text(f'{cfg["audio_assistant_slot_token_id"]} {len(rows)} {maximum}\n'+"\n".join(" ".join(map(str,row)) for row in rows))

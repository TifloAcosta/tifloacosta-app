#!/usr/bin/env python3
"""Collect actual, SHA-pinned evidence for retained engines. Not release approval."""
import argparse
import collections
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import stat
import zipfile

ROOT = Path(__file__).resolve().parents[1]
# Immutable GitHub Actions artifact archives; these are not test fixtures.
PINS = {
    'runtime': (17100569839, 'c13ceadca5f1b6606bc2e21ae196914d2a0f6e7b9791c304b64702113a9f377e'),
    'inventory': (17034356961, '28236a2e165cc45e60b2ea7a44e3a084c72d531cd0c34a63168c235ae6bcca31'),
    'provenance': (17032300554, 'ab45f2f55c5ae9e08fb005ac5dba7b0dc03d16c1dabf1bcd3851e9f986958fa1'),
    'additional': (17032033278, '1617ca96eb1076d516335780e3dd86ce231c071705d2d97a70693bda0281d39c'),
    'cards': (16937208923, 'a0fb48411fbf3b6cb469b55d0dfa3b15b65e066cedc0f702881f157f50a4615a'),
    'nvidia': (16937014390, '6a4ddfdc3283e19e0e84f0e4f8d254e9f4a2b330a6a7fe983d5ce5b330ca8c73'),
}
REPRESENTATIVES = {'kokoro':'kokoro:af_alloy', 'supertonic3':'supertonic3:F1:es',
                   'kitten-pico-es':'kitten-pico-es:elena:es', 'magpie':'magpie:0:es'}
USES = {'reading','preview','audio','daisy'}

def sha(data):
    return hashlib.sha256(data).hexdigest()

def members(source, expected):
    data = source.read_bytes()
    if sha(data) != expected: raise ValueError(f'Artifact digest mismatch: {source.name}')
    with zipfile.ZipFile(source) as z:
        names=z.namelist()
        if len(set(names)) != len(names) or len(names)>200:
            raise ValueError('Unsafe archive inventory')
        found={}
        for i in z.infolist():
            if i.is_dir(): continue
            if (i.filename.startswith('/') or '..' in Path(i.filename).parts or '\\' in i.filename
                    or stat.S_ISLNK(i.external_attr>>16) or i.file_size>8*1024*1024):
                raise ValueError('Unsafe evidence ZIP entry')
            found[i.filename]=z.read(i)
        return found

def collect(archives, output):
    if output.exists(): raise ValueError('Use a clean evidence staging destination')
    available={name:members(archives/f'{ident}.zip',digest) for name,(ident,digest) in PINS.items()}
    runtime=available['runtime']['safe-runtime.log']
    link=available['runtime']['safe-linked-libraries.txt']
    linepat=r'(?m)^SAFE_WAV (\S+) (\S+) ([1-9][0-9]*)\s*$'
    rows=[(v,u,int(n)) for v,u,n in re.findall(linepat,runtime.decode('utf-8'))]
    expected={(v,u) for v in REPRESENTATIVES.values() for u in USES}
    if len(rows)!=16 or {(v,u) for v,u,n in rows}!=expected or any(n<=2444 for _,_,n in rows):
        raise ValueError('Missing actual representative runtime coverage')
    if b'SAFE_PASS: 86 registered voices, actual installed representative of every engine, all four uses' not in runtime or b'** TEST SUCCEEDED **' not in runtime:
        raise ValueError('No positive runtime result')
    if re.search(rb'MediaPipeTasks|MossIOS|PhononTTS',link,re.I):
        raise ValueError('Excluded runtime link detected')
    provenance=json.loads(available['provenance']['provenance/report.json'])
    hindi=provenance['magpie_hindi']
    if (hindi['same_row_multiset_as_sum'] is not True or hindi['distinct_merged_rows_not_in_sources']!=0 or
            hindi['distinct_source_rows_not_in_merged']!=0):
        raise ValueError('Dictionary provenance mismatch')
    inventory=json.loads(available['inventory']['exact-full-notice-inventory.json'])['files']
    expected_notices={n['name']:(n['bytes'],n['sha256']) for n in inventory}
    if len(inventory)!=82 or len(expected_notices)!=82:
        raise ValueError('Incomplete original notice inventory')
    spec=importlib.util.spec_from_file_location('safe_gate',ROOT/'NeuralDiagnostics/prepare-reviewed-safe-internal-project.py')
    gate=importlib.util.module_from_spec(spec);spec.loader.exec_module(gate)
    actual_notices=gate.prior.notice_inventory(ROOT)
    if {name:(len(data),sha(data)) for name,data in actual_notices.items()}!=expected_notices:
        raise ValueError('Staged notices differ from prior exact inventory')
    # The additional public model terms and original agreements must also
    # match the downloaded historical artifacts independently of staging.
    for name in ('supertonic-openrail-m.txt','kitten-model-card.txt','nemo-dictionary-source-license.txt','cmudict-license.txt'):
        if available['additional'][name]!=actual_notices[name]:
            raise ValueError('Original additional notice changed: '+name)
    for name in ('magpie-tts-model-card.txt','magpie-codec-model-card.txt'):
        if available['cards'][name]!=actual_notices[name]:
            raise ValueError('Original model card changed: '+name)
    for name in ('nvidia-open-model-license-2025','nvidia-open-model-license-2024','nvidia-trustworthy-ai-terms'):
        for ext in ('.pdf','.txt'):
            if available['nvidia'][name+ext]!=actual_notices[name+ext]:
                raise ValueError('Original NVIDIA terms changed')
    assert sha(actual_notices['supertonic-openrail-m.txt'])=='0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f'
    catalog=gate.catalog_bytes(gate.prior.read_regular(ROOT/'Resources/reader-neural-voice-catalog.json'))
    output.mkdir()
    evidence=output/'evidence';evidence.mkdir()
    def pin(data):
        digest=sha(data);(evidence/digest).write_bytes(data);return digest
    def pin_json(value):
        return pin((json.dumps(value,ensure_ascii=False,indent=2)+'\n').encode())
    raw=pin(runtime);link_digest=pin(link)
    provenance_digest=pin(available['provenance']['provenance/report.json'])
    inventory_digest=pin(available['inventory']['exact-full-notice-inventory.json'])
    # Materialize actual documents, not invented review records.
    license_sets={
      'kokoro':['kokoro-license.txt','kokoro-original-readme.txt','kokoro-original-voices.txt','g2p-license.txt','g2p-licenses.txt','g2p-notice.txt','sherpa-license.txt','onnxruntime-license.txt','onnxruntime-third-party-notices.txt','speech-swift-license.txt'],
      'supertonic3':['supertonic-openrail-m.txt','onnxruntime-license.txt','onnxruntime-third-party-notices.txt'],
      'kitten-pico-es':['KittenML-Attribution.txt','kitten-model-card.txt','g2p-license.txt','g2p-licenses.txt','g2p-notice.txt','onnxruntime-license.txt','onnxruntime-third-party-notices.txt'],
      'magpie':['magpie-tts-model-card.txt','magpie-codec-model-card.txt','nvidia-model-notice.txt','nvidia-open-model-license-2025.pdf','nvidia-open-model-license-2024.pdf','nvidia-trustworthy-ai-terms.pdf','nvidia-open-model-license-2025.txt','nvidia-open-model-license-2024.txt','nvidia-trustworthy-ai-terms.txt','nemo-speech-license.txt','nemo-speech-notice.txt','nemo-speech-third-party-notices.txt','nemo-ggml-llama-license.txt','nemo-miniaudio-license.txt','nemo-dictionary-source-license.txt','cmudict-license.txt','cmudict-attribution.txt','pinyin-to-ipa-license.txt'],
    }
    engines={}
    for engine,voice in REPRESENTATIVES.items():
        paths={name:pin(actual_notices[name]) for name in license_sets[engine]}
        uses={u:n for v,u,n in rows if v==voice}
        runtime_summary=pin_json({'voice':voice,'wavBytesByUse':uses,'originalLogSHA256':raw,'run':50017483475,
                                  'scope':'Representative installed on simulator, not each voice on physical device'})
        engines[engine]={'status':'pending-final-review','runtimeEvidence':runtime_summary,
                         'readingEvidence':runtime_summary,'distributionDocuments':paths}
    out={'schema':1,'version':'1.7.3','scope':'draft-retained-86-evidence-not-approval','catalogSHA256':sha(catalog),
         'diagnosticRun':50017483475,'diagnosticCommit':'0b70ddc94f464a3261f52a84cf23c6a618cd5cf4',
         'archives':{k:{'artifactID':i,'sha256':d} for k,(i,d) in PINS.items()},
         'engines':engines,'exactNoticeInventorySHA256':inventory_digest,
         'runtimeLinkInventorySHA256':link_digest,'magpieDictionaryProvenanceSHA256':provenance_digest,
         'remaining':['actual successful Supertonic acceptance test','substantive retained license/linkage review','integration and navigation audit on final branch','signed archive checks'],
         'distributionApproved':False}
    (output/'draft-evidence-index.json').write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print('SAFE_EVIDENCE_DRAFT_PASS: 16 actual WAV checks, 82 original notices, 4 evidence groups; no distribution approval')

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--archives',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True)
    a=p.parse_args()
    collect(a.archives,a.output)

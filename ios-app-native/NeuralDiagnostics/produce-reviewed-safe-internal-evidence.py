#!/usr/bin/env python3
"""Materialize the reviewed *internal candidate* scope from verified original evidence.
No signing, upload, user acceptance on behalf of testers, or public approval.
The signed device archive/release audits remain independent mandatory gates.
"""
import argparse
import collections
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import shutil
import stat
import tempfile

ROOT=Path(__file__).resolve().parents[1]
REPO=ROOT.parent
HERE=Path(__file__).resolve().parent

def load(name,path):
    spec=importlib.util.spec_from_file_location(name,HERE/path)
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    return module

collector=load('collector','collect-safe-retained-evidence.py')
gate=load('gate','prepare-reviewed-safe-internal-project.py')
TERMS=(17236233317,'e7ec90a02f4ed59a6bb930ef2831fe1fd3a298d09e2c61b7f14746d103cc44de')
KOKORO=(16936041939,'2f7cef8fbbf289bb9624bce3c0db083487848db033a1c0a2f7bfa54e47b286cb')
TERMS_RUN=50313734945
# Source reviewed against the original evidence; a changed file requires a new
# substantive review, not merely a fresh hash.
SOURCE_BLOBS={
 # 18 Dec: successor of exactly VALID INTERNAL_ONLY 500204. Apple read-only run
 # 50313987696 verified 500205, reconciling one older same-number reservation
 # only with exact completed upload and valid internal build; unknown/new uploads
 # and any additional target build still block. 23 inventory/export tests passed.
 '.github/scripts/native-neural-internal-inventory.mjs':'59c9add25d9c44af2bafd42fc72c86f652742563',
 'ios-app-native/Sources/ReaderNeuralVoiceInstaller.swift':'31c70d8e55a99aac1a8383cd4bb71b0148d0a53f',
 # 18 Dec: reviewed engine-specific navigation and voice filtering; the installer,
 # explicit Supertonic acceptance, terms sheet and per-action gate remain intact.
 # Fresh real acceptance test 50313734945; integration and six-language UI passed.
 'ios-app-native/Sources/ReaderNeuralCatalogScreen.swift':'b7d5f7439c30f8be774576f70945d3c3b76dbd93',
 'ios-app-native/Sources/ReaderNeuralNotices.swift':'77b7a2787e08bddb379647328d178c2d10bd0485',
 'ios-app-native/NeuralDiagnostics/SafeNeuralIOS/Tests/SafeNeuralTests.swift':'4ac502196f4d061f8debdefc8b684b90c8bc9180',
 'ios-app-native/NeuralRuntimeCandidate/ReaderNeuralCandidateRegistry.swift':'6b910d9942912ded88158bfe35dba2700912b75e',
 'ios-app-native/NeuralRuntimeCandidate/ReaderNeuralSupertonicRegistry.swift':'df48691d565e08a8f0204636aa0e4b645d4e0826',
 # 18 Dec: synthesis-only whitespace normalization; same model, speakers and
 # 2-thread default. Actual timing shows inference slower than realtime; physical
 # performance remains unverified. Kitten normalizes only Spanish typography.
 'ios-app-native/NeuralRuntimeCandidate/ReaderNeuralMagpieAdapter.swift':'bab7764ff3caf49785799a3b06e0e697b71654ec',
 'ios-app-native/NeuralRuntimeCandidate/ReaderNeuralKittenInput.swift':'96a53fd21523da9b72d47e3d0335eb8af63703b1',
 'ios-app-native/Sources/ReaderNeuralTextFragments.swift':'cef885b70b609e6725062792649ff6999da69de4',
 'ios-app-native/NeuralDiagnostics/MagpieBridge.cpp':'c15b1e511891fca4da19997e189fe5704fefd731',
 'ios-app-native/NeuralRuntimeCandidate/ReaderNeuralSafeInternalRegistry.swift':'89272df0bb22e176916df79ecb73232cf2c78962',
 'ios-app-native/NeuralRuntimeCandidate/KittenML-Attribution.txt':'fa94ab59a124463eb1775fa329c99886ad4cca3d',
 'ios-app-native/NeuralDiagnostics/magpie-tokenizer-member-ranges.json':'c90c30285697d2c83332dad9badb46b0ddbccb87',
 'ios-app-native/NeuralDiagnostics/collect-safe-retained-evidence.py':'34293c5af02c7e005637345403ba79b88782bf2c',
 'ios-app-native/NeuralDiagnostics/prepare-safe-neural-project.py':'7e62ff674b228a54d43f88e5253d99960570cbd7',
 'ios-app-native/NeuralDiagnostics/prepare-reviewed-safe-internal-project.py':'68cdfb00fddd6ab795690db36031a4e1cc3fcb65',
 # 18 Dec: real Xcode 26.3/macos-15 device mini-archive run 50273478843
 # passed exact static artifact and wrapper verification: ORT 1.28.2
 # (44,739,584 bytes) and Sherpa 2.0.4 (30,567,408 bytes), both static.
 # Xcode generated 33,128/33,112-byte dylib wrappers with empty __text,
 # no exported functionality or resources; both SDKs remained in the link
 # map and had no dynamic references. The exact static product path
 # disambiguates the separately downloaded shared ORT product. Full
 # signed archive still must pass these checks, IPA absence and signature.
 # No executable code, app minimum OS, model resources or scope changed.
 'ios-app-native/NeuralDiagnostics/prepare-signed-safe-internal-project.py':'3413adb8543a6d1cb2daef2740e577a60956b430',
 'ios-app-native/NeuralDiagnostics/remove-embedded-static-neural-frameworks.py':'d8abf4172aaa004773e7b647cc472a9e0ab90cfe',
 # 17 Dec: narrowly re-reviewed after pre-upload sed invalid-byte failure.
 # Bytewise parser preserves all previous exclusions and fails on missing/empty sections.
 'ios-app-native/NeuralDiagnostics/verify-safe-neural-linkage.py':'0021b233ec5b4cec236ac33155d6925e499b43f0',
 # 17 Dec: alternate standard Apple Silicon runner; only runner and Xcode selection changed.
 # Internal-only check, exact source gates, signature, inventory and archive checks remain intact.
 # 18 Dec: added cleanup regression and real archive/static link verification.
 '.github/workflows/ios-neural-safe-reviewed-internal-upload.yml':'684183b47c205dc07c18de672cb563d1d5c03922',
}
REVIEW={
 'kokoro':(
   'The quantized model and official voice table are pinned to 57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2; the paired Apache-2.0 license, original model README/voices and separately pinned G2P license/NOTICE/third-party credits are retained. The source and runtime pins, Sherpa/ORT notices and actual 50-voice corpus are consistent with this candidate. This is not a claim that the four omitted Hindi entries or every device are validated.'),
 'supertonic3':(
   'The exact OpenRAIL-M terms identified by the model registry include distribution, notice and downstream use restrictions. The original verified text is included; the accessible explicit acceptance refers to sections 4, 5 and Attachment A and is bound to the exact license hash. Until acceptance the installer and reading lease reject Supertonic; no acceptance is made on behalf of testers. Test 50313734945 executed this acceptance path. Users are reminded to disclose generated audio; other engines remain available. No claim is made of a legal certification.'),
 'kitten-pico-es':(
   'The exact publisher model card for a5632deac7d92f6178db814d933eba746a97f2dc declares Apache-2.0. The attribution identifies the four original Spanish voices, locally extracted matrices and output-level adjustment. Fresh 50298849688 exercise of the four Spanish voices passed 28 cases after typography normalization; source and voice identity remain unchanged. Model/voice bytes and separate G2P credits are pinned; the representative Elena supports the four tested modes. No all-device or four-voice physical certification is inferred.'),
 'magpie':(
   'The exact NVIDIA TTS and codec publisher cards identify their separate NVIDIA Open Model License terms. TTS documentation explicitly lists accessibility and narration among intended uses. The 2025 and 2024 original agreements, Trustworthy AI terms and prescribed attribution are preserved, as are NeMo/CMU and dictionary source notices. The 10 tokenizer archive members are exact pinned publisher bytes; the Hindi full-row provenance comparison has zero unmatched rows. The internal reader uses provided fixed speakers, not voice cloning or a new model; no bypass of a documented safeguard is authorized. Actual Magpie runtime and native-link checks 50302475947 and 50314074409 passed; synthesis speed on the physical iPhone remains to be confirmed. The final Mach-O/object map and packaged notices still require the independent archive check.')
}

def sha(data): return hashlib.sha256(data).hexdigest()
def git_blob(data): return hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
def json_bytes(data): return (json.dumps(data,ensure_ascii=False,indent=2,sort_keys=True)+'\n').encode()
def source_review():
    for name,pin in SOURCE_BLOBS.items():
        path=REPO/name
        if path.is_symlink() or git_blob(path.read_bytes())!=pin:
            raise ValueError('Substantive source review must be renewed: '+name)

def produce(archives,output):
    if output.exists(): raise ValueError('Use a clean output directory')
    source_review()
    # Both original ZIPs are hashed before reading; no test fixture can
    # masquerade as the actual acceptance or international synthesis record.
    terms=collector.members(archives/f'{TERMS[0]}.zip',TERMS[1])
    terms_log=terms['safe-runtime.log']
    if (b'SAFE_TERMS_PASS: exact terms, deliberate acceptance, only Supertonic gated, no preacceptance transfer' not in terms_log
        or b'testSupertonicTermsRequireAcceptance' not in terms_log or b'** TEST SUCCEEDED **' not in terms_log):
        raise ValueError('Missing actual successful Supertonic acceptance test')
    if re.search(rb'MediaPipeTasks|MossIOS|PhononTTS',terms['safe-linked-libraries.txt'],re.I):
        raise ValueError('Unexpected linked runtime in terms evidence')
    kokoro=collector.members(archives/f'{KOKORO[0]}.zip',KOKORO[1])
    corpus=kokoro['_temp/kokoro-reader.log']
    rows=re.findall(rb'(?m)^KOKORO_IOS_WAV sid=(\d+) bytes=(\d+)\s*$',corpus)
    expected=set(range(54))-set(range(31,35))
    if {int(sid) for sid,size in rows}!=expected or any(int(size)<=2444 for sid,size in rows) or b'** TEST SUCCEEDED **' not in corpus:
        raise ValueError('Missing actual retained Kokoro corpus')
    with tempfile.TemporaryDirectory() as work:
        draft=Path(work)/'draft'
        collector.collect(archives,draft)
        index=json.loads((draft/'draft-evidence-index.json').read_bytes())
        if index['distributionApproved'] is not False or set(index['engines'])!=set(gate.COUNTS):
            raise ValueError('Incorrect preliminary review scope')
        catalog=gate.catalog_bytes(gate.prior.read_regular(ROOT/'Resources/reader-neural-voice-catalog.json'))
        if index['catalogSHA256']!=sha(catalog): raise ValueError('Catalog changed')
        output.mkdir()
        target=output/'evidence';target.mkdir()
        def pin(data):
            digest=sha(data); path=target/digest
            if path.exists() and path.read_bytes()!=data: raise ValueError('Evidence conflict')
            path.write_bytes(data); return digest
        def copy(digest):
            if not re.fullmatch(r'[a-f0-9]{64}',digest): raise ValueError('Wrong draft digest')
            data=(draft/'evidence'/digest).read_bytes()
            if sha(data)!=digest: raise ValueError('Draft evidence mismatch')
            return pin(data)
        def record(value): return pin(json_bytes(value))
        terms_digest=pin(terms_log)
        terms_link=pin(terms['safe-linked-libraries.txt'])
        corpus_digest=pin(corpus)
        inventory=copy(index['exactNoticeInventorySHA256'])
        link=copy(index['runtimeLinkInventorySHA256'])
        provenance=copy(index['magpieDictionaryProvenanceSHA256'])
        source_pins=record({'scope':'exact candidate source reviewed','gitBlobSHA1':SOURCE_BLOBS})
        # The original document bytes accompany the review, not just a label.
        review_rows={}
        for engine,entry in index['engines'].items():
            license_docs={name:copy(digest) for name,digest in entry['distributionDocuments'].items()}
            runtime_data=json.loads((draft/'evidence'/entry['runtimeEvidence']).read_bytes())
            runtime_data['originalLogSHA256']=copy(runtime_data['originalLogSHA256'])
            if engine=='kokoro': runtime_data['internationalCorpusSHA256']=corpus_digest
            if engine=='supertonic3':
                runtime_data['termsTestSHA256']=terms_digest
                runtime_data['termsTestRun']=TERMS_RUN
            actual_runtime=record(runtime_data)
            notes={'scope':'candidate technical review; internal only; archive and device checks remain mandatory',
                   'engine':engine,'review':REVIEW[engine],'documents':license_docs,
                   'inventorySHA256':inventory,'reviewedSourceSHA256':source_pins}
            if engine=='supertonic3': notes['termsEvidenceSHA256']=terms_digest
            if engine=='magpie': notes['dictionaryProvenanceSHA256']=provenance
            distribution=record(notes)
            extra=[]
            if engine=='magpie':
                # Separate substantive records for TTS, codec and the original
                # tokenizer members; each retains the applicable source documents.
                for name,license_names in [
                    ('TTS v2607 fixed GGUF',['magpie-tts-model-card.txt','nvidia-open-model-license-2025.pdf','nvidia-model-notice.txt','nvidia-trustworthy-ai-terms.pdf']),
                    ('codec decoder fixed GGUF',['magpie-codec-model-card.txt','nvidia-open-model-license-2024.pdf','nvidia-model-notice.txt']),
                    ('tokenizer members from original TTS archive',['magpie-tts-model-card.txt','nvidia-open-model-license-2025.pdf','nemo-dictionary-source-license.txt','cmudict-license.txt','cmudict-attribution.txt','nvidia-model-notice.txt'])]:
                    row={'package':name,'reviewScope':'internal candidate; exact source and applicable original notices',
                         'documents':{n:license_docs[n] for n in license_names},'reviewSHA256':distribution,
                         'reviewedSourceSHA256':source_pins}
                    if name.startswith('tokenizer'):row['dictionaryProvenanceSHA256']=provenance
                    extra.append({'license':'NVIDIA-Open-Model-License','evidenceSHA256':record(row)})
            review_rows[engine]={'status':'reviewed-internal','runtimeEvidence':actual_runtime,
                                 'readingEvidence':actual_runtime,'distributionEvidence':distribution,
                                 'additionalPackageLicenses':extra}
        scope_rows={
            'retainedNativeLinkage':record({'conclusion':'Retained simulator linkage checked; actual iPhoneOS archive and object map are mandatory before upload.',
                                           'originalLinkSHA256':link,'termsLinkSHA256':terms_link,'sourceSHA256':source_pins}),
            'retainedLicenseNotices':record({'conclusion':'Complete original 82-resource inventory reconciled, including separate publisher terms and source attributions; verify exact signed IPA bytes.',
                                            'inventorySHA256':inventory,'engineReviews':{n:r['distributionEvidence'] for n,r in review_rows.items()}}),
            'excludedEngineAbsence':record({'conclusion':'Phonon/MOSS/MediaPipe runtime excluded from tested project and simulator linkage; historical notice documents are not runtime engines. Signed archive requires independent physical absence check.',
                                           'originalLinkSHA256':link,'termsLinkSHA256':terms_link,'sourceSHA256':source_pins}),
            'retainedRuntimeScope':record({'conclusion':'86 catalog identities and 35 previews; four representative actual installs and each of four runtime uses. Kokoro corpus spans all retained 50 voices. Physical device acceptance remains for internal testers.',
                                          'runtimeEvidence':{n:r['runtimeEvidence'] for n,r in review_rows.items()},'termsSHA256':terms_digest,'kokoroCorpusSHA256':corpus_digest})
        }
        review={'schema':1,'version':'1.7.3','scope':'internal-testflight-86','group':'Probadores TifloAcosta',
                'diagnosticCommit':gate.DIAGNOSTIC_COMMIT,'diagnosticRun':gate.DIAGNOSTIC_RUN,
                'catalogSHA256':sha(catalog),'engines':review_rows,
                'scopeReviews':{n:{'status':'reviewed-internal','evidenceSHA256':digest} for n,digest in scope_rows.items()}}
        (output/gate.EVIDENCE_NAME).write_bytes(json_bytes(review))
        if len(list(target.iterdir()))>=99:raise ValueError('Too many evidence members for upload validator')
        gate.validate_review(output,catalog)
        print('SAFE_REVIEWED_INTERNAL_EVIDENCE_PASS: actual reviewed 86-voice evidence validated; no signing or upload')

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--archives',type=Path,required=True)
    parser.add_argument('--output',type=Path,required=True)
    args=parser.parse_args()
    produce(args.archives,args.output)

#!/usr/bin/env python3
"""Produce a candidate review record from the exact accepted beta evidence.
Not a legal certification; real archive, signing and manual release gates remain.
"""
import argparse, importlib.util, json, hashlib, shutil
from pathlib import Path
p=Path(__file__).with_name('prepare-reviewed-safe-public-18-project.py')
spec=importlib.util.spec_from_file_location('public',p)
gate=importlib.util.module_from_spec(spec);spec.loader.exec_module(gate)
ROOT=p.resolve().parents[1]
INVENTORY='7736e5c4160d2280784afccf09b79304da3f67d242b1bfd8c2fd37dbe31a6e82'
SOURCE_RUN=50329131568
SOURCE_ARTIFACT=17240972638
SOURCE_SHA='764aaeba43e309112b16ad29d08c3372dc96bc5506f75f4fd93707a00b2716ed'
REVIEWS={
 'kitten-pico-es': 'The exact publisher card declares Apache-2.0. Section 4 permits redistribution conditioned on providing the license, retaining applicable attribution and identifying modifications. The complete Apache text in the shared notice inventory, the original model card, dedicated Kitten attribution disclosing extracted matrices and output adjustment, and G2P/ORT notices must ship unchanged. No new speakers or model substitution.',
 'kokoro': 'The pinned original model and voice table are paired with Apache-2.0 terms. Section 4 permits redistribution with license, attribution and change notices. Preserve original README, voice credits, G2P, Sherpa, speech-swift and ORT notices and exact 50-voice scope.',
 'supertonic3': 'OpenRAIL-M sections 2 and 4 permit distribution subject to the downstream restrictions, original license and notices, and marking modifications. Section 5 and Attachment A must bind users. Existing explicit acceptance tied to the exact license hash rejects installation and reading before acceptance; source identity and successful test 50313734945 must be reconfirmed in CI. Do not assent for a user. Preserve original text and output disclosure prompt. No claim of legal enforceability in every jurisdiction.',
 'magpie': 'NVIDIA 2024 and 2025 Open Model licenses grant distribution under sections 2 and 3 conditioned on terms, original agreements and prescribed notice. Exact TTS and codec cards, both agreements, Trustworthy AI terms, required attribution, separate component and dictionary credits must remain available. Accessibility/narration is documented intended use; fixed supplied speakers only, no cloning or guardrail circumvention. Retain the tested package hashes. Physical-device speed and default-picker issues are deferred by the owner, not represented as fixed.'
}
def digest(b):return hashlib.sha256(b).hexdigest()
def review(beta_dir,out, check_notices=False):
 beta_dir=Path(beta_dir); out=Path(out)
 cat=gate.catalog_bytes((ROOT/'Resources/reader-neural-voice-catalog.json').read_bytes())
 beta=json.loads(gate.internal.validate_review(beta_dir,cat))
 src=beta_dir/'evidence'
 def read(h):
  b=(src/h).read_bytes()
  if digest(b)!=h:raise ValueError('Evidence mismatch '+h)
  return b
 for f in src.iterdir():read(f.name)
 inventory=json.loads(read(INVENTORY))
 inv={x['name']:x['sha256'] for x in inventory['files']}
 if len(inv)!=82:raise ValueError('Unexpected notice inventory')
 if check_notices:
  actual=gate.prior.notice_inventory(ROOT)
  if {k:digest(v) for k,v in actual.items()}!=inv:raise ValueError('Staged notices differ from reviewed 82 resources')
 if not out.exists():out.mkdir()
 if list(out.iterdir()):raise ValueError('Use empty output directory')
 dst=out/'evidence';shutil.copytree(src,dst)
 def record(obj):
  b=(json.dumps(obj,sort_keys=True,ensure_ascii=False,indent=2)+'\n').encode()
  h=digest(b);(dst/h).write_bytes(b);return h
 result={k:v for k,v in beta.items() if k!='group'}
 result.update(version='1.8',scope='appstore-public-18-86',audience='APP_STORE')
 reviewed={}
 for name,row in result['engines'].items():
  original=row['distributionEvidence']; d=json.loads(read(original))
  if d['engine']!=name or d['inventorySHA256']!=INVENTORY:raise ValueError('Source review mismatch')
  for filename,h in d['documents'].items():
   read(h)
   if inv.get(filename)!=h:raise ValueError('Notice identity mismatch '+filename)
  reviewed[name]=record({'engine':name,'scope':'public 1.8 candidate distribution review; archive verification required','originalBetaEvidence':original,'documents':d['documents'],'inventorySHA256':INVENTORY,'review':REVIEWS[name],'sourceArtifact':SOURCE_ARTIFACT,'sourceArtifactSHA256':SOURCE_SHA})
  row.update(status='reviewed-public',distributionEvidence=reviewed[name])
 for name,row in result['scopeReviews'].items():
  row.update(status='reviewed-public',evidenceSHA256=record({'scope':name,'priorEvidence':row['evidenceSHA256'],'conclusion':'Retain exact tested code, package identities and notices; recheck actual public release archive before signing or upload.'}))
 result['scopeReviews']['publicDistributionRights']={'status':'reviewed-public','evidenceSHA256':record({'engineReviews':reviewed,'sourceRun':SOURCE_RUN,'sourceArtifact':SOURCE_ARTIFACT,'sourceArtifactSHA256':SOURCE_SHA,'conclusion':'Publisher grants permit the stated distribution subject to the retained terms and notices; technical candidate review only, not a legal certification or archive approval.'})}
 result['scopeReviews']['manualReleaseAuthorization']={'status':'reviewed-public','evidenceSHA256':record({'authorizationRecord':'https://github.com/TifloAcosta/tifloacosta-app/issues/410','scope':'Owner authorizes version 1.8 for Apple review only. Manual release only. No public release until explicit owner authorization after Android 1.8 is ready. This record never authorizes pressing Release.'})}
 (out/gate.EVIDENCE_NAME).write_text(json.dumps(result,sort_keys=True,ensure_ascii=False,indent=2)+'\n')
 gate.validate_review(out,beta_dir,cat)
 print('Public candidate evidence validated: four engines, 86 voices, 82 original notices; no signing or upload.')
if __name__=='__main__':
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--beta',required=True,type=Path);a.add_argument('--out',required=True,type=Path);a.add_argument('--check-notices',action='store_true');v=a.parse_args();review(v.beta,v.out,v.check_notices)

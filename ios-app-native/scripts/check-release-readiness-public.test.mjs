import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {evaluateReadiness} from './check-release-readiness.mjs';
const load=()=>JSON.parse(fs.readFileSync(new URL('../release-readiness-1.7.json',import.meta.url),'utf8'));
const check=m=>evaluateReadiness(m,'public',()=>true);
test('accepted candidate passes without changing partial status',()=>{const r=check(load());assert.deepEqual(r.blockers,[]);assert.equal(r.implemented,24);assert.equal(r.deferred.length,9)});
test('missing authorization blocks',()=>{const m=load();delete m.publicRelease.authorization;assert.ok(check(m).blockers.length)});
test('missing limitation blocks',()=>{const m=load();m.publicRelease.acceptedLimitations.pop();assert.ok(check(m).blockers.length)});
test('wrong commit blocks',()=>{const m=load();m.publicRelease.acceptedLimitations[0].validatedCommit='0'.repeat(40);assert.ok(check(m).blockers.length)});
test('unverified audit blocks',()=>assert.ok(evaluateReadiness(load(),'public',()=>false).blockers.length));
test('missing evidence blocks',()=>{const m=load();m.publicRelease.acceptedLimitations[0].evidence=[];assert.ok(check(m).blockers.length)});
test('unapproved requirement blocks',()=>{const m=load();m.requirements.find(x=>x.id===1).status='partial';assert.ok(check(m).blockers.length)});
test('missing fifth audit blocks',()=>{const m=load();delete m.publicRelease.audits.backupRun;assert.ok(check(m).blockers.length)});
test('internal beta gate unchanged',()=>assert.deepEqual(evaluateReadiness(load(),'internal-beta',()=>true).blockers,[]));

test('public signing cannot issue certificates or change capabilities',()=>{const w=fs.readFileSync(new URL('../../.github/workflows/ios-native-appstore-upload.yml',import.meta.url),'utf8');assert.match(w,/TIFLO_SIGNING_EXISTING_ONLY: '1'/);assert.match(w,/test "\$NEW_P12" = false/);assert.match(w,/TIFLO_SIGNING_NO_CAPABILITY_CHANGES: '1'/);assert.doesNotMatch(w,/-allowProvisioningUpdates/);assert.doesNotMatch(w,/Conservar P12 protegido si se generó/);const s=fs.readFileSync(new URL('./ensure-signing.mjs',import.meta.url),'utf8');assert.ok(s.indexOf("process.env.TIFLO_SIGNING_EXISTING_ONLY === '1'")<s.indexOf("certificateType:'DISTRIBUTION'"));});

test('public IPA validator uses Drive configuration, not obsolete AcoustID or invented Shazam entitlement',()=>{const p=fs.readFileSync(new URL('./verify-testflight-ipa.py',import.meta.url),'utf8');const w=fs.readFileSync(new URL('../../.github/workflows/ios-native-appstore-upload.yml',import.meta.url),'utf8');assert.doesNotMatch(p,/TIFLO_ACOUSTID_CLIENT|TifloAcoustIDClient|com.apple.developer.shazamkit/);assert.match(p,/actual_drive != expected_drive/);assert.match(p,/codesign.*--verify.*--strict/);assert.match(w,/TIFLO_CINEMA_PUBLIC_DRIVE_API_KEY:.*secrets.TIFLO_CINEMA_PUBLIC_DRIVE_API_KEY/);assert.match(w,/configure-cinema-drive-key.py --require/);});

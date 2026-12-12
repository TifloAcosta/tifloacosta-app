import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');
test('backup preserves current navigation and pause preference but never exports Gemini readiness',()=>{
 const s=read('NativeBackupPersonalData.swift'), reader=read('NativeTifloLector.swift');
 const capture=s.split('struct NativeBackupPreferencesSnapshot')[1].split('enum NativeBackupMetadataArchive')[0];
 assert.match(capture,/"native-reader-pause-bookmark-v1"/);
 assert.doesNotMatch(capture,/native-reader-gemini-validated/);
 assert.match(s,/case "native-reader-navigation-unit": return \(0\.\.\.17\)\.contains\(value\)/);
 assert.match(reader,/options\.append\(\(17, readerPercentageStepLabel\(\)\)\)/);
 assert.match(s,/defaults\.bool\(forKey: "native-reader-gemini-validated-3\.8-flash-tts"\) &&\s*NativeVoiceCredentialStore\.hasKey\("gemini"\)/);
});

test('every portable fixed preference is also covered by durable restore recovery',()=>{
 const s=read('NativeBackupPersonalData.swift'), recovery=read('NativeBackupRecoveryPayload.swift');
 const groups=[...s.matchAll(/static let (?:integer|boolean|number|string)Keys = \[([\s\S]*?)\]/g)];
 assert.equal(groups.length,4);
 const keys=groups.flatMap(m=>[...m[1].matchAll(/"([^"]+)"/g)].map(k=>k[1]));
 assert.ok(keys.length>30);
 const allowlist=recovery.split('private static let keys: Set<String> = [')[1].split(']')[0];
 for(const key of keys) assert.ok(allowlist.includes('"'+key+'"'), 'Missing recovery key: '+key);
 assert.ok(!allowlist.includes('native-reader-gemini-validated'));
});

test('reader control layout backup matches the current stable IDs and validates restored values',()=>{
 const s=read('NativeBackupPersonalData.swift'), reader=read('NativeTifloLector.swift');
 const ids=body=>[...body.matchAll(/"([^"]+)"/g)].map(m=>m[1]).sort();
 const live=reader.match(/private var layoutDefaults: \[String\] \{\s*\[([^\]]+)\]/);
 const portable=s.match(/static func validReaderLayout[\s\S]*?let allowed: Set<String> = \[([^\]]+)\]/);
 assert.ok(live && portable);
 assert.deepEqual(ids(live[1]),ids(portable[1]));
 assert.match(s,/case "native-reader-control-order-v1", "native-reader-hidden-controls-v1":\s*offer\(key, value, allowed: NativeBackupPreferencesSnapshot\.validReaderLayout\(value\)\)/);
 assert.match(s,/Set\(ids\)\.count == ids\.count && ids\.allSatisfy/);
 assert.match(s,/!validReaderLayout\(value\) \{ return nil \}/);
});

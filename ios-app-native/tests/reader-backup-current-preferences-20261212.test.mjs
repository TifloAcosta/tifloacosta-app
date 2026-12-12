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

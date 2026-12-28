import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(path+name,'utf8');
test('resolved system TTS voice alone controls rate pitch volume and custom pauses',()=>{
 const service=read('NativeReaderPlaybackService.kt');
 const start=service.slice(service.indexOf('private fun speakCurrent()'),service.indexOf('private fun freezePhononSettings()'));
 assert.match(start,/if\(neuralEnabled\)\{speakNeural\(\);return\}/);
 assert.match(start,/systemVoiceProfile = NativeReaderVoiceProfiles\.read\(prefs\.all, engine\.defaultEngine\.orEmpty\(\),\s*engine\.voice\?\.name\.orEmpty\(\)\)/);
 assert.match(start,/systemSpeakingRate = NativeReaderVoiceProfiles\.rate\(systemVoiceProfile, explicitSpeed, speed\)/);
 assert.match(start,/KEY_PARAM_VOLUME, profile\.volume/);
 assert.match(start,/NativeReaderVoiceProfiles\.pause\(profile, NativeReaderVoiceProfiles\.boundarySign\(text, end\)\)/);
});
test('voice profile drafts are isolated, only saved by explicit action and validated by backup',()=>{
 const settings=read('NativeReaderVoiceProfileSettings.kt'), backup=read('NativeReaderBackup.kt');
 assert.match(settings,/speaker\.previewProfile\(sample,voice,draft\)/);
 assert.match(settings,/prefs\.edit\(\)\.putString\(key,NativeReaderVoiceProfiles\.encode\(draft\)\)\.commit\(\)/);
 assert.match(settings,/prefs\.edit\(\)\.remove\(key\)\.commit\(\)/);
 assert.match(backup,/if \(key\.startsWith\("voice\.profile\."\)\) return NativeReaderVoiceProfiles\.portable\(key, value\)/);
 const reader=read('NativeTifloLector.kt');
 assert.match(reader,/prefs\.edit\(\)\.remove\("speed\." \+ book\.id\)\.apply\(\)/);
 assert.match(reader,/speedPercent = 0, \/\/ The service resolves/);
});

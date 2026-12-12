import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
test('integrated Android system backup never migrates local credentials or music recognition consent',()=>{
 const root='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
 assert.match(read(root+'NativeReaderExternalVoiceKeys.kt'),/getSharedPreferences\("native-reader-voice-secure"/);
 assert.match(read(root+'NativeYouTubeAccount.kt'),/PREFS = "youtube-native-private"/);
 assert.match(read(root+'NativeMusicRecognitionSettings.kt'),/getSharedPreferences\("native-music-recognition"/);
 const legacy=read('mobile/android/app/src/main/res/xml/backup_rules.xml');
 const modern=read('mobile/android/app/src/main/res/xml/data_extraction_rules.xml');
 for(const block of [legacy,modern.split('<cloud-backup>')[1].split('</cloud-backup>')[0],modern.split('<device-transfer>')[1].split('</device-transfer>')[0]]){
   for(const name of ['native-reader-voice-secure.xml','youtube-native-private.xml','native-music-recognition.xml'])
     assert.ok(block.includes('<exclude domain="sharedpref" path="'+name+'" />'),name);
   assert.ok(block.includes('<exclude domain="file" path="reading-library/" />'));
   assert.ok(block.includes('<exclude domain="database" path="tiflo_reading.db" />'));
 }
});

import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const s=readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/NativeReaderPlaybackService.kt',import.meta.url),'utf8');
test('setting playback speed cannot implicitly resume a paused recorded book',()=>{
 const rate=s.split('private fun applyRecordedAudioSpeed()')[1].split('private fun sampleRecordedAudioPosition()')[0];
 assert.match(rate,/if \(!playing \|\| kind != "audio"\) return/);
 assert.equal((s.match(/\.playbackParams = /g)||[]).length,1);
 const segment=s.split('private fun openSegment(')[1].split('private fun systemSpeechAllowed()')[0];
 assert.match(segment,/if \(playing\) \{\s*media\.start\(\)\s*applyRecordedAudioSpeed\(\)/);
 assert.match(s,/player\?\.start\(\); applyRecordedAudioSpeed\(\)/);
});
test('released players cannot advance a different track and destruction samples live audio',()=>{
 const segment=s.split('private fun openSegment(')[1].split('private fun systemSpeechAllowed()')[0];
 assert.match(segment,/player = null\s*previous\?\.release\(\)/);
 assert.match(segment,/if \(player !== media \|\| kind != "audio" \|\| !playing \|\| segmentIndex != index\)\s*return@setOnCompletionListener/);
 assert.match(segment,/candidate\?\.release\(\)/);
 const destroy=s.split('override fun onDestroy()')[1];
 assert.match(destroy,/if \(playing\) sampleRecordedAudioPosition\(\)[\s\S]*?persist\(\)[\s\S]*?player\?\.release\(\)/);
});

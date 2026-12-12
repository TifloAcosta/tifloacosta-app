import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=f=>readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/'+f,import.meta.url),'utf8');
test('the explicit audio start location is applied before opening a saved segment',()=>{
 const s=read('NativeReaderPlaybackService.kt');
 const start=s.split('override fun onStartCommand(')[1].split('ACTION_PLAY ->')[0];
 assert.match(start,/openBook\(id,[\s\S]*?desiredSegment, desiredPosition\)/);
 assert.doesNotMatch(start,/openSegment\(/);
 const open=s.split('private fun openBook(')[1].split('private fun focusAudio()')[0];
 assert.match(open,/audioPaths\.size != found\.tracks\.size/);
 assert.doesNotMatch(open,/\.filter \{ it\.fileIndex in audioPaths\.indices \}/);
 assert.match(open,/segmentIndex = if \(explicit\) desiredSegment/);
 assert.match(open,/positionMs = if \(explicit\) desiredPosition\.coerceAtLeast\(0\)/);
});
test('last natural audio segment saves its known endpoint before stopping',()=>{
 const s=read('NativeReaderPlaybackService.kt');
 const complete=s.split('private fun completeRecordedSegment()')[1].split('private fun openSegment(')[0];
 assert.match(complete,/if \(segmentIndex < segments\.lastIndex\)/);
 assert.match(complete,/player = null\s*positionMs = endpoint\.coerceAtLeast\(0\)/);
 assert.match(complete,/completed\?\.release\(\)/);
 assert.match(complete,/pauseReading\(\)/);
 assert.match(s,/if \(playing && positionMs >= maximum && maximum > minimum\) \{\s*completeRecordedSegment\(\)/);
});
test('recovering a conversion requires the original and every track to still exist',()=>{
 const s=read('NativeReaderConversionOwner.kt').split('private fun recoverResult(')[1].split('fun cancel()')[0];
 assert.match(s,/tracks\.size!=book\.tracks\.size/);
 assert.match(s,/tracks\.any\{it\.length\(\)<=0L\}/);
 assert.match(s,/store\.originalFile\(book\)\?\.let\{it\.length\(\)>0L\}!=true/);
 assert.ok(s.indexOf('tracks.any')<s.indexOf('completeQueued(context)'));
});

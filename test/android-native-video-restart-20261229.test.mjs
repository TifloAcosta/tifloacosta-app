import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const player=readFileSync(path+'NativeYouTubePlayer.kt','utf8');
test('restart from beginning is explicit and requires saved local progress',()=>{
 assert.match(player,/resumeAllowed && videoId!=null && resumeStore\.get\(videoId\)!=null/);
 assert.match(player,/NativeVideoRestartCopy\.get\(uiLanguage, 0\)/);
 assert.match(player,/issue\("yt\.seekTo\(0,true\);"\)/);
});
test('restart rejects obsolete callbacks and cannot persist an old sample while waiting',()=>{
 assert.match(player,/sampledRestartGeneration != restartGeneration/);
 assert.match(player,/restartPending==null && canRecordNow\(\)/);
 assert.match(player,/lastGood=null\s+observedPlayback=false/);
 assert.match(player,/NativeVideoRestartPolicy\.Outcome\.CONFIRMED[\s\S]*resumeStore\.remove\(videoId\)/);
 assert.match(player,/restartPending\?\.let[\s\S]*return@evaluateJavascript/);
});

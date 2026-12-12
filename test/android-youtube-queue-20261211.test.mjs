import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=name=>readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/'+name,import.meta.url),'utf8');

test('ordered queue preserves repeated entries and the selected occurrence',()=>{
 const activity=read('NativePrototypeActivity.kt');
 const search=read('NativeYouTubeSearch.kt');
 const collection=read('NativeYouTubeAccountCollections.kt');
 assert.match(activity,/items\.mapIndexedNotNull/);
 assert.match(activity,/entries\.indexOfFirst\{it\.first==index\}/);
 assert.match(activity,/videoQueue=entries\.map\{it\.second\}/);
 assert.match(search,/onPlayQueue\(channelResults\.toList\(\),index,false\)/);
 assert.match(collection,/onPlayQueue\(results\.toList\(\),index,true\)/);
});

test('queue closes across private session changes and rejects outdated callbacks',()=>{
 const activity=read('NativePrototypeActivity.kt');
 assert.match(activity,/if\(expectedSerial!=videoPlaybackSerial\)return/);
 assert.match(activity,/if\(videoQueuePrivate && \(videoQueueSession!=account\.sessionGeneration \|\| !account\.authenticated\)\)\{closeVideo\(\);return\}/);
 assert.match(activity,/fun closeVideo\(\)\{videoPlaybackSerial\+\+;playingMediaItem=null;videoQueue=emptyList\(\)/);
 assert.match(activity,/key\(playerSerial,activeVideo\.originalUrl\)/);
 assert.match(activity,/moveVideoQueue\(1,playerSerial\)/);
});

test('automatic continuation requires real playback and an official ended state',()=>{
 const player=read('NativeYouTubePlayer.kt');
 assert.match(player,/if\(state\.playing && !yielded && !openingExternal\)queuePlayed=true/);
 assert.match(player,/json\.optInt\("state",-1\)==0 &&\s*queuePlayed && !queueAdvanced && !yielded && !openingExternal && onNextVideo!=null/);
 assert.match(player,/queueAdvanced=true\s*savePosition\(\)\s*onNextVideo\(\)/);
 assert.match(player,/savedPosition!=null && !autoStart/);
});

test('buffering retains audio ownership and yielded iframe cannot reclaim or resume',()=>{
 const player=read('NativeYouTubePlayer.kt');
 const block=player.split('val iframeState = json.optInt("state", -1)')[1].split('if(state.ready && state.error==0')[0];
 assert.match(block,/if \(state\.playing \|\| iframeState == 3\)/);
 assert.match(block,/if \(yielded \|\| openingExternal\) \{\s*view\?\.evaluateJavascript\("if\(window\.ready && window\.yt\)\{yt\.pauseVideo\(\);\}"/);
 assert.match(block,/else if \(iframeState == 0 \|\| iframeState == 2 \|\| state\.error != 0\) \{[\s\S]*?arbiter\.release\(videoLease\)/);
 assert.doesNotMatch(block,/!state\.playing && wasPlaying/);
});

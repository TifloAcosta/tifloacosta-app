import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');
test('podcasts follow the iOS section order while retaining Android operations',()=>{
 const s=read('NativeMediaAndDownloads.kt');
 const order=['search','player','continue','downloads','continuous','editorial','subscriptions','subscriptionUpdates','settings','platforms'];
 const offsets=order.map(k=>s.indexOf('item(key="'+k+'")'));
 assert.ok(offsets.every((o,i)=>o>=0&&(i===0||o>offsets[i-1])));
 for(const operation of ['importOPML.launch','exportOPML.launch','library.moveSubscription','library.removeQueued','library.removeHistory','library.addMarker','loadPodcastTranscript','downloadEpisode','NativeStreamPlaybackService.setPodcastSleep','NativeStreamPlaybackService.selectPodcastSpeed']) assert.ok(s.includes(operation),operation);
 assert.match(s,/NativeStreamPlaybackService.forgetPodcastPosition/);
 assert.match(s,/contentDescription = nav\("position"\)/);
 assert.match(s,/CustomAccessibilityAction\(nav\("share"\)\)/);
 assert.match(s,/distinctBy \{ it.url \}/);
});
test('continuous playback never adds to or replaces the manual queue',()=>{
 const p=read('NativePodcastNavigation.kt'),s=read('NativeStreamPlaybackService.kt');
 assert.match(p,/drop\(index \+ 1\)/);
 assert.match(p,/distinctBy \{ it.url \}.take\(100\)/);
 assert.match(s,/if\(podcast && !podcastQueue && podcastContinuous\(context\)\)/);
 assert.match(s,/request.token == intent.getStringExtra\("podcastCollectionToken"\)/);
 assert.match(s,/if\(playingPodcastQueue\)\s+runCatching \{ podcastLibrary.completeQueued\(finishedUrl\) \}/);
 assert.match(s,/else if\(podcastContinuous\(this\)\) podcastUpcoming.firstOrNull\(\)/);
 assert.doesNotMatch(s,/podcastLibrary.enqueue\(/);
 assert.match(s,/private fun stop\(\) \{\s+podcastUpcoming = emptyList\(\)/);
 assert.match(s,/getBoolean\(PODCAST_CONTINUOUS_KEY,false\)/);
});

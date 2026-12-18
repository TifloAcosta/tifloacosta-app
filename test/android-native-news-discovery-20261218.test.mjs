import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const root=new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/',import.meta.url);
const read=name=>readFileSync(new URL(name,root),'utf8');
const helper=read('NativeNewsFeedDiscovery.kt');
const store=read('NativePersonalNewsStore.kt');
const screen=read('NativePersonalNewsScreen.kt');
test('native feed discovery examines advertised and visible URLs and only follows a same-site RSS directory once',()=>{
 assert.match(helper,/Jsoup.parse\(html\)/);
 assert.match(helper,/document.select\("link\[href\]"\)/);
 assert.match(helper,/document.select\("a\[href\]/);
 assert.match(helper,/advertised.values \+ visible.values.sortedBy/);
 assert.match(store,/enqueue\(nativeNewsDiscoveredLinks\(response.body, response.url\), 1\)/);
 assert.match(store,/depth > 0 && link.directory && sameNewsSite\(document.url, response.url\)/);
 assert.match(store,/depth - 1/);
 assert.match(store,/found.putIfAbsent\(value.first.url, value\)/);
 assert.match(store,/if \(found.isEmpty\(\) && !limitReached\)/);
});
test('all discovery requests share finite time, byte and request budgets and public redirect guards',()=>{
 assert.match(helper,/requestLimit: Int = 32/);
 assert.match(helper,/byteLimit: Long = 16_000_000/);
 assert.match(helper,/durationMillis: Long = 50_000/);
 assert.match(store,/discovery.beginRequest\(\)\s+checkPublicNewsDestination\(url\)/);
 assert.match(store,/discovery\?\.received\(size\)/);
 assert.match(store,/fetchNewsDocument\(link.uri, budget\)/);
 assert.match(store,/scheduled.size >= 64/);
 assert.match(store,/catch \(e: kotlinx.coroutines.CancellationException\) \{ throw e \}/);
});
test('partial results and errors are distinguished and multiple sources still require explicit choice',()=>{
 assert.match(screen,/if\(candidates.size>1 \|\| result.incomplete\)/);
 assert.match(screen,/pendingDiscoveryPartial=result.incomplete/);
 assert.match(screen,/NativeNewsDiscoveryFailure.NO_COMPATIBLE -> 6/);
 assert.match(screen,/NativeNewsDiscoveryFailure.RESTRICTED -> 7/);
 assert.match(screen,/NativeNewsDiscoveryFailure.UNREACHABLE -> 8/);
 assert.match(screen,/NativeNewsDiscoveryFailure.INCOMPLETE -> 9/);
 assert.match(screen,/pendingFeeds.forEach \{ candidate ->/);
 assert.match(screen,/saveFeed\(candidate,group\)/);
});

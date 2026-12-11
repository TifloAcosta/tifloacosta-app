import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');

test('personal feed alerts use explicit local opt-in, baseline, generation and bounded deduplication',()=>{
 const s=read('NativeNews.swift');
 assert.match(s,/guard try await center\.requestAuthorization/);
 assert.match(s,/Record\(generation: UUID\(\)\.uuidString, seen: nil\)/);
 assert.match(s,/record\.seen == nil \? \[\] : current\.filter/);
 assert.match(s,/records\[id\]\?\.generation == expected/);
 assert.match(s,/prefix\(4000\)/);
 assert.match(s,/sources\(\)\.contains\(where: \{ \$0\.url == source\.url \}\)/);
 assert.match(s,/if !removed\.isEmpty \{ alerts\.remove/);
 assert.match(s,/Toggle\(NativePersonalNewsAlerts\.copy\(3\)/);
 assert.match(s,/await alerts\.observe\(source, expected: generation\)/);
});
test('background fetch is registered with a bounded rotation, no push backend',()=>{
 const s=read('NativeNews.swift'), app=read('TifloAcostaNativeApp.swift'), plist=read('Info.plist');
 assert.match(app,/NativePersonalNewsAlerts\.shared\.register\(\)/);
 assert.ok(plist.includes('$(PRODUCT_BUNDLE_IDENTIFIER).personal-news-refresh'));
 assert.match(s,/BGAppRefreshTaskRequest\(identifier: id\)/);
 assert.match(s,/earliestBeginDate = Date\(timeIntervalSinceNow: 6 \* 60 \* 60\)/);
 assert.match(s,/ordered\.prefix\(3\)/);
 assert.match(s,/refresh\.expirationHandler = \{ work\.cancel\(\) \}/);
 assert.match(read('NativeOwnUpdatesNotifications.swift'),/request\.identifier\.hasPrefix\("tiflo-personal-news-"\)/);
});

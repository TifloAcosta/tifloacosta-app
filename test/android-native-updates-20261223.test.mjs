import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');

test('Novedades is one native destination and only selects three dated own content entries',()=>{
 const app=read('NativePrototypeActivity.kt'), secondary=read('NativeSecondaryScreens.kt'), logic=read('NativeUpdatesLogic.kt');
 assert.match(app,/if \(section == NativeDestinations.NEW_CONTENT\) \{[\s\S]*?SaveableStateProvider\("updates"\)/);
 assert.match(app,/NativeUpdatesScreen\(language, loaded, loading/);
 assert.doesNotMatch(secondary,/NativeDestinations.NEW_CONTENT/);
 assert.match(logic,/catalog.resources/);
 assert.match(logic,/catalog.videos/);
 assert.doesNotMatch(logic,/catalog.news/);
 assert.match(logic,/it.isNew/);
 assert.match(logic,/\.take\(3\)/);
 assert.match(logic,/compareByDescending<NativeUpdateEntry> \{ it.published \}/);
 assert.match(logic,/MediaLogic::youTubeVideoId/);
});

test('updates reuse existing document actions, the native reader, native player and system share/picker',()=>{
 const screen=read('NativeUpdatesScreen.kt'), resource=read('NativeResourcesScreen.kt');
 assert.match(screen,/NativeResourceDocumentOps.saveReader/);
 assert.match(screen,/NativeResourceDocumentOps.writeOriginal/);
 assert.match(screen,/NativeResourceShare.share/);
 assert.match(screen,/ActivityResultContracts.CreateDocument\("text\/html"\)/);
 assert.match(screen,/initialResourceId=selectedResourceId/);
 assert.match(resource,/if\(returnPage=="external"\) onBack\(\)/);
 assert.match(resource,/initialReadStarted/);
 assert.match(screen,/onOpenVideo\(entry.item,entry.videoUrl\)/);
 assert.match(screen,/Intent.ACTION_SEND/);
 assert.match(screen,/customActions=contextualActions/);
 assert.match(screen,/liveRegion=LiveRegionMode.Polite/);
 assert.match(screen,/load.lastUpdatedMillis/);
 assert.match(screen,/onRefresh\(\)/);
});

test('all additional updates labels have six languages',()=>{
 for(const line of read('NativeUpdatesText.kt').split('\n').filter(l=>l.includes('to listOf('))) {
  assert.equal((line.match(/"[^"]*"/g)||[]).length,7,line);
 }
});

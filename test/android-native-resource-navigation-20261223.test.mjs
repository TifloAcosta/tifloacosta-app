import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');

test('resources have one native destination with independent reading activity',()=>{
 const app=read('NativePrototypeActivity.kt'), screen=read('NativeResourcesScreen.kt'), store=read('NativeEditorialNewsReadingStore.kt');
 assert.match(app,/SaveableStateProvider\("resources"\)/);
 assert.match(app,/NativeResourcesScreen\(language, resources, loading, loaded.status, loaded.lastUpdatedMillis/);
 assert.doesNotMatch(app,/resourceQuery|resourcePath|removeOfflineItem/);
 assert.match(store,/"resource" -> "native-resource-reading-activity-v1"/);
 assert.match(screen,/NativeEditorialNewsReadingStore\(context.applicationContext,"resource"\)/);
 assert.match(screen,/activity.opened\(entry\)/);
 assert.match(screen,/customActions=actions/);
 assert.match(screen,/activity.clearHistory\(\)/);
});

test('resource actions use bounded original bytes and system document picker',()=>{
 const s=read('NativeResourcesScreen.kt'), viewer=read('NativeOfflineResourceScreen.kt'), ops=read('NativeResourceDocumentOps.kt');
 assert.match(s,/ActivityResultContracts.CreateDocument\("text\/html"\)/);
 assert.match(s,/cache.documentBytes\(entry.readerUrl\)/);
 assert.match(ops,/store.importBytes\(entry.title,"html",bytes\)/);
 assert.match(ops,/file.readBytes\(\).contentEquals\(bytes\)/);
 assert.match(s,/NativeResourceDocumentOps.saveReader/);
 assert.match(s,/NativeResourceDocumentOps.writeOriginal/);
 assert.match(s,/NativeResourceShare.share\(context,entry,language\)/);
 assert.match(s,/activity.opened\(entry\)/);
 assert.match(s,/NativeOfflineResourceScreen\(entry,html,language/);
 assert.match(viewer,/settings.javaScriptEnabled = false/);
 assert.match(viewer,/settings.blockNetworkLoads = true/);
 assert.match(s,/job\?\.cancel\(\)/);
});

test('all resource-specific labels have six translations',()=>{
 const strings=read('NativeResourceText.kt');
 for(const line of strings.split('\n').filter(l=>l.includes('to listOf('))) {
  assert.equal((line.match(/"[^"]*"/g)||[]).length,7,line);
 }
});

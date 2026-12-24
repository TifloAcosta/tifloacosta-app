import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');

test('managed downloads route preserves sounds and public download manager',()=>{
 const app=read('NativePrototypeActivity.kt'), screen=read('NativeDownloadsScreen.kt'), secondary=read('NativeSecondaryScreens.kt');
 assert.match(app,/if \(section == NativeDestinations.DOWNLOADS\) \{[\s\S]*?NativeDownloadsScreen\(language, initialSharedText/);
 assert.doesNotMatch(secondary,/NativeDestinations.DOWNLOADS ->/);
 assert.match(screen,/NativeSoundSearchScreen\(/);
 assert.match(screen,/DownloadManager.ACTION_VIEW_DOWNLOADS/);
 assert.match(screen,/setDestinationInExternalPublicDir\(Environment.DIRECTORY_DOWNLOADS/);
 assert.match(screen,/NativeReaderStore\(context.applicationContext\).import\(store.uri\(entry\)\)/);
 assert.match(screen,/customActions=actions/);
 assert.match(screen,/liveRegion=LiveRegionMode.Polite/);
});

test('direct transfer is bounded, validates redirects and isolates copies',()=>{
 const transfer=read('NativeLinkDownloads.kt'), screen=read('NativeDownloadsScreen.kt');
 assert.match(transfer,/100L \* 1024 \* 1024/);
 assert.match(transfer,/if\(total>NativeLinkLogic.LIMIT\)/);
 assert.match(transfer,/instanceFollowRedirects=false/);
 assert.match(transfer,/checkPublicNewsDestination\(uri\)/);
 assert.match(transfer,/part.renameTo\(destination\)/);
 assert.match(transfer,/if\(!saved\) \{ part.delete\(\); dir.delete\(\) \}/);
 assert.match(transfer,/File\(context.filesDir,"link-downloads"\)/);
 assert.match(screen,/FLAG_GRANT_READ_URI_PERMISSION/);
 assert.match(screen,/deleteWarning/);
 assert.match(screen,/confirmation\?\.let \{ confirm/);
 assert.match(screen,/analyzerPrivacy/);
 const paths=readFileSync(new URL('../android-native-prototype/app/src/main/res/xml/reader_share_paths.xml',import.meta.url),'utf8');
 assert.match(paths,/<files-path name="link-downloads" path="link-downloads\/" \/>/);
});

test('all managed download labels include six languages and referenced keys',()=>{
 const labels=read('NativeManagedDownloadText.kt'), screen=read('NativeDownloadsScreen.kt');
 for(const line of labels.split('\n').filter(l=>l.includes('to listOf('))) {
  assert.equal((line.match(/"[^"]*"/g)||[]).length,7,line);
 }
 for(const match of screen.matchAll(/\bt\("([^"]+)"\)/g)) assert.ok(labels.includes('"'+match[1]+'" to listOf('),match[1]);
});

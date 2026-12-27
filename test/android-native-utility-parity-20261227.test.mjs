import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');

test('downloads uses matching entry label, HTTPS keyboard and bounded library instructions',()=>{
 const app=read('NativePrototypeActivity.kt'), s=read('NativeDownloadsScreen.kt');
 assert.match(app,/NativeHomeDestinationRow\(NativeManagedDownloadText.get\(language, "fromLink"\)\)/);
 assert.match(s,/Text\(t\("instructions"\)\)/);
 assert.match(s,/KeyboardOptions\([\s\S]*?keyboardType=KeyboardType.Uri[\s\S]*?imeAction=ImeAction.Go/);
 assert.match(s,/KeyboardActions\(onGo=\{ if\(!busy && url.isNotBlank\(\)\) analyze\(\) \}\)/);
 assert.match(s,/Text\(t\("copyExplanation"\)\)/);
 assert.match(s,/val downloadListState=rememberLazyListState\(\)/);
 assert.match(s,/state=downloadListState/);
 assert.match(s,/onClick=\{ if\(supported\(entry\)\) import\(entry\) else menu=entry \}/);
 assert.match(s,/onLongClick=\{menu=entry\}/);
});
test('download library is alphabetical, retains explicit destructive confirmation and reports exact outcome',()=>{
 const s=read('NativeDownloadsScreen.kt'), logic=read('NativeLinkDownloads.kt');
 assert.match(s,/NativeLinkLogic.sortedDownloads\(store.list\(\),language\)/);
 assert.match(logic,/collator.compare\(a.file.name,b.file.name\)/);
 assert.match(s,/t\("deleteSucceededCount"\).*list.size-failed/);
 assert.match(s,/t\("deleteFailedCount"\).*failed/);
 assert.match(s,/deleting.size/);
 assert.match(s,/t\("deleteWarning"\)/);
 assert.match(s,/confirmButton=\{TextButton\(onClick=\{remove\(deleting\)\}\)/);
});
test('shared link has separate transient entry state and does not replace the ordinary draft',()=>{
 const app=read('NativePrototypeActivity.kt');
 assert.match(app,/if \(section == NativeDestinations.DOWNLOADS && inboxActionSection == NativeDestinations.DOWNLOADS\)/);
 assert.match(app,/newsScreenState.removeState\("shared-downloads"\)/);
 assert.match(app,/initialSharedText = ""/);
 assert.match(app,/SaveableStateProvider\(if \(sharedDownload\) "shared-downloads" else "downloads"\)/);
 assert.match(app,/NativeDownloadsScreen\(language, initialSharedText.takeIf \{ sharedDownload \}.orEmpty\(\)/);
 assert.match(app,/onDownload = \{ url ->[\s\S]*?newsScreenState.removeState\("shared-downloads"\)[\s\S]*?initialSharedText = url/);
});
test('updates use external video as default like iOS, retain the native player as an explicit action and report favorite outcome',()=>{
 const s=read('NativeUpdatesScreen.kt'), app=read('NativePrototypeActivity.kt');
 assert.match(s,/if\(entry.kind=="resource"\) selectedResourceId=entry.item.id\s*else youtube\(entry\)/);
 assert.match(s,/add\(r\("video"\) to \{ onOpenVideo\(entry.item,entry.videoUrl\) \}\)/);
 assert.match(s,/favorites.setFavorite\(entry.kind,entry.item.id,active\)/);
 assert.match(s,/NativeFavoritesText.get\(language,[\s\S]*?"added" else "removed"/);
 assert.match(s,/refreshed && load.lastUpdatedMillis!=null/);
 assert.match(app,/NativeUpdatesScreen\(language, loaded, loading,\s*onRefresh = \{ loading = true; catalogRefresh\+\+ \}/);
});
test('favorites expose an explicit open action and preserve legacy persisted references',()=>{
 const s=read('NativeFavoritesScreen.kt');
 assert.match(s,/add\(CustomAccessibilityAction\(t\("open"\)\) \{ open\(entry\); true \}\)/);
 assert.match(s,/TextButton\(onClick=\{menuKey="";open\(entry\)\}\) \{ Text\(t\("open"\)\) \}/);
 assert.match(s,/store.setFavorite\(entry.kind,entry.item.id,false\)/);
 assert.match(s,/if\(readError\)/);
});

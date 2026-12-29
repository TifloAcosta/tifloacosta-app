import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');
test('editorial news uses real catalogue data and a native article destination',()=>{
 const activity=read('NativePrototypeActivity.kt'), catalog=read('Catalog.kt'), screen=read('NativeEditorialNewsScreen.kt');
 assert.match(activity,/newsScreenState.SaveableStateProvider\("editorial-news"\)/);
 assert.match(activity,/NativePersonalNewsScreen\(language\)/);
 for(const field of ['body','sourceName','publishedAt']) assert.ok(catalog.includes(field+' = o.optString("'+field+'")'));
 assert.match(screen,/NativeEditorialNewsLogic.body/);
 assert.match(screen,/t\("summaryOnly"\)/);
 assert.match(screen,/ReaderCompactChoice\(t\("newsLanguage"\)/);
 assert.match(screen,/ReaderCompactChoice\(t\("source"\)/);
 assert.match(screen,/customActions=actions/);
 assert.match(screen,/Intent.ACTION_SEND/);
 assert.match(screen,/NativeReaderStore/);
 assert.match(screen,/NativeReaderTranslation.translate/);
 assert.match(screen,/NativeEditorialNewsLogic.linkedVideos/);
});
test('reading activity is private, bounded, and records only explicit opens',()=>{
 const store=read('NativeEditorialNewsReadingStore.kt'), screen=read('NativeEditorialNewsScreen.kt');
 assert.match(store,/Context.MODE_PRIVATE/);
 assert.match(store,/LIMIT = 200/);
 assert.match(store,/fun clearHistory\(\).*write\(HISTORY,emptyList\(\)\)/);
 assert.match(screen,/fun openArticle[\s\S]*?store.opened\(entry\)/);
 assert.match(screen,/historyConfirm/);
 assert.doesNotMatch(store,/put\("body"/);
});
test('cinema filters use shared selection semantics without assigning the selected film',()=>{
 const cinema=read('NativeCinemaScreen.kt'), choice=read('NativeReaderSettings.kt');
 assert.match(cinema,/ReaderCompactChoice\(t\("genre"\), genreOptions\.map/);
 assert.match(cinema,/ReaderCompactChoice\(t\("contentKind"\), categories\.map/);
 assert.match(choice,/semantics \{ this\.selected = index == current \}/);
 assert.match(choice,/stateDescription=choices\[current\]/);
 assert.match(choice,/setProgress \{ requested -> when/);
});

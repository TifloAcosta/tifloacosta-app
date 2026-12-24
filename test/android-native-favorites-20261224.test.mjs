import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');

test('favorites are a dedicated native destination reusing full details and playback',()=>{
 const activity=read('NativePrototypeActivity.kt'), screen=read('NativeFavoritesScreen.kt'), news=read('NativeEditorialNewsScreen.kt');
 assert.match(activity,/if \(section == NativeDestinations.FAVORITES\) \{[\s\S]*?SaveableStateProvider\("favorites"\)[\s\S]*?NativeFavoritesScreen\(/);
 assert.doesNotMatch(read('NativeSecondaryScreens.kt'),/NativeDestinations.FAVORITES ->/);
 assert.match(screen,/NativeResourcesScreen\([\s\S]*?initialResourceId=selectedId/);
 assert.match(screen,/NativeEditorialNewsScreen\([\s\S]*?initialNewsId=selectedId/);
 assert.match(screen,/onOpenVideo\(entry.item,video\)/);
 assert.match(news,/initialNewsId[\s\S]*?returnPage by rememberSaveable.*"external"/);
 assert.match(news,/if\(returnPage=="external"\) onBack\(\)/);
 assert.match(screen,/customActions=actions/);
 assert.match(screen,/rememberLazyListState\(/);
 assert.match(screen,/liveRegion=LiveRegionMode.Polite/);
});

test('legacy references persist across catalogue refresh and global actions stay separate from YouTube saves',()=>{
 const store=read('NativeSecondaryScreens.kt'), logic=read('NativeFavoritesLogic.kt'), screen=read('NativeFavoritesScreen.kt'), row=read('NativeYouTubeListRow.kt'), activity=read('NativePrototypeActivity.kt');
 assert.match(store,/getSharedPreferences\("native-content-favorites-v1"/);
 assert.match(store,/private val key = "favorites"/);
 assert.match(store,/private val lock=Any\(\)/);
 assert.match(store,/NativeFavoritePayload.set\(raw,kind,id,active\)/);
 assert.match(logic,/if\(exists==active\) return raw/);
 assert.match(logic,/wanted.size-entries.size/);
 assert.match(logic,/collator.compare\(a.item.title,b.item.title\)/);
 assert.match(screen,/store.setFavorite\(entry.kind,entry.item.id,false\)/);
 assert.match(screen,/selection.missingCount>0/);
 assert.match(row,/favoriteLabel: String\? = null/);
 assert.match(row,/onFavorite: \(\(\) -> Boolean\)\? = null/);
 assert.match(row,/add\("content-favorite" to favoriteLabel\)/);
 assert.match(row,/add\("local-save"/);
 assert.match(activity,/"editorial" -> \{[\s\S]*?contentFavorites.setFavorite\("video",item.id/);
});

test('favorites copy includes six languages and all action keys',()=>{
 const labels=read('NativeFavoritesText.kt');
 for(const line of labels.split('\n').filter(l=>l.includes('to listOf('))) assert.equal((line.match(/"[^"]*"/g)||[]).length,7,line);
 for(const key of ['resource','news','video','empty','missing','remove','added','removed','youtube','error']) assert.ok(labels.includes('"'+key+'" to listOf('));
});

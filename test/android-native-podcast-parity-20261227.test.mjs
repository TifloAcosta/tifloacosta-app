import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const source=readFileSync(path+'NativeMediaAndDownloads.kt','utf8');
const lib=readFileSync(path+'NativePodcastLibrary.kt','utf8');
const service=readFileSync(path+'NativeStreamPlaybackService.kt','utf8');
test('directory search has keyboard submission, independent feed detail and separate lazy result rows',()=>{
 assert.match(source,/keyboardOptions = KeyboardOptions\([^\n]*imeAction = ImeAction.Search/);
 assert.match(source,/keyboardActions = KeyboardActions\(onSearch = \{ discover\(\) \}\)/);
 assert.match(source,/BackHandler\(enabled = discoveryFeed != null\) \{ discoveryFeed = null \}/);
 assert.match(source,/state = if \(discoveryFeed != null\) detailListState else mainListState/);
 assert.match(source,/items\(discoveryResults,/);
 assert.match(source,/items\(discoveryFeedEpisodes.take\(discoveryEpisodeLimit\),/);
});
test('all major episode lists use a shared accessible row and correct ordered collection',()=>{
 for(const name of ['discoveryFeedEpisodes','followedEpisodes','recentEpisodes','pendingEpisodes','episodes'])assert.match(source,new RegExp('PodcastEpisodeActionRow\\(episode, '+name));
 assert.match(source,/fun PodcastEpisodeActionRow\(/);
 assert.match(source,/combinedClickable\(/);
 assert.match(source,/CustomAccessibilityAction\(title\) \{ action\(\); true \}/);
 assert.match(source,/episodeActions\(menu.episode, menu.collection, history = menu.history\)/);
});
test('favorite identity and metadata are committed together; no intermediate toggle',()=>{
 const body=lib.slice(lib.indexOf('fun toggleFavoriteEpisode('),lib.indexOf('fun toggleFavorite(url'));
 assert.match(body,/synchronized\(favoriteLock\)/);
 assert.match(body,/putStringSet\("favorites", next\)[\s\S]*?putString\("favorite-episodes", payload.toString\(\)\).commit\(\)/);
 assert.doesNotMatch(body,/toggleFavorite\(url\)/);
});
test('podcast slider announces preview and sends only the final seek tied to the episode',()=>{
 assert.match(source,/val shownPosition = if \(seekingPodcast\) podcastSeekPreview else position/);
 assert.match(source,/onValueChangeFinished = \{/);
 assert.match(source,/seekPodcastMarker\(context, current.url, podcastSeekPreview.toInt\(\)\)/);
 assert.match(service,/if \(state.value.podcast && state.value.url == url\)/);
 assert.match(service,/PODCAST_MARKER ->/);
});

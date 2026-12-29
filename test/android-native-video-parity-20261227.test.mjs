import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read = name => readFileSync(path+name,'utf8');
const search=read('NativeYouTubeSearch.kt'), activity=read('NativePrototypeActivity.kt'), player=read('NativeYouTubePlayer.kt');
test('search visit survives opening a video, with an independent channel and results scroll state',()=>{
  assert.match(activity,/val videoSearchVisit = remember\(section, videoPage,/);
  assert.match(activity,/visit = videoSearchVisit/);
  assert.match(search,/class NativeYouTubeSearchVisit/);
  assert.match(search,/val rootListState = LazyListState\(\)/);
  assert.match(search,/state = visit.rootListState/);
  assert.match(search,/state = channelListState/);
  assert.doesNotMatch(search,/LazyColumn\(modifier = Modifier.heightIn/);
});
test('all result types, field first, search keyboard, stable pagination and explicit retry',()=>{
  assert.match(search,/val filter = mutableStateOf\("all"\)/);
  assert.match(search,/listOf\("all", "video", "channel", "playlist", "short", "live", "captions", "upcoming"\)/);
  assert.match(search,/keyboardActions = KeyboardActions\(onSearch = \{ search\(false\) \}\)/);
  assert.ok(search.indexOf('OutlinedTextField(input,')<search.indexOf('ReaderCompactChoice('));
  assert.match(search,/val requestFilter = if \(more\) lastFilter else filter/);
  assert.match(search,/search\(failedMore\)/);
  assert.match(search,/appendQueryParameter\("search_query", input.trim\(\)\)/);
});
test('player has stacked primary controls, correct time preview and local watch later action',()=>{
  assert.match(player,/Button\(enabled = enabled \|\| \(state.playing && restartPending!=null && state.ready && state.error==0 && !openingExternal\),\s*onClick = \{ playPause\(\) \}, modifier = Modifier.fillMaxWidth\(\)\)/);
  assert.match(player,/val displayedSeconds = if \(seeking\)/);
  assert.match(player,/stateDescription = timeText\(displayedSeconds\)/);
  assert.match(player,/localLibrary.toggle\(videoId, item.title\)/);
  assert.match(player,/localVideoCopy\(uiLanguage, if \(localLibrary.contains\(videoId\)\) 2 else 1\)/);
});

test('video lists and channel updates preserve session-bound visits when the player opens',()=>{
  const updates=read('NativeYouTubeChannelUpdates.kt');
  assert.match(activity,/val videoUpdatesVisit = remember\(section, channelUpdatesOpen, localChannelUpdates,/);
  assert.match(activity,/if \(localChannelUpdates\) 0L else account.sessionGeneration/);
  assert.match(activity,/visit=videoUpdatesVisit/);
  for(const name of ['savedVideoListState','resumeVideoListState','editorialVideoListState'])assert.match(activity,new RegExp('state = '+name));
  assert.match(updates,/var collected by visit.collected/);
  assert.match(updates,/state=visit.listState/);
  assert.match(updates,/account.sessionGeneration==session/);
});

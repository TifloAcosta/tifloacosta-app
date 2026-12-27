import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const source=readFileSync(path+'NativeCinemaScreen.kt','utf8');
const transport=readFileSync(path+'NativeStreamTransport.kt','utf8');
const service=readFileSync(path+'NativeStreamPlaybackService.kt','utf8');
test('all cinema players share the same labeled controls, error and position, without duplicate jump buttons',()=>{
  assert.match(transport,/cinemaPlaybackError\(language, stream\)/);
  assert.match(transport,/if \(stream.cinema && !stream.preparing && !stream.failed\)/);
  assert.match(transport,/onValueChange = \{ preview = it \}/);
  assert.match(transport,/onValueChangeFinished = \{[\s\S]*?seekCinema\(context, stream.cinemaSession, it.toInt\(\)\)/);
  assert.match(transport,/jumpCinema\(context, stream.cinemaSession, false\)/);
  assert.match(transport,/jumpCinema\(context, stream.cinemaSession, true\)/);
  assert.doesNotMatch(source,/Text\(t\("(rewind|forward)"\)\)/);
});
test('cinema commands are bound to the displayed playback session and serialized',()=>{
  assert.match(service,/val cinemaSession: String = ""/);
  assert.match(service,/cinemaSession=java.util.UUID.randomUUID\(\).toString\(\)/);
  assert.match(service,/CINEMA_SEEK -> if \(matchesCinemaSession\(intent\)\)/);
  assert.match(service,/CINEMA_JUMP -> if \(matchesCinemaSession\(intent\)\)/);
  assert.match(service,/state.value.cinemaSession == intent.getStringExtra\("cinemaSession"\)/);
  assert.match(service,/cinemaSeekQueue.request\(target\)/);
  assert.match(service,/candidate.setOnSeekCompleteListener[\s\S]*?cinemaSeekQueue.complete\(\)/);
  assert.match(service,/if \(prepared && cinemaSeekQueue.target == null\)/);
  assert.match(service,/cinemaSeekQueue.reset\(\)/);
});
test('returning from account search or external search retains the in-memory results and list position',()=>{
  assert.match(source,/if \(page == "globalSearch" \|\| page == "searchAccount"\)/);
  assert.match(source,/accountSearchOpen = page == "searchAccount"/);
  const index=source.slice(source.indexOf('private fun NativeCinemaIndexScreen('),source.indexOf('private fun audiocinematecaParts('));
  assert.match(index,/val listState = rememberLazyListState\(\)/);
  assert.match(index,/if \(accountSearchOpen\) \{[\s\S]*?NativeAudiocinematecaScreen\(language, initialQuery = query, initialCategory = searchKind/);
  assert.match(index,/LazyColumn\([\s\S]*?state = listState/);
  assert.match(index,/OutlinedTextField\(query,[\s\S]*?keyboardActions = KeyboardActions\(onSearch = \{ search\(false\) \}\)/);
  assert.ok(index.indexOf('OutlinedTextField(query,')<index.indexOf('t("adLanguage") + ": " + t(searchLanguage)'));
});
test('playable provider parts can be favorited without storing or trusting a media URL',()=>{
  const saved=readFileSync(path+'NativeCinemaSaved.kt','utf8');
  assert.match(saved,/fun togglePart\(context: Context, source: String, title: String, reference: String\)/);
  assert.match(saved,/NativeAudiocinemateca.mediaUrl\(reference\) == reference/);
  assert.match(saved,/val id = key\(reference\)/);
  assert.match(saved,/NativeCinemaSavedEntry\(id, source, title.take\(250\), 0, 0, System.currentTimeMillis\(\)\)/);
  for(const provider of ['provider.id','source.id','"audiocinemateca"']) assert.ok(source.includes('NativeCinemaSaved.togglePart(context, '+provider));
  assert.match(source,/if \(entry.source in providers\) listOf\(entry.source\) else providers/);
  assert.match(source,/findSavedPart\(entry.key, parts\)/);
  assert.match(source,/if \(entry.source == "audiocinemateca"\) accountKey = entry.key/);
});
test('personal favorites are included without copying, migrating or deleting local files',()=>{
    const favorites=source.slice(source.indexOf('private fun NativeCinemaSavedScreen('));
    assert.match(favorites,/\.filter \{ it.favorite && NativeCinemaPersonal.file\(context, it\) != null \}/);
    assert.match(favorites,/items\(personalEntries, key = \{ "personal:" \+ it.id \}\)/);
    assert.match(favorites,/NativeStreamPlaybackService.startPersonalCinema\(context, row.id\)/);
    assert.match(favorites,/pendingPersonalRemoval\?\.let \{ row ->[\s\S]*?AlertDialog\([\s\S]*?confirmButton[\s\S]*?NativeCinemaPersonal.favorite\(context, row.id\)/);
    assert.doesNotMatch(favorites,/NativeCinemaPersonal.remove\(/);
});

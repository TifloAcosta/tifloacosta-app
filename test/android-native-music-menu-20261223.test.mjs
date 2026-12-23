import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/'+name, import.meta.url), 'utf8');
const screen=read('NativeMusicScreen.kt'), copy=read('NativeMusicMenu.kt');
test('music library exposes platforms, organization and settings as separate destinations',()=>{
    const root=screen.slice(screen.indexOf('if (musicPage == "library") {',screen.indexOf('Scaffold(bottomBar')),screen.indexOf('if (musicPage == "collection" && visible.isNotEmpty())'));
    for (const [label,page] of [[0,'platforms'],[1,'organize'],[2,'settings']]) assert.ok(root.includes(`NativeHomeDestinationRow(nativeMusicMenuText(language, ${label})) { musicPage = "${page}" }`));
    assert.match(root,/libraryModes = listOf\("all", "favorites", "recent"\)/);
    assert.match(root,/ReaderCompactChoice\(nativeMusicMenuText\(language, 8\)/);
    assert.match(root,/semantics \{ heading\(\) \}/);
    const platforms=screen.slice(screen.indexOf('"platforms" -> {',screen.indexOf('Scaffold(bottomBar')), screen.indexOf('"organize" -> {',screen.indexOf('Scaffold(bottomBar')));
    assert.match(platforms,/radioOpen = true/); assert.match(platforms,/listOf\("Jamendo", "Audius", "Internet Archive"\)/);
    assert.match(platforms,/onlineProvider = provider/);
    assert.doesNotMatch(root,/filesPicker|folderPicker|identifyMusic|onlineProvider/);
});
test('organization keeps original native importers, recognition and all collections',()=>{
    const block=screen.slice(screen.indexOf('"organize" -> {',screen.indexOf('Scaffold(bottomBar')),screen.indexOf('if (browsingMusic) {',screen.indexOf('Scaffold(bottomBar')));
    for(const action of ['filesPicker.launch(arrayOf("audio/*"))','folderPicker.launch(null)','identifyMusic(visible)','NativeShazam.available(context)','showShazam = true','creatingFolder = true','creatingList = true','openCollection(destination)','musicPage = "cloud"','t("cloudHelp")','showAcoustAccount = true','showMusicEq = true']) assert.ok(block.includes(action),action);
    assert.match(block,/listOf\("albums", "artists", "folders", "lists", "smart"\)/);
    assert.match(screen,/if \(musicPage == "collection" && visible.isNotEmpty\(\)\) item \{\s*OutlinedButton\(onClick = \{ identifyMusic\(visible\)/);
    assert.match(screen,/rememberLauncherForActivityResult\(ActivityResultContracts.OpenMultipleDocuments\(\)\)/);
    assert.match(screen,/rememberLauncherForActivityResult\(ActivityResultContracts.OpenDocumentTree\(\)\)/);
    assert.match(screen,/if \(showMusicEq\) NativeMusicEqDialog\(language, playback\)/);
});
test('back hierarchy retains the library filter and search and resets scroll for new destinations',()=>{
    assert.match(copy,/"cloud", "collection" -> "organize"/);
    assert.match(copy,/"platforms", "organize", "settings" -> "library"/);
    assert.match(screen,/if \(musicPage != "collection"\) \{\s*libraryMode = mode\s*libraryQuery = query/);
    assert.match(screen,/else if \(musicPage == "collection" && group != null\) group = null/);
    assert.match(screen,/mode = libraryMode; query = libraryQuery; group = null/);
    assert.match(screen,/val listState = key\(musicPage, mode, group\) \{ rememberLazyListState\(\) \}/);
    assert.match(screen,/BackHandler \{ back\(\) \}/);
    assert.match(screen,/musicPage = "library"; mode = "all"; group = null; query = ""\s*onSharedConsumed/);
});
test('one search action remains outside the virtualized list and opens an editable dialog',()=>{
    const bottom=screen.slice(screen.indexOf('Scaffold(bottomBar'),screen.indexOf('LazyColumn(Modifier.fillMaxSize().padding(padding)'));
    assert.match(bottom,/if \(browsingMusic\) Surface\(Modifier.navigationBarsPadding\(\)\)/);
    assert.match(bottom,/searchDraft = query; showLibrarySearch = true/);
    assert.match(screen,/if \(showLibrarySearch\) AlertDialog/);
    assert.match(screen,/query = searchDraft.trim\(\); showLibrarySearch = false/);
    assert.match(screen,/query = ""; scope.launch \{ listState.scrollToItem\(0\)/);
    assert.doesNotMatch(screen,/OutlinedTextField\(value = query/);
    // The pinned action does not change the original track index calculation.
    assert.match(screen,/firstTrack = listState.layoutInfo.totalItemsCount - visible.size/);
    assert.match(screen,/listState.scrollToItem\(firstTrack \+ index\)/);
    assert.match(screen,/NativeStreamPlaybackService.resumeMusic\(context,collectionKey,visible.map \{ it.id \}\)/);
    assert.match(screen,/NativeStreamPlaybackService.startMusic\(context, visible.map \{ it.id \}, index/);
});
test('all new copy has translations in all six languages',()=>{
    const rows=[...copy.matchAll(/listOf\(("[^\n]+")\)/g)].map(m=>m[1]);
    assert.equal(rows.length,10); // languages + nine strings
    for(const row of rows) assert.equal((row.match(/"[^\"]+"/g)||[]).length,6);
});

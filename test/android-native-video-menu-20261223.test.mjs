import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/' + name, import.meta.url), 'utf8');
const menu = read('NativeVideoMenu.kt');
const activity = read('NativePrototypeActivity.kt');
const search = read('NativeYouTubeSearch.kt');
test('video landing page separates exploration, channels and activity without loading content', () => {
    const body = menu.slice(menu.indexOf('internal fun NativeVideoMenu('));
    const headings = [...body.matchAll(/VideoMenuHeading\(nativeVideoMenuText\(language, (\d)\)\)/g)].map(m=>m[1]);
    assert.deepEqual(headings, ['0','1','2']);
    for (const page of ['search','editorial','subscriptions','localChannels','accountCollections','account']) {
        assert.equal(body.split(`onPage("${page}")`).length, 2);
    }
    for (const callback of ['onHistory','onSaved','onResume','onUpdates(true)','onUpdates(false)']) assert.ok(body.includes(callback));
    assert.equal((body.match(/NativeHomeDestinationRow\(/g)||[]).length,11);
    assert.doesNotMatch(body,/loadSubscriptions|Repository\.search|account\.authenticated|LaunchedEffect/);
    assert.match(menu,/semantics \{ heading\(\) \}/);
    assert.match(menu,/verticalScroll\(rememberScrollState\(\)\)/);
});
test('search, subscriptions and followed channels are distinct routes with no duplicate menu', () => {
    assert.match(activity,/videoPage in setOf\("search", "subscriptions", "localChannels", "accountCollections"\)/);
    assert.match(activity,/NativeYouTubeSearch\(english, account, onSignIn, onPlayQueue = ::startVideoQueue,\s*mode = videoPage, onBack = \{ videoPage = "menu" \}, onPlay = ::playVideo, visit = videoSearchVisit\)/);
    assert.match(activity,/NativeYouTubeAccountCollections\(account, language, english, onSignIn, ::playVideo,\s*::startVideoQueue, visit = accountCollectionsVisit\) \{ videoPage = "menu" \}/);
    assert.match(search,/if \(mode == "subscriptions"\) \{[\s\S]*?account\.loadSubscriptions\(more = true\)[\s\S]*?return@LazyColumn/);
    assert.match(search,/if \(mode == "localChannels"\) \{[\s\S]*?localChannels\.entries[\s\S]*?return@LazyColumn[\s\S]*?val baseKinds/);
    assert.doesNotMatch(search,/showAccountCollections|showLocalChannels/);
    assert.match(search,/TextButton\(onClick = onBack\)/);
    assert.match(search,/BackHandler\(enabled = viewedChannel != null\) \{ leaveChannel\(\) \}/);
});
test('both back actions return to the menu and global search opens public video search', () => {
    assert.equal((activity.match(/section == PrototypeNavigation\.VIDEOS && videoPage != "menu"/g)||[]).length,2);
    assert.match(activity,/onSearchYouTube = \{ videoPage = "search"; section = PrototypeNavigation\.VIDEOS \}/);
    assert.match(activity,/NativeHomeDestinationRow\(third\) \{ videoPage = "menu"; section = PrototypeNavigation\.VIDEOS; visibleCount = 10 \}/);
    assert.match(activity,/"editorial" -> \{[\s\S]*?videoCatalog\.take\(visibleCount\)[\s\S]*?startVideoQueue\(videoCatalog\.take\(visibleCount\),index,false\)/);
    assert.match(activity,/onSaved = \{ localVideosOpen = true \}, onResume = \{ resumeVideosOpen = true \}/);
    assert.match(activity,/onUpdates = \{ local -> localChannelUpdates = local; channelUpdatesOpen = true \}/);
    assert.match(activity,/account::signOut/);
});
test('all new menu labels cover six languages', () => {
    const block=menu.slice(menu.indexOf('return listOf('),menu.indexOf(')[key][index]'));
    const rows=[...block.matchAll(/listOf\(([^\n]+)\)/g)].map(m=>m[1]);
    assert.equal(rows.length,7);
    for(const row of rows) assert.equal((row.match(/"[^\"]+"/g)||[]).length,6);
});

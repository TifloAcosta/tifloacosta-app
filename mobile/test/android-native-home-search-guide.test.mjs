import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
const base = '../../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const source = name => readFile(new URL(base + name, import.meta.url), 'utf8');
const activity = await source('NativePrototypeActivity.kt');
const secondary = await source('NativeSecondaryScreens.kt');
const guide = await source('NativeUsageGuideScreen.kt');

test('home can search immediately, with a different value from the shared download input', () => {
    const home = activity.slice(activity.indexOf('if (section == PrototypeNavigation.HOME) {\n                Text('));
    assert.match(home, /OutlinedTextField\([\s\S]*?value = homeSearchText/);
    assert.match(home, /KeyboardActions\(onSearch = \{ submitHomeSearch\(\) \}\)/);
    assert.match(activity, /searchInitialText = term[\s\S]*?section = NativeDestinations.SEARCH/);
    assert.match(activity, /initialText = searchInitialText/);
    assert.match(activity, /onDownload = \{ url ->\s*newsScreenState\.removeState\("shared-downloads"\)\s*initialSharedText = url;/);
    assert.match(activity, /onSearch = \{ text -> searchInitialText = text/);
});
test('home guide is before the section list and both entries use the same accessible screen', () => {
    const home = activity.slice(activity.indexOf('if (section == PrototypeNavigation.HOME) {\n                Text('));
    assert.match(home, /NativeHomeDestinationRow\(NativeUsageGuideStrings.get\(language, "guide"\)\)[\s\S]*?section = NativeDestinations.GUIDE[\s\S]*?NativeHomeDestinationRow\(first\)/);
    assert.match(activity, /if \(section == NativeDestinations.GUIDE\) \{[\s\S]*?NativeUsageGuideScreen\(onBack =/);
    assert.match(secondary, /settingsDetails == "guide"\) \{[\s\S]*?NativeUsageGuideScreen\(onBack =/);
    assert.match(guide, /BackHandler\s*\{ goBack\(\) \}/);
    assert.match(guide, /TextButton\(onClick = ::goBack\)/);
});
test('global search results expose ordered groups rather than one mixed result list', () => {
    assert.match(secondary, /NativeHomeSearch.groups\(catalog, query, uiLanguage\)/);
    assert.match(secondary, /groups.forEach \{ group ->[\s\S]*?heading\(\)[\s\S]*?items\(group.items/);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/' + name, import.meta.url), 'utf8');
const cinema=read('NativeCinemaScreen.kt'), settings=read('NativeSecondaryScreens.kt');
const backup=read('NativeAppSettingsBackupScreen.kt'), codec=read('NativeAppSettingsSnapshot.kt');
const activity=read('NativePrototypeActivity.kt'), choice=read('NativeReaderSettings.kt');

test('discovery, global search and Audiocinemateca use the app-wide selector',()=>{
    assert.equal((cinema.match(/ReaderCompactChoice\(/g)||[]).length,6);
    assert.doesNotMatch(cinema,/discoveryMenu|languageMenu|kindMenu|filterMenu/);
    assert.match(cinema,/languages.indexOf\(discoveryLanguage\)[\s\S]*?discoveryLanguage = it/);
    assert.match(cinema,/searchLanguages.indexOf\(searchLanguage\)[\s\S]*?enabled = job == null[\s\S]*?searchLanguage = next\s*clearResults\(\)/);
    assert.match(cinema,/kinds.indexOf\(searchKind\)[\s\S]*?enabled = job == null[\s\S]*?searchKind = next\s*clearResults\(\)/);
    assert.match(cinema,/categories.indexOf\(category\)[\s\S]*?category = next; genre = ""/);
    assert.match(cinema,/audioLanguages.indexOf\(audioLanguage\)[\s\S]*?audioLanguage = next; genre = ""/);
    assert.match(cinema,/genreOptions.indexOf\(genre\)[\s\S]*?genre = next/);
    assert.match(choice,/val adjustable = LocalNativeAdjustableMenus.current/);
    assert.match(choice,/if \(!enabled\) return false/);
    assert.match(choice,/if \(!paged\) DropdownMenu\(expanded = expanded && enabled/);
});
test('settings backup has its own destination and preserves reader backups',()=>{
    assert.match(settings,/NativeReaderBackupScreen\(english, onRestored = \{\}, onBack = \{ settingsDetails = "" \}\)/);
    assert.match(settings,/settingsDetails == "appSettingsBackup"[\s\S]*?NativeAppSettingsBackupScreen\(onBack = \{ settingsDetails = "" \}\)/);
    assert.match(settings,/nativeAppBackupText\(uiLanguage, 0\)\) \{ onDetails\("appSettingsBackup"\) \}/);
});
test('general settings copy is bounded and scoped to the explicit allowlist',()=>{
    assert.equal((backup.match(/getSharedPreferences\(/g)||[]).length,1);
    assert.match(backup,/getSharedPreferences\("native-app-settings-v1"/);
    const restore=backup.slice(backup.indexOf('fun restore('), backup.indexOf('suspend fun read('));
    assert.deepEqual([...restore.matchAll(/\.put(?:String|Int|Boolean)\(([^,]+),/g)].map(m=>m[1]), [
        '"language"', '"theme"', 'NativeVisualPreferences.TEXT_SIZE','NativeVisualPreferences.LINE_SPACING',
        'NativeVisualPreferences.STRONG_TEXT','"enlarged"','"adjustable-menus"'
    ]);
    assert.doesNotMatch(restore,/\.clear\(|\.remove\(/);
    assert.match(restore,/\.commit\(\)/);
    assert.match(backup,/output.size\(\) \+ count <= NativeAppSettingsSnapshot.MAX_BYTES/);
    assert.match(codec,/require\(key in keys && key !in values\)/);
    assert.match(codec,/require\(values.keys == keys\)/);
    assert.match(backup,/pending = NativeAppSettingsBackup.read\(context, uri\)/);
    const confirm=backup.slice(backup.indexOf('pending?.let { snapshot'));
    assert.match(confirm,/confirmButton = \{ TextButton\(onClick = \{[\s\S]*?NativeAppSettingsBackup.restore\(context, snapshot\)/);
    assert.match(confirm,/dismissButton = \{ TextButton\(onClick = \{ pending = null \}\)/);
});
test('restored UI preferences propagate through the current activity listener',()=>{
    assert.match(activity,/if \(key == "language"\) selectedLanguage = prefs.getString/);
    assert.match(activity,/if \(key == "theme"\) selectedTheme = prefs.getString/);
    assert.match(activity,/key in NativeVisualPreferences.keys\) selectedVisual = NativeVisualPreferences.read\(prefs\)/);
    assert.match(activity,/if \(key == "adjustable-menus"\) adjustableMenus = prefs.getBoolean/);
    assert.match(activity,/LocalNativeAdjustableMenus provides adjustableMenus/);
});
test('restored private YouTube visits remain bounded to the active session',()=>{
    assert.match(activity,/val accountCollectionsVisit = remember\(section, videoPage, account.sessionGeneration, account.authenticated\)/);
    assert.match(activity,/visit = accountCollectionsVisit\) \{ videoPage = "menu" \}/);
    assert.match(activity,/val videoSearchVisit = remember\(section, videoPage, if \(videoPage == "subscriptions"\) account.sessionGeneration else 0L\)/);
    assert.match(activity,/visit = videoSearchVisit\)/);
    assert.doesNotMatch(activity,/val (?:accountCollectionsVisit|videoSearchVisit) = rememberSaveable/);
});

test('general settings backup labels are localized in all six languages',()=>{
    const rows=backup.slice(backup.indexOf('return listOf('),backup.indexOf(')[key][index]')).split('\n').filter(line=>line.includes('listOf("'));
    assert.equal(rows.length,13);
    for(const row of rows) assert.equal((row.match(/"[^"]*"/g)||[]).length,6);
});

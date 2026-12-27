import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const root = new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/', import.meta.url);
const read = name => readFileSync(new URL(name, root), 'utf8');
const activity = read('NativePrototypeActivity.kt');
const settings = read('NativeSecondaryScreens.kt');
const visual = read('NativeVisualPreferences.kt');
const hub = read('NativeSettingsHub.kt');

test('existing enlarged text is migrated and a downgrade retains enlargement', () => {
    assert.match(visual, /val legacy = if \(prefs.getBoolean\("enlarged", false\)\) 1 else 0/);
    assert.match(visual, /prefs.getInt\(TEXT_SIZE, legacy\)/);
    assert.match(visual, /\.putBoolean\("enlarged", textSize > 0\)/);
    assert.match(visual, /maxOf\(systemScale, \(systemScale \* multiplier\).coerceAtMost\(3.5f\)\)/);
    assert.match(visual, /listOf\(1f, 1.25f, 1.5f, 1.75f\)/);
});
test('all Material typography roles get the new line-height and weight preferences', () => {
    assert.match(activity, /nativeVisualTypography\(selectedVisual\)/);
    assert.match(activity, /selectedVisual = NativeVisualPreferences.read\(prefs\)/);
    assert.match(activity, /nativeVisualFontScale\(density.fontScale, selectedVisual.textSize\)/);
    const roles = ['display', 'headline', 'title', 'body', 'label'].flatMap(prefix =>
        ['Large','Medium','Small'].map(size => prefix+size));
    for (const role of roles) assert.match(visual, new RegExp(role + ' = adjust\\(base\\.' + role + '\\)'));
    assert.match(visual, /style.lineHeight == TextUnit.Unspecified/);
    assert.match(visual, /style.fontWeight\?\.weight \?: 400\) < 600/);
});
test('settings menu has a single inline visual toggle and detail-level back, no duplicate back inside', () => {
    const menu = settings.slice(settings.indexOf('private fun NativeSettingsScreen('), settings.indexOf('private fun NativeVisualSettingsScreen('));
    assert.equal((menu.match(/onClick = \{ visualExpanded = !visualExpanded \}/g)||[]).length,1);
    assert.match(menu,/var visualExpanded by rememberSaveable/);
    assert.match(menu,/stateDescription = NativeSettingsParityText.get\(uiLanguage, if \(visualExpanded\) "expanded" else "collapsed"\)/);
    assert.match(menu,/if \(visualExpanded\) NativeVisualSettingsScreen\(uiLanguage, prefs\)/);
    assert.doesNotMatch(menu,/onDetails\("visual"\)/);
    assert.match(menu,/"visual" -> NativeVisualSettingsScreen\(uiLanguage, prefs\)/);
    assert.doesNotMatch(menu,/TextButton\(onClick = \{ details = ""/);
    assert.match(settings,/BackHandler\(enabled = destination == NativeDestinations.SETTINGS && settingsDetails.isNotEmpty\(\)\)/);
    assert.match(settings,/if \(settingsDetails.isEmpty\(\)\) settingsRootScroll else settingsDetailScroll/);
    assert.match(hub,/ENABLE_NOTIFICATIONS/);
    assert.match(hub,/Settings.ACTION_APPLICATION_DETAILS_SETTINGS/);
});
test('visual choices use same accessible selectors and reset only visual values', () => {
    const page = settings.slice(settings.indexOf('private fun NativeVisualSettingsScreen('), settings.indexOf('internal fun nativeMenuStyleText('));
    assert.equal((page.match(/ReaderCompactChoice\(/g)||[]).length,3);
    assert.match(page, /value = visual.strongText, role = Role.Checkbox/);
    assert.match(page, /Checkbox\(checked = visual.strongText, onCheckedChange = null\)/);
    assert.match(page, /applyVisual\(NativeVisualPreferences\(\)\)/);
    assert.match(page, /putString\("theme", "system"\)/);
    assert.doesNotMatch(page, /\.clear\(\)|putString\("language"|adjustable-menus|push-consent/);
    assert.match(page, /liveRegion = LiveRegionMode.Polite/);
});


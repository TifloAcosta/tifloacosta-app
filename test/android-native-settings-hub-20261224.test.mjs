import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const root = new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/', import.meta.url);
const read = name => readFileSync(new URL(name, root), 'utf8');
const settings = read('NativeSecondaryScreens.kt');
const hub = read('NativeSettingsHub.kt');
const activity = read('NativePrototypeActivity.kt');

test('settings root follows iOS section order while retaining Android-only controls', () => {
    const menu = settings.slice(settings.indexOf('private fun NativeSettingsScreen('), settings.indexOf('private fun NativeVisualSettingsScreen('));
    const root = menu.slice(menu.indexOf('// Match the iOS 1.8 settings hierarchy'));
    const routes = [...root.matchAll(/onDetails\("([^"]+)"\)/g)].map(m=>m[1]);
    assert.deepEqual(routes, ['personalization','storage','backup','appSettingsBackup','personalNews','inbox','contact','privacy','accessibility','report','guide']);
    const sections = [...root.matchAll(/NativeSettingsSection\(NativeSettingsParityText.get\(uiLanguage, "([^"]+)"\)/g)].map(m=>m[1]);
    assert.deepEqual(sections, ['backups','shared','contact','privacyAccessibility','help']);
    assert.match(root,/NativeSettingsSection\(NativeSettingsHubStrings.get\(uiLanguage, "notifications"\)\)[\s\S]*?NativeSettingsNotifications\(uiLanguage\)/);
    assert.match(root,/NativeSettingsSection\(NativeSettingsHubStrings.get\(uiLanguage, "app"\)\)[\s\S]*?NativeSettingsAppInfo\(uiLanguage\)/);
    assert.match(menu,/putString\("language", code\)/);
    assert.doesNotMatch(menu,/\.clear\(\)|remove\(/);
    assert.match(settings,/color = MaterialTheme.colorScheme.surfaceContainer/);
});

test('visual settings expand in place, announce state and retain all existing controls', () => {
    const menu = settings.slice(settings.indexOf('private fun NativeSettingsScreen('), settings.indexOf('private fun NativeVisualSettingsScreen('));
    assert.match(menu,/visualExpanded by rememberSaveable/);
    assert.match(menu,/onClick = \{ visualExpanded = !visualExpanded \}/);
    assert.match(menu,/stateDescription = NativeSettingsParityText.get\(uiLanguage, if \(visualExpanded\) "expanded" else "collapsed"\)/);
    assert.match(menu,/if \(visualExpanded\) NativeVisualSettingsScreen\(uiLanguage, prefs\)/);
    const visual = settings.slice(settings.indexOf('private fun NativeVisualSettingsScreen('), settings.indexOf('internal fun nativeMenuStyleText('));
    for (const key of ['system','light','dark','contrast-light','contrast-dark']) assert.ok(visual.includes('"'+key+'"'));
    assert.match(visual,/visual.copy\(textSize = it\)/);
    assert.match(visual,/visual.copy\(lineSpacing = it\)/);
    assert.match(visual,/visual.copy\(strongText = it\)/);
    assert.match(visual,/applyVisual\(NativeVisualPreferences\(\)\)/);
});

test('going to shared items preserves the settings scroll and back context', () => {
    assert.match(activity,/section == NativeDestinations.SETTINGS[\s\S]*?SaveableStateProvider\("settings"\) \{ secondary\(\) \}/);
    assert.match(activity,/onOpenInbox = \{ inboxReturnSection = section; section = NativeDestinations.INBOX \}/);
    assert.match(activity,/onBack = \{ section = inboxReturnSection \}/);
});

test('backup and personal sources use existing standalone screens without nested scrolling or back buttons', () => {
    const backup = settings.indexOf('settingsDetails == "backup"');
    const feeds = settings.indexOf('settingsDetails == "personalNews"');
    const commonBack = settings.indexOf('BackHandler(enabled = destination == NativeDestinations.SETTINGS');
    const scroll = settings.indexOf('Modifier.verticalScroll(');
    const generalBackup = settings.indexOf('settingsDetails == "appSettingsBackup"');
    assert.ok(backup < generalBackup && generalBackup < feeds && feeds < commonBack && commonBack < scroll);
    assert.match(settings.slice(generalBackup,feeds),/NativeAppSettingsBackupScreen\(onBack = \{ settingsDetails = "" \}\)/);
    assert.match(settings.slice(backup,feeds),/NativeReaderBackupScreen\(english, onRestored = \{\}, onBack = \{ settingsDetails = "" \}\)/);
    assert.match(settings.slice(feeds,commonBack),/NativePersonalNewsScreen\(LocalNativeUiLanguage.current\) \{ settingsDetails = personalNewsParent \}/);
    assert.match(settings,/personalNewsParent = settingsDetails/);
    assert.match(read('NativeReaderBackupScreen.kt'),/BackHandler \{ if \(!working\) onBack\(\) \}/);
    assert.match(read('NativeTifloLector.kt'),/LaunchedEffect\(Unit\) \{\s*try \{\s*val current = withContext\(Dispatchers.IO\) \{\s*val books = store.list\(\)/);
});

test('notification permission status refreshes on resume and does not claim delivery, with explicit opt-in only', () => {
    assert.match(hub,/manager.areNotificationsEnabled\(\)/);
    assert.match(hub,/event == Lifecycle.Event.ON_RESUME/);
    assert.match(hub,/onDispose \{ lifecycle.removeObserver\(observer\) \}/);
    assert.match(hub,/getReceiverInfo\(receiver, 0\)/);
    assert.match(hub,/if \(pushAvailable\) \{\s*Button\(modifier = Modifier.fillMaxWidth\(\), onClick = \{/);
    assert.equal((hub.match(/putBoolean\("push-consent", true\)/g)||[]).length,1);
    assert.match(hub,/context.sendBroadcast\(consent\)/);
    assert.match(hub,/Settings.ACTION_APP_NOTIFICATION_SETTINGS/);
    assert.match(hub,/putExtra\(Settings.EXTRA_APP_PACKAGE, context.packageName\)/);
    assert.match(hub,/Settings.ACTION_APPLICATION_DETAILS_SETTINGS/);
    assert.match(hub,/El permiso general no confirma la recepción de avisos/);
    assert.match(hub,/NativeHomeDestinationRow\(label\("personalNews"\), onClick = onPersonalNews\)/);
    assert.doesNotMatch(hub,/NativePersonalNewsAlerts\(|setConsentGiven|\.clear\(\)/);
});

test('app information uses the installed package version, and every new label is localized', () => {
    assert.match(hub,/getPackageInfo\(context.packageName, 0\)/);
    assert.match(hub,/info.versionName/);
    assert.match(hub,/info.longVersionCode/);
    assert.match(hub,/nativeExternal\(context, "https:\/\/tifloacosta.com"\)/);
    const translations = [...hub.matchAll(/"([^"]+)" to listOf\(([^\n]+)\)/g)];
    assert.equal(translations.length,16);
    for (const [,key,values] of translations) assert.equal((values.match(/"[^"]*"/g)||[]).length,6,key);
    assert.match(hub,/listOf\("es", "en", "fr", "de", "it", "pt"\)/);
});

test('every new settings section and expansion label is available in all six languages', () => {
    const labels = read('NativeSettingsParityText.kt');
    const translations = [...labels.matchAll(/"([^"]+)" to listOf\(([^\n]+)\)/g)];
    assert.equal(translations.length,9);
    for (const [,key,values] of translations) assert.equal((values.match(/"[^"]*"/g)||[]).length,6,key);
    assert.match(labels,/listOf\("es", "en", "fr", "de", "it", "pt"\)/);
});

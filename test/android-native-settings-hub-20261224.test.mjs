import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const root = new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/', import.meta.url);
const read = name => readFileSync(new URL(name, root), 'utf8');
const settings = read('NativeSecondaryScreens.kt');
const hub = read('NativeSettingsHub.kt');

test('settings retains existing destinations and adds only real native screens in order', () => {
    const menu = settings.slice(settings.indexOf('private fun NativeSettingsScreen('), settings.indexOf('private fun NativeVisualSettingsScreen('));
    const routes = [...menu.slice(menu.indexOf('// A single accessible navigation row')).matchAll(/onDetails\("([^"]+)"\)/g)].map(m=>m[1]);
    assert.deepEqual(routes, ['visual','personalization','storage','backup','notifications','inbox','contact','privacy','accessibility','guide','report','app']);
    assert.equal((menu.match(/NativeHomeMenuDivider\(/g)||[]).length,11);
    assert.match(menu,/putString\("language", code\)/);
    assert.doesNotMatch(menu,/\.clear\(\)|remove\(/);
    assert.match(menu,/color = MaterialTheme.colorScheme.surfaceContainer/);
});

test('backup and personal sources use existing standalone screens without nested scrolling or back buttons', () => {
    const backup = settings.indexOf('settingsDetails == "backup"');
    const feeds = settings.indexOf('settingsDetails == "personalNews"');
    const commonBack = settings.indexOf('BackHandler(enabled = destination == NativeDestinations.SETTINGS');
    const scroll = settings.indexOf('Modifier.verticalScroll(');
    assert.ok(backup < feeds && feeds < commonBack && commonBack < scroll);
    assert.match(settings.slice(backup,feeds),/NativeReaderBackupScreen\(english, onRestored = \{\}, onBack = \{ settingsDetails = "" \}\)/);
    assert.match(settings.slice(feeds,commonBack),/NativePersonalNewsScreen\(LocalNativeUiLanguage.current\) \{ settingsDetails = "notifications" \}/);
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

import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const root = new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/', import.meta.url);
const read = name => readFileSync(new URL(name, root), 'utf8');
const inbox = read('NativeSharedInbox.kt');
const ui = read('NativeSharedInboxScreen.kt');
const activity = read('NativePrototypeActivity.kt');
const reader = read('NativeReaderStore.kt');
test('captures into atomic private durable payloads, with safe names, grants and bounded streaming', () => {
    assert.match(inbox, /File\(app.filesDir, "shared-inbox-v1"\)/);
    assert.match(inbox, /uri.scheme == "content"/);
    assert.match(inbox, /checkUriPermission\(uri,/);
    assert.match(inbox, /authority != app.packageName \+ ".readerprovider"/);
    assert.match(inbox, /size <= limit && payload.usableSpace/);
    assert.match(inbox, /output\.fd\.sync\(\)/);
    assert.match(inbox, /check\(stage.renameTo\(dir\)\)/);
    assert.match(inbox, /file.length\(\) == meta.getLong\("size"\)/);
    assert.match(inbox, /captureLock.withLock/);
    assert.match(inbox, /ACTION_SEND_MULTIPLE/);
    assert.match(inbox, /MAX_ITEMS = 40/);
    for (const name of ['backup_rules','data_extraction_rules']) {
        const rules=readFileSync(new URL('../mobile/android/app/src/main/res/xml/'+name+'.xml',import.meta.url),'utf8');
        assert.match(rules, /<exclude domain="file" path="shared-inbox-v1\/" \/>/);
    }
});
test('retains failed imports and uses one stable identifier on retries', () => {
    assert.match(inbox, /NativeReaderStore\(app\).importShared\(uri\(item\), item.id\)\s*remove\(item\)/);
    assert.match(reader, /list\(\).firstOrNull \{ it.id == id \}\?\.let \{ return it \}/);
    assert.match(inbox, /NativeMusicImporter\(app\).importShared\(uri\(item\), item.id\)/);
    assert.match(inbox, /check\(store.insert\(track\) \|\| store.containsUri\(targetUri\)\)/);
    assert.match(ui, /catch \(_: Exception\) \{ failed\+\+ \}/);
    assert.match(ui, /BackHandler \{ if \(!busy\) onBack\(\) \}/);
});
test('opens new compatible documents automatically; audio, links, search, sharing, deletion are explicit', () => {
    assert.match(inbox, /autoReader get\(\) = kind == "file" && readable && !audio/);
    assert.match(ui, /importItems\(batch, music = false, automatic = true\)/);
    assert.match(ui, /onReader\(books.singleOrNull\(\)\)/);
    assert.match(ui, /NativeInboxRules.isWebLink\(preview\)/);
    assert.match(ui, /onDownload\(preview\)/);
    assert.match(ui, /onSearch\(preview\)/);
    assert.match(ui, /Intent.createChooser\(send, t\("share"\)\)/);
    assert.match(ui, /confirm\?\.let \{ item ->/);
    assert.match(activity, /NativeSharedInboxScreen\(language, inboxRequest/);
    assert.match(activity, /NativeIncomingShares.accept\(applicationContext, incoming\)/);
    assert.match(activity, /inboxActionSection = null; section = NativeDestinations.INBOX/);
    for (const [,key,values] of ui.matchAll(/"([^"]+)" to listOf\(([^\n]+)\)/g))
        assert.equal((values.match(/"[^"]*"/g)||[]).length,6,key);
});

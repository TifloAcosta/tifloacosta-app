import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = f => readFileSync(new URL('../Sources/' + f, import.meta.url), 'utf8');

test('public index cleanup is actor-owned, exact-file and refuses active searches', () => {
    const source = read('NativeCinemaPublicDrive.swift');
    const cleanup = source.slice(source.indexOf('func manageCache(clear:'), source.indexOf('private static func withoutKey'));
    assert.match(source, /actor NativeCinemaDriveIndex/);
    assert.ok(cleanup.includes('guard active.isEmpty'));
    assert.ok(cleanup.includes('["audesc-es", "audesc-latino"]'));
    assert.ok(cleanup.includes('Self.storageURL(sourceID)'));
    assert.ok(cleanup.includes('FileAttributeType == .typeRegular'));
    assert.ok(cleanup.includes('removed += size'));
    assert.ok(cleanup.includes('snapshots.removeAll()'));
    assert.ok(cleanup.includes('centralChecked.removeAll()'));
    assert.ok(cleanup.includes('centralLoaded.removeAll()'));
    assert.ok(!cleanup.includes('temporaryDirectory'));
    assert.ok(!cleanup.includes('documentDirectory'));
    assert.ok(source.includes('cinema-drive-index-v1-'));
});
test('settings expose explicit confirmation and report result', () => {
    const settings = read('NativeUpdatesSettings.swift');
    assert.ok(settings.includes('NativeStorageCacheScreen()'));
    assert.ok(settings.includes('NativeCinemaDriveIndex.shared.manageCache(clear: clear)'));
    assert.ok(settings.includes('.confirmationDialog(nativeCacheText(2)'));
    assert.ok(settings.includes('String(value.removed)'));
    assert.ok(settings.includes('value.skipped'));
    assert.ok(settings.includes('value.failed'));
});

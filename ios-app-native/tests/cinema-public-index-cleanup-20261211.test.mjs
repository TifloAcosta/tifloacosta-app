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
    assert.ok(settings.includes('String(value.removed + audio.removed)'));
    assert.ok(settings.includes('value.skipped'));
    assert.ok(settings.includes('value.failed'));
});

test('Audiocinemateca cache cleanup is limited to its catalogue and waits for active requests', () => {
    const source = read('NativeAudiocinematecaCache.swift');
    const cleanup = source.slice(source.indexOf('func manageCache(clear:'), source.indexOf('private func digest'));
    assert.ok(cleanup.includes('guard activeRequests == 0'));
    assert.ok(cleanup.includes('Self.location()'));
    assert.ok(cleanup.includes('FileAttributeType == .typeRegular'));
    assert.ok(cleanup.includes('try manager.removeItem(at: url)'));
    assert.ok(cleanup.includes('if clear { searchSnapshot = nil }'));
    assert.ok(!cleanup.includes('NativeAudiocinematecaCredentials'));
    assert.equal(source.split('defer { activeRequests -= 1 }').length - 1, 2);
    const settings = read('NativeUpdatesSettings.swift');
    assert.ok(settings.includes('NativeAudiocinematecaCache.shared.manageCache(clear: clear)'));
    assert.ok(settings.includes('result.removed + audioResult.removed'));
    assert.ok(settings.includes('if audioResult.skipped'));
});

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
    assert.ok(settings.includes('String(values.reduce(0) { $0 + $1.removed })'));
    assert.ok(settings.includes('values.contains(where: { $0.skipped })'));
    assert.ok(settings.includes('values.contains(where: { $0.failed })'));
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
    assert.ok(settings.includes('values.reduce(0) { $0 + $1.removed }'));
    assert.ok(settings.includes('if audioResult.skipped'));
});


test('only allowlisted stale work paths are eligible and active owners are protected', () => {
    const settings = read('NativeUpdatesSettings.swift');
    const cleanup = settings.slice(settings.indexOf('final class NativeTemporaryCache'));
    for (const path of ['TifloCinemaPersonal','TifloCinemaAudiocinemateca','TifloLectorExport','TifloDaisy-','[.]mp3chunks$','[.]part$']) {
        assert.ok(cleanup.includes(path));
    }
    assert.ok(cleanup.includes('active.contains(url.standardizedFileURL.path)'));
    assert.ok(cleanup.includes('values.isSymbolicLink != true'));
    assert.ok(cleanup.includes('childValues.isSymbolicLink != true'));
    assert.ok(cleanup.includes('Self.oldEnough(modified, now: now, age: age)'));
    assert.ok(cleanup.includes('modified <= now'));
    assert.ok(cleanup.includes('UserDefaults.standard.bool(forKey: Self.automaticKey)'));
    assert.ok(cleanup.includes('age: 7 * self.day'));
    assert.ok(!cleanup.includes('RecursosSinConexion'));
    assert.ok(!cleanup.includes('RecursosParaExportar'));
    for (const [file,lease] of [
        ['NativeAccessibleCinemaLibrary.swift','temporary'],
        ['NativeGeminiAudioExport.swift','temp'],
        ['NativeGeminiDaisyExport.swift','working']
    ]) {
        const owner=read(file);
        assert.ok(owner.includes('NativeTemporaryCache.shared.claim(' + lease + ')'));
        assert.ok(owner.includes('defer { NativeTemporaryCache.shared.release(' + lease + ') }'));
    }
    assert.ok(read('TifloAcostaNativeApp.swift').includes('await NativeTemporaryCache.shared.automaticIfDue()'));
    assert.ok(settings.includes('@AppStorage(NativeTemporaryCache.automaticKey) private var automatic = false'));
    assert.ok(settings.includes('values.reduce(0) { $0 + $1.remaining }'));
});

test('Actualidad multimedia index cleanup is scoped to the public cache and refuses active refresh', () => {
    const source=read('NativeMedia.swift');
    const cleanup=source.slice(source.indexOf('func manageCache(clear:'), source.indexOf('func refresh() async'));
    assert.ok(source.includes('tifloacosta-native-media.json'));
    assert.ok(cleanup.includes('guard !loading'));
    assert.ok(cleanup.includes('attributes[.type] as? FileAttributeType == .typeRegular'));
    assert.ok(cleanup.includes('cacheURL.resolvingSymlinksInPath()'));
    assert.ok(cleanup.includes('try manager.removeItem(at: cacheURL)'));
    assert.ok(!cleanup.includes('items.removeAll'));
    assert.ok(!cleanup.includes('NativePodcastDownloads'));
});

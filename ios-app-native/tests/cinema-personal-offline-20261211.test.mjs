import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = f => readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');

test('personal folders are virtual, imports are bounded, cancelled partial files stay out of catalogue', () => {
    const library=read('NativeAccessibleCinemaLibrary.swift');
    const folder=library.slice(library.indexOf('func removePersonalFolder'),library.indexOf('func movePersonalItem'));
    assert.ok(folder.includes('persistFolders(personalFolders.filter'));
    assert.doesNotMatch(folder,/removeItem|deleteFile/);
    const imported=library.slice(library.indexOf('func importOwned('),library.indexOf('func personalSize('));
    assert.ok(imported.includes('startAccessingSecurityScopedResource()'));
    assert.ok(imported.includes('Task.checkCancellation()'));
    assert.ok(imported.includes('size == Int64(expected)'));
    assert.ok(imported.includes('contentDigest == digest'));
    assert.ok(imported.includes('defer { try? FileManager.default.removeItem(at: temporary) }'));
    assert.ok(imported.indexOf('try FileManager.default.moveItem(at: temporary') < imported.indexOf('try persist(items + [item])'));
    assert.ok(library.includes('item.storedName == item.id.uuidString + "." + ext'));
    const deletion=library.slice(library.indexOf('func removeOwnedCopies'),library.indexOf('func savePosition'));
    assert.ok(deletion.includes('NativeCinemaAudioPlayer.shared.currentID != id'));
    assert.ok(deletion.includes('fileURL(for: item) != nil'));
    assert.ok(deletion.includes('removeDeletedPersonal(id.uuidString)'));
});
test('offline collection uses local playback and confirmed deletion, with explicit authorized cloud import', () => {
    const screen=read('NativeAccessibleCinema.swift');
    assert.ok(screen.includes('NativeCinemaOwnedCollectionScreen(offlineOnly: true)'));
    assert.ok(screen.includes('NativeCinemaOwnedCollectionScreen(offlineOnly: false)'));
    assert.ok(screen.includes('NativeCinemaPersonalDetailScreen(itemID: item.id)'));
    assert.ok(screen.includes('library.removeOwnedCopies(deleteIDs)'));
    assert.ok(screen.includes('deleteIDs = Set(visible.map(\\.id))'));
    assert.ok(screen.includes('onCinemaImport: { url in'));
    assert.ok(screen.includes('allowCellularDownloads: false'));
    for (const filename of ['NativeCloudGooglePickerScreen.swift','NativeCloudFolderBrowserScreen.swift']) {
        const source=read(filename);
        assert.ok(source.includes('downloadCinema(item, allowsCellular: allowCellular)'));
        assert.ok(source.includes('try await onCinemaImport(file)'));
        assert.ok(source.includes('defer { if onCinemaImport != nil'));
    }
});

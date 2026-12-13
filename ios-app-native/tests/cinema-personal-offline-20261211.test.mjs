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

test('provider downloads are explicit private copies excluded from portable backups', () => {
    const library=read('NativeAccessibleCinemaLibrary.swift');
    const browser=read('NativeAudiocinematecaBrowser.swift');
    const screen=read('NativeAccessibleCinema.swift');
    assert.ok(library.includes('guard providerDownloadKey == nil'));
    assert.ok(library.includes('NativeAudiocinematecaCatalogueIndex.mediaURL(part.url.absoluteString) == part.url'));
    assert.ok(library.includes('exclusion.isExcludedFromBackup = true'));
    assert.ok(library.includes('guard size == expected'));
    assert.ok(library.includes('let snapshot = items.filter { $0.providerKey == nil }'));
    assert.ok(library.includes('incoming.allSatisfy({ $0.providerKey == nil })'));
    assert.ok(browser.includes('downloadAudiocinemateca(entry: entry, part: part, key: reference'));
    assert.ok(browser.includes('Button(nativeCinemaOwnedText(23)) { download(false) }'));
    assert.ok(browser.includes('Button(nativeCinemaOwnedText(24)) { download(true) }'));
    assert.ok(screen.includes('offlineOnly || item.providerKey == nil'));
});
test('private cloud streaming uses bounded verified ranges and account revision checks', () => {
    const cloud=read('NativeCloudStorage.swift');
    const loader=read('NativeCinemaDriveResourceLoader.swift');
    const privateLoader=loader.slice(loader.indexOf('final class NativeCinemaPrivateCloudLoader'));
    const range=cloud.slice(cloud.indexOf('func cinemaRange('),cloud.indexOf('func downloadCinema('));
    assert.ok(range.includes('length <= 256 * 1024'));
    assert.ok(range.includes('http.statusCode == 206'));
    assert.ok(range.includes('Content-Range'));
    assert.ok(range.includes('Int64(data.count) < length'));
    assert.ok(range.includes('request.allowsCellularAccess = allowsCellular'));
    assert.ok(privateLoader.includes('accounts.validAccessToken(for: item.provider)'));
    assert.ok(privateLoader.includes('accounts.sessionRevision(for: item.provider) == revision'));
    assert.ok(privateLoader.includes('storage.cinemaRange(item'));
    assert.ok(read('NativeAccessibleCinemaLibrary.swift').includes('privateCloudLoader?.cancel()'));
    for (const name of ['NativeCloudGooglePickerScreen.swift','NativeCloudFolderBrowserScreen.swift']) {
        assert.ok(read(name).includes('cinemaPlayer.openPrivateCloudItem(item, revision: revision'));
    }
});

test('provider download recovery appends only verified remaining bytes and never retries cancellation', () => {
    const source=read('NativeAccessibleCinemaLibrary.swift');
    const transfer=source.slice(source.indexOf('func downloadAudiocinemateca('),source.indexOf('func personalSize('));
    assert.ok(transfer.includes('forHTTPHeaderField: "If-Range"'));
    assert.ok(transfer.includes('http.statusCode == 206'));
    assert.ok(transfer.includes('http.value(forHTTPHeaderField: "ETag") == validator'));
    assert.ok(transfer.includes('http.expectedContentLength == expected - offset'));
    assert.ok(transfer.includes('retries < 2, validator != nil'));
    assert.ok(transfer.includes('try handle.offset() == UInt64(size)'));
    assert.ok(transfer.includes('defer { NativeTemporaryCache.shared.release(temporary) }'));
    assert.ok(transfer.includes('try Task.checkCancellation()'));
});

test('Tape Territory soundtrack is resolved from the official film page without credentials', () => {
    const source=read('NativeTapeTerritory.swift');
    const library=read('NativeAccessibleCinemaLibrary.swift');
    assert.ok(source.includes('https://tapeterritory.com/film/'));
    assert.ok(source.includes('urls.count == 1 ? urls.first : nil'));
    assert.ok(source.includes('url.host == "tapeterritory.com"'));
    assert.ok(source.includes('Download the soundtrack'));
    assert.ok(source.includes('library.downloadTapeTerritory(film: film, allowsCellular: cellular)'));
    assert.ok(library.includes('fileExtension: "m4a"'));
    assert.ok(library.includes('account: nil, allowsCellular: allowsCellular'));
    assert.ok(library.includes('if let account { request.setValue("Basic "'));
});


test('personal player focuses the primary control and shares owned files only', () => {
    const screen=read('NativeAccessibleCinema.swift');
    const detail=screen.slice(screen.indexOf('private struct NativeCinemaPersonalDetailScreen'),screen.indexOf('private struct NativeCinemaPlatformsScreen'));
    assert.match(detail, /\.accessibilityFocused\(\$primaryFocused\)/);
    assert.match(detail, /primaryFocused = true/);
    assert.match(detail, /if item\.providerKey == nil, let url = personalLibrary\.fileURL\(for: item\)/);
    assert.match(detail, /NativeShare\.present\(url: url\)/);
    assert.doesNotMatch(detail.slice(detail.indexOf('.task {'),detail.indexOf('.accessibilityAction(.magicTap)')),/personalPlayer\.open/);
    const shared=read('NativeCinemaHistory.swift');
    assert.match(shared, /if item\.providerKey == nil, let url = library\.fileURL\(for: item\)/);
});

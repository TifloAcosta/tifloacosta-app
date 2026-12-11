import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = file => readFileSync(new URL(`../Sources/${file}`, import.meta.url), 'utf8');

test('playlist play action uses the ordered mixed entries, not only local track IDs', () => {
  const screen = source('NativeMyMusic.swift');
  assert.match(screen, /mixedQueue\.play\(entries: library\.playlistEntries\(playlist\)/);
  assert.doesNotMatch(screen, /\.disabled\(playlist\.trackIds\.isEmpty\)/);
});

test('mixed queue keeps ordered entries and routes each saved provider ID', () => {
  const queue = source('NativeMixedMusicQueue.swift');
  assert.match(queue, /@Published private\(set\) var entries: \[MusicPlaylistEntry\]/);
  assert.match(queue, /case \.local:/);
  assert.match(queue, /case \.appleMusic:/);
  assert.match(queue, /case \.audius:/);
  assert.match(queue, /case \.jamendo:/);
  assert.match(queue, /playSaved\(id: remoteID, title: entry\.title, queueRequest: generation\)/);
  assert.match(queue, /play\(id: remoteID, title: entry\.title, queueRequest: generation\)/);
  assert.match(queue, /playSaved\(id: remoteID, queueRequest: generation\)/);
});

test('natural playback completion advances a mixed queue without relying on local-only next', () => {
  const queue = source('NativeMixedMusicQueue.swift');
  const local = source('NativeMusicPlayer.swift');
  const audius = source('NativeAudiusMusic.swift');
  const jamendo = source('NativeJamendoMusic.swift');
  for (const file of [local, audius, jamendo]) {
    assert.match(file, /var onPlaybackFinished: \(\(\) -> Void\)\?/);
  }
  assert.match(queue, /func finishedNaturally\(generation: Int\)/);
  assert.match(local, /if let finished = self\.onPlaybackFinished \{ finished\(\) \}/);
  assert.match(audius, /AVPlayerItemDidPlayToEndTime/);
  assert.match(jamendo, /AVPlayerItemDidPlayToEndTime/);
});

test('Apple Music distinguishes natural stopped status from a user pause', () => {
  const apple = source('NativeAppleMusic.swift');
  const queue = source('NativeMixedMusicQueue.swift');
  assert.match(apple, /var onPlaybackFinished: \(\(\) -> Void\)\?/);
  assert.match(apple, /player\.state\.playbackStatus == \.stopped/);
  assert.match(apple, /observedPlaying/);
  assert.match(queue, /NativeAppleMusicPlayer\.shared\.onPlaybackFinished = finished/);
});

test('a saved unavailable remote track returns a failure so the mixed queue can continue', () => {
  const queue = source('NativeMixedMusicQueue.swift');
  const apple = source('NativeAppleMusic.swift');
  const jamendo = source('NativeJamendoMusic.swift');
  assert.match(apple, /func playSaved\(id: String, title: String, queueRequest: Int\? = nil\) async -> Bool/);
  assert.match(jamendo, /func playSaved\(id: String, queueRequest: Int\? = nil\) async -> Bool/);
  assert.match(queue, /if !played && generation == playbackGeneration/);
  const audius = source('NativeAudiusMusic.swift');
  assert.match(audius, /func play\(id: String, title: String, queueRequest: Int\? = nil\) -> Bool/);
});

test('a pending remote lookup is cancelled when the playlist is skipped or stopped', () => {
  const queue = source('NativeMixedMusicQueue.swift');
  assert.match(queue, /private var pendingRemoteTask: Task<Void, Never>\?/);
  assert.match(queue, /pendingRemoteTask\?\.cancel\(\)/);
  assert.match(source('NativeAppleMusic.swift'), /Task\.isCancelled/);
  assert.match(source('NativeJamendoMusic.swift'), /Task\.isCancelled/);
});

test('unavailable entries are skipped iteratively and do not recurse across the entire playlist', () => {
  const queue = source('NativeMixedMusicQueue.swift');
  assert.match(queue, /while entries\.indices\.contains\(currentIndex\)/);
  assert.doesNotMatch(queue, /guard let id = entry\.localId[\s\S]*?next\(\)\s*return/);
});

test('mixed playlist controls expose next, previous, stop and the current item', () => {
  const screen = source('NativeMyMusic.swift');
  for (const action of ['mixedQueue.next()', 'mixedQueue.previous()', 'mixedQueue.stop()']) {
    assert.ok(screen.includes(action), `${action} missing from music controls`);
  }
  assert.match(screen, /mixedQueue\.currentIndex/);
  assert.match(screen, /mixedQueue\.error/);
});

test('mixed playlist transport labels exist in all five translated interface catalogs', () => {
  for (const language of ['en', 'pt', 'fr', 'it', 'de']) {
    const catalog = source(`${language}.lproj/Localizable.strings`);
    for (const key of ['Reproducción de lista', 'Canción anterior de la lista',
      'Siguiente canción de la lista', 'Detener reproducción de lista', 'Canción %d de %d: %@',
      'Esta canción no se pudo reproducir. Se conserva en tu lista.']) {
      assert.ok(catalog.includes(`"${key}" = `), `${language} missing ${key}`);
    }
  }
});

test('completion callbacks are tied to the current item and current playback owner', () => {
  for (const [file, owner] of [['NativeJamendoMusic.swift','jamendo'],['NativeAudiusMusic.swift','audius']]) {
    const player = source(file);
    assert.ok(player.includes('self.player?.currentItem === ended, self.isPlaying'));
    assert.ok(player.includes('NativeRemotePlaybackOwner.current == .' + owner + ' else { return }'));
  }
  assert.match(source('NativeMusicPlayer.swift'), /self\.generation == thisGeneration, self\.isPlaying,\s+NativeRemotePlaybackOwner\.current == \.music/);
  assert.match(source('NativeAppleMusic.swift'), /self\.completionTimer === timer,\s+NativeRemotePlaybackOwner\.current == \.appleMusic/);
});

test('a corrupt local song does not stall the queue and final failures remain visible', () => {
  const queue = source('NativeMixedMusicQueue.swift');
  assert.match(queue, /guard NativeMusicPlayer\.shared\.isPlaying else \{[\s\S]*?currentIndex \+= 1\s+continue/);
  assert.match(source('NativeMyMusic.swift'), /else if let problem = mixedQueue\.error \{[\s\S]*?Text\(problem\)/);
});

test('editorial media accessibility label uses translated source and publication date outside ViewBuilder', () => {
  const media = source('NativeMedia.swift');
  assert.match(media, /private func mediaAccessibilityLabel\(_ item: NativeMediaItem\) -> String/);
  assert.match(media, /let format = MusicLocalized\.message\(formatLabel\)/);
  assert.match(media, /let source = MusicLocalized\.format\("%@\. Fuente: %@", format, sourceName\)/);
  assert.match(media, /var spokenSummary: String/);
  assert.match(media, /private func mediaAccessibilityLabel\(_ item: NativeMediaItem\) -> String \{\s*item\.spokenSummary/);
  assert.match(source('NativeMediaInline.swift'), /\.accessibilityLabel\(item\.spokenSummary\)/);
  assert.match(media, /parts\.append\(MusicLocalized\.format\("Publicado: %@", date\)\)/);
  assert.match(media, /\.accessibilityLabel\(Text\(mediaAccessibilityLabel\(item\)\)\)/);
});

test('independent songs invalidate mixed-list callbacks and late lookups cannot reclaim the queue', () => {
  const queue = source('NativeMixedMusicQueue.swift');
  assert.match(queue, /func preparePlaybackRequest\(_ existing: Int\?\) -> Int\? \{[\s\S]*?invalidatePlaybackRequest\(\)\s+resetQueue\(\)/);
  assert.match(queue, /private func invalidatePlaybackRequest\(\) \{\s+playbackGeneration \+= 1\s+pendingRemoteTask\?\.cancel\(\)/);
  for (const file of ['NativeMusicPlayer.swift','NativeAppleMusic.swift','NativeJamendoMusic.swift','NativeAudiusMusic.swift']) {
    assert.match(source(file), /preparePlaybackRequest\(queueRequest\)/);
  }
  for (const file of ['NativeAppleMusic.swift','NativeJamendoMusic.swift']) {
    assert.match(source(file), /isCurrentPlaybackRequest\(playbackRequest\)/);
  }
  assert.match(source('NativeAppleMusic.swift'), /try await player.play\(\)\s+guard !Task.isCancelled, NativeMixedMusicQueue.shared.isCurrentPlaybackRequest\(request\)/);
  assert.match(source('NativeMusicPlayer.swift'), /case \.reader, \.radio, \.podcast, \.cinema, \.youtube:\s+NativeMixedMusicQueue.shared.cancelPendingForIndependentMedia\(\)/);
  assert.equal((queue.match(/defer \{ if generation == playbackGeneration \{ pendingRemoteTask = nil \} \}/g) || []).length, 2);
});

test('local and mixed music progress reports position in actual queue without counting listening history', () => {
  const local = source('NativeMusicPlayer.swift');
  const screen = source('NativeMyMusic.swift');
  assert.match(local,/var queueProgress: \(index: Int, total: Int\)\?/);
  assert.match(local,/guard !currentName.isEmpty, queue.indices.contains\(index\)/);
  assert.match(local,/return \(index \+ 1, queue.count\)/);
  assert.ok(screen.includes('Text(nativeMusicQueueProgress(progress.index, progress.total))'));
  assert.ok(screen.includes('Text(nativeMusicQueueProgress(mixedQueue.currentIndex + 1, mixedQueue.entries.count))'));
  assert.ok(screen.includes('let remaining = max(0, total - index)'));
  for (const language of ['en','fr','de','it','pt']) {
    const helper = screen.slice(screen.indexOf('private func nativeMusicQueueProgress('));
    assert.ok(helper.includes('case "' + language + '":'));
  }
});

test('multi-song removal is confirmed and distinguishes library from virtual folder references', () => {
    const screen = source('NativeMyMusic.swift');
    const storage = screen.slice(screen.indexOf('func removeSelected(_ ids:'),screen.indexOf('struct CopyRemovalResult'));
    assert.match(storage,/guard readyForGlobalRestore/);
    assert.match(storage,/if let folderID/);
    assert.match(storage,/folders\[index\].trackIds.removeAll/);
    assert.match(storage,/NativeMusicPlayer.shared.currentName.isEmpty/);
    assert.match(storage,/NativeMixedMusicQueue.shared.entries.isEmpty/);
    assert.match(storage,/files.removeAll/);
    assert.match(storage,/playlists\[index\].orderedEntries\?\.removeAll/);
    assert.doesNotMatch(storage,/removeItem|deleteFile/);
    assert.match(storage,/files = oldFiles; folders = oldFolders; playlists = oldLists/);
    assert.ok(screen.includes('MusicBulkSelectionRequest(files: visibleFiles, folderID: nil)'));
    assert.ok(screen.includes('MusicBulkSelectionRequest(files: songs, folderID: folder.id)'));
    assert.ok(screen.includes('.confirmationDialog(nativeMusicBulkLabel(deleteCopies ? 12 : (folderOnly ? 5 : 6))'));
    assert.ok(screen.includes('library.removeSelected(pending, folderID: folderOnly ? request.folderID : nil)'));
});

test('collection playback stores independent ordered queues and filters removed members', () => {
    const player = source('NativeMusicPlayer.swift');
    const screen = source('NativeMyMusic.swift');
    const mixed = source('NativeMixedMusicQueue.swift');
    assert.ok(player.includes('Self.collectionKey(currentCollection)'));
    assert.ok(player.includes('allowed?.contains(track.fileName) != false'));
    assert.ok(player.includes('collection: currentCollection, shuffle: shuffleEnabled, repeatMode: repeatMode'));
    assert.ok(player.includes('self.savePlayback()'));
    for (const prefix of ['library','folder:','album:','smart:']) assert.ok(screen.includes('musicResumeButton("' + prefix));
    assert.ok(mixed.includes('let entries: [UUID]; let current: UUID; let seconds: TimeInterval'));
    assert.ok(mixed.includes('value.entries.compactMap { lookup[$0] }'));
    assert.ok(screen.includes('mixedQueue.resume(entries: library.playlistEntries(playlist)'));
    assert.ok(screen.includes('startIndex: index'));
});
test('playlist bulk deletion preserves occurrence identity and does not delete media', () => {
    const screen = source('NativeMyMusic.swift');
    const method = screen.slice(screen.indexOf('func removePlaylistEntries('),screen.indexOf('func movePlaylistEntry('));
    assert.ok(screen.includes('Stable occurrence identity for legacy local-only lists'));
    assert.ok(method.includes('entries.filter { !entryIDs.contains($0.id) }'));
    assert.match(method,/remaining\.compactMap\(\\\.localId\)/);
    assert.doesNotMatch(method,/removeItem|deleteFile/);
    assert.ok(screen.includes('library.removePlaylistEntries(playlistID: request.id, entryIDs: confirmed)'));
});
test('physical copy deletion is separate and validates private regular file and shared references', () => {
    const screen = source('NativeMyMusic.swift');
    const method = screen.slice(screen.indexOf('func removePrivateCopies('),screen.indexOf('func audioURL(for file:'));
    assert.ok(method.includes('url.deletingLastPathComponent() == directory.standardizedFileURL'));
    assert.ok(method.includes('url.resolvingSymlinksInPath()'));
    assert.ok(method.includes('!files.contains(where: { $0.id != id'));
    assert.ok(method.includes('FileAttributeType == .typeRegular'));
    assert.ok(method.indexOf('try removeSelected([id], folderID: nil)') < method.indexOf('try manager.removeItem(at: url)'));
    assert.ok(screen.includes('library.removePrivateCopies(pending)'));
    assert.ok(screen.includes('deleteCopies ? 13'));
});

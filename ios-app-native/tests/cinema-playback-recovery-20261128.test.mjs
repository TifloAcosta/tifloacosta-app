import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=n=>readFileSync(new URL('../Sources/'+n,import.meta.url),'utf8');
const history=read('NativeCinemaHistory.swift');
const player=read('NativeAccessibleCinemaLibrary.swift');
const screen=read('NativeAccessibleCinema.swift');

test('resume serializes playback and retries the requested operation rather than resolving again',()=>{
  const direct = history.slice(history.indexOf('struct NativeCinemaDirectPlaybackScreen'),history.indexOf('struct NativeCinemaResumeScreen'));
  assert.ok(direct.includes('guard !loading else { return }'));
  assert.ok(direct.includes('retryFromBeginning = fromBeginning'));
  assert.ok(direct.includes('await play(fromBeginning: retryFromBeginning)'));
  assert.ok(history.includes('NativeCinemaDirectPlaybackScreen(request: NativeCinemaPlaybackRequest('));
  assert.doesNotMatch(history,/if autoResume \{ await play/);
});
test('failed current playback preserves progress and rejects late notifications',()=>{
  assert.ok(player.includes('.AVPlayerItemFailedToPlayToEndTime'));
  assert.ok(player.includes('self.player?.currentItem === item'));
  assert.ok(player.includes('!self.completed, self.playbackError == nil'));
  assert.ok(player.includes('pendingRestore == nil, seekToken == nil'));
  assert.ok(player.includes('samplePosition: false'));
  assert.ok(player.includes('self.failureObserver = nil'));
  assert.ok(player.includes('NSUnderlyingErrorKey'));
});
test('failed multipart continuation remains recoverable without restoring deleted history',()=>{
  assert.ok(player.includes('let previousKey = historyKey'));
  assert.ok(player.includes('recents.entries.contains(where: { $0.id == previousKey })'));
  assert.ok(player.includes('rememberFailedContinuation(reference: "movies-for-the-blind:"'));
  assert.ok(player.includes('rememberFailedContinuation(reference: NativeAudiocinematecaPlaybackRow.reference'));
  assert.ok(history.includes('entry.category == "series" ? []'));
});
test('magic tap and interruption respect media ownership',()=>{
  assert.ok(player.includes('AVAudioSession.interruptionNotification'));
  assert.ok(player.includes('case .began:'));
  assert.ok(player.includes('NativeRemotePlaybackOwner.current == .cinema || NativeRemotePlaybackOwner.current == nil'));
  assert.ok(history.includes('request.selection.containsCurrent(player), player.playbackError == nil, !startAtBeginning'));
  assert.ok(history.includes('player.magicToggle(library: library)'));
  assert.match(history,/\.accessibilityAction\(\.magicTap\) \{\s*guard pendingPartIndex == nil, request\.selection\.containsCurrent\(player\) else \{ return \}\s*activatePlayback\(\)/);
  assert.ok(screen.includes('.accessibilityAction(.magicTap) { personalPlayer.magicToggle'));
});
test('personal favorites and restored positions remain consistent',()=>{
  assert.ok(screen.includes('cinemaRecents.removeDeletedPersonal(item.id.uuidString)'));
  assert.ok(screen.includes('cinemaRecents.toggleFavorite(.personal(item))'));
  assert.ok(history.includes('recent.duration > 0 ? NativeCinemaTransportControls.clock(recent.duration)'));
  assert.ok(history.includes('historyRow(recent, autoResume: true)'));
  const position=player.slice(player.indexOf('private func savedCloudPosition'),player.indexOf('func openAudiocinematecaPart'));
  assert.ok(position.indexOf('NativeCinemaRecentStore.shared.entries')<position.indexOf('UserDefaults.standard.object'));
  assert.ok(position.includes('recent.finished ? 0'));
});

test('explicit favorites and history changes commit disk before changing visible state',()=>{
  assert.ok(history.includes('guard writeSnapshot(favorites, to: favoritesURL, label: "Favoritos") else { return }'));
  assert.ok(history.includes('guard writeSnapshot(candidate, to: favoritesURL, label: "Favoritos") else { return }'));
  assert.ok(history.includes('guard writeSnapshot(candidate, to: url, label: "Historial de Multicines") else { return }'));
  assert.ok(history.includes('guard writeSnapshot([], to: url, label: "Historial de Multicines") else { return }'));
  assert.ok(history.includes('guard storageWarning != message else { return }'));
  assert.ok(history.includes('UIAccessibility.post(notification: .announcement, argument: message)'));
});
test('failed progress is retried and explicit file deletion does not leave broken favorites',()=>{
  assert.ok(history.includes('historyDirty = !writeSnapshot(entries'));
  assert.ok(history.includes('favoritesDirty = !writeSnapshot(favorites'));
  assert.ok(history.includes('now - lastRetryUptime >= 5'));
  assert.ok(player.includes('NativeCinemaRecentStore.shared.retryPendingStorage()'));
  assert.ok(history.includes('guard !historyDirty, !favoritesDirty else'));
  const cleanup=history.slice(history.indexOf('func removeDeletedPersonal'),history.indexOf('func removeSource'));
  assert.ok(cleanup.includes('entries.removeAll'));
  assert.ok(cleanup.includes('favorites.removeAll'));
});
test('favorites and history navigation remain visible even when empty',()=>{
  assert.ok(screen.includes('if cinemaRecents.favorites.isEmpty { Text("No hay obras en favoritos.") }'));
  assert.ok(!screen.includes('if !cinemaRecents.favorites.isEmpty'));
  assert.ok(!screen.includes('if !cinemaRecents.entries.isEmpty'));
  for(const lang of ['en','de','fr','it','pt']) assert.ok(read(lang+'.lproj/Localizable.strings').includes('"No hay obras en favoritos." = '));
});

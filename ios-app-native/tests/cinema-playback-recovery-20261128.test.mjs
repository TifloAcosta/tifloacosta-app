import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=n=>readFileSync(new URL('../Sources/'+n,import.meta.url),'utf8');
const history=read('NativeCinemaHistory.swift');
const player=read('NativeAccessibleCinemaLibrary.swift');
const screen=read('NativeAccessibleCinema.swift');

test('resume serializes playback and retries the requested operation rather than resolving again',()=>{
  assert.match(history,/guard !startingPlayback else \{ return \}/);
  assert.match(history,/guard !loading, !startingPlayback else \{ return \}/);
  assert.ok(history.includes('retryFromBeginning = fromBeginning'));
  assert.ok(history.includes('if let selection, let retryFromBeginning'));
  assert.ok(history.includes('if autoResume { await play(selection, fromBeginning: false) }'));
  assert.ok(history.includes('await play(fromBeginning: retryFromBeginning)'));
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
  assert.ok(player.includes('AVAudioSession.InterruptionType.began.rawValue'));
  assert.ok(player.includes('NativeRemotePlaybackOwner.current == .cinema || NativeRemotePlaybackOwner.current == nil'));
  assert.ok(history.includes('guard request.selection.containsCurrent(player) else { return }'));
  assert.ok(history.includes('guard let selection, selection.containsCurrent(player) else { return }'));
  assert.ok(screen.includes('.accessibilityAction(.magicTap) { personalPlayer.magicToggle'));
});
test('personal favorites and restored positions remain consistent',()=>{
  assert.ok(screen.includes('cinemaRecents.removeFavorite(item.id.uuidString)'));
  assert.ok(screen.includes('cinemaRecents.toggleFavorite(.personal(item))'));
  assert.ok(screen.includes('recent.duration > 0 ? NativeCinemaTransportControls.clock(recent.duration)'));
  const position=player.slice(player.indexOf('private func savedCloudPosition'),player.indexOf('func openAudiocinematecaPart'));
  assert.ok(position.indexOf('NativeCinemaRecentStore.shared.entries')<position.indexOf('UserDefaults.standard.object'));
  assert.ok(position.includes('recent.finished ? 0'));
});

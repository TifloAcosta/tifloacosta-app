import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const s=readFileSync(new URL('../Sources/NativeTifloLector.swift',import.meta.url),'utf8');
test('recorded audio starts at exact stored time before any audible playback',()=>{
 const playlist=s.split('func playPlaylist(')[1].split('func playDaisySequence(')[0];
 assert.match(playlist,/atSeconds seconds: TimeInterval\? = nil/);
 assert.match(playlist,/startAudio\(urls\[track\], speed: speed, at: percent, atSeconds: seconds\)/);
 const start=s.split('private func startAudio(')[1].split('func playAudio(')[0];
 assert.ok(start.indexOf('audio.currentTime =')<start.indexOf('guard audio.play()'));
 const track=s.split('private func playTrack()')[1].split('private func restoreAudioPosition()')[0];
 assert.match(track,/pendingDaisyAudioSeconds\s*\?\? \(\(startPercent == nil \|\| didRestoreAudioPosition\)/);
 assert.match(track,/at: currentPercent, atSeconds: seconds/);
 const restore=s.split('private func restoreAudioPosition()')[1].split('private func jumpToDaisy(')[0];
 assert.doesNotMatch(restore,/speech\.seek\(/);
 assert.match(restore,/didRestoreAudioPosition = true\s*persistPosition\(\)/);
});
test('position save samples actual recorded player, not rounded stale UI',()=>{
 const persist=s.split('private func persistPosition(')[1].split('private func scheduleManualPositionSave()')[0];
 assert.match(persist,/if speech\.hasAudio \{ currentPercent = speech\.audioPercent \}/);
 assert.match(persist,/seconds: speech\.hasAudio \? speech\.audioElapsed/);
 assert.match(persist,/startPercent == nil \|\| didRestoreAudioPosition/);
});

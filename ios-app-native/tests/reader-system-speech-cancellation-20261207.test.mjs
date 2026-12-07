import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const source = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');
test('unexpected current system cancellation preserves the resume path', () => {
  assert.match(source, /didCancel utterance: AVSpeechUtterance\) \{\s*onCancel\?\(utterance\)/);
  const c = source.split('progressDelegate.onCancel =')[1].split('synthesizer.delegate = progressDelegate')[0];
  assert.match(c, /self.isPlaying, !self.isPaused/);
  assert.match(c, /!self.isGeneratedSpeech, self.player == nil/);
  assert.match(c, /self.speechQueue.indices.contains\(self.speechQueueIndex\)/);
  assert.match(c, /ObjectIdentifier\(self.speechQueue\[self.speechQueueIndex\].utterance\)\s*== ObjectIdentifier\(utterance\)/);
  assert.ok(c.indexOf('self.pause()') < c.indexOf('self.systemSpeechInterruption &+= 1'));
  assert.doesNotMatch(c, /self\.(resume|play)\(/);
});
test('cancelled speech is checkpointed without automatic playback', () => {
  const view = source.split('.onChange(of: speech.systemSpeechInterruption)')[1].split('.onChange(of: scenePhase)')[0];
  assert.match(view, /readerIsVisible, tracks.isEmpty, speech.isPaused/);
  assert.match(view, /pausePlayback\(\)/);
  assert.match(view, /UIAccessibility.post/);
  assert.doesNotMatch(view, /speech\.(resume|play)\(/);
});

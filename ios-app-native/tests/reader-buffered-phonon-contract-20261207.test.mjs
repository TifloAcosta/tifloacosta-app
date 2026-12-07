import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = n => readFileSync(new URL('../Sources/'+n,import.meta.url),'utf8');
const runtime = read('NativePhononRuntime.swift');
const pcm = read('ReaderLocalPCM.swift');

test('Phonon keeps exclusive driver ownership across native awaits', () => {
    assert.match(runtime,/guard !busy else/);
    assert.equal((runtime.match(/try acquire\(\); defer \{ release\(\) \}/g)||[]).length,3);
    assert.match(runtime,/if busy \{ unloadPending = true; return \}/);
    assert.match(runtime,/if unloadPending \{ unloadPending = false; unload\(\) \}/);
});
test('buffer renderer uses fixed language and voice and checks cancellation', () => {
    const body = runtime.split('func generateBuffered(text:')[1].split('func unload()')[0];
    assert.match(body,/load\(language: language\)/);
    assert.match(body,/tts.voices.contains\(chosen\)/);
    assert.match(body,/ReaderLocalPCM\(limit: budget\)/);
    assert.match(body,/pcm.append\(samples, cancelled: \{ Task.isCancelled \}\)/);
    assert.match(body,/pcm.finish\(cancelled: \{ Task.isCancelled \}\)/);
    assert.match(pcm,/samples.count <= \(limit-data.count\)\/2/);
    assert.match(pcm,/sample.isFinite/);
});

const speech = read('NativeTifloLector.swift');
test('only Phonon uses local lookahead; Gemini remains demand-driven', () => {
    const next = speech.split('private func playNextGeminiSegment()')[1].split('private func pumpPhonon()')[0];
    assert.match(next,/if isPhonon \{ pumpPhonon\(\); return \}/);
    assert.match(next,/NativeGeminiSpeech.generate\(segment/);
    const pump = speech.split('private func pumpPhonon()')[1].split('func updateLiveGeneratedVolume()')[0];
    assert.match(pump,/geminiSegmentIndex \+ \(player == nil \? 0 : 1\)/);
    assert.match(pump,/guard phononTask == nil, phononPrepared == nil, phononFailure == nil/);
    assert.match(pump,/generation == self.geminiGeneration, self.isPhonon/);
    assert.match(pump,/guard isPhonon, isPlaying, !isPaused/);
    assert.match(pump,/NativeRemotePlaybackOwner.current == .reader/);
    assert.doesNotMatch(pump,/NativeGeminiSpeech.generate\(/);
});
test('local producer remains occupied until native work returns; pause does not consume text', () => {
    const pump = speech.split('private func pumpPhonon()')[1].split('func updateLiveGeneratedVolume()')[0];
    assert.match(pump,/defer \{\s*self.phononTask = nil\s*self.pumpPhonon\(\)/);
    assert.match(pump,/geminiSegments.replaceSubrange\(index\.\.\.index/);
    const stop = speech.split('func stop() {')[1].split('struct NativeReaderLibraryScreen')[0];
    assert.match(stop,/phononTask\?\.cancel\(\)/);
    assert.doesNotMatch(stop,/phononTask = nil/);
    assert.match(stop,/phononPrepared = nil/);
    const resume = speech.split('func resume() {')[1].split('func refresh()')[0];
    assert.match(resume,/pumpPhonon\(\)\s*return/);
});

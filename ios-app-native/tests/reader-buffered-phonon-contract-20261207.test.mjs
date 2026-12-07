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
    assert.match(body,/ReaderStreamingPCM.render\(limit: budget\)/);
    assert.match(body,/tts.speak\(text, onAudio: sink\)/);
    const streaming = read('ReaderStreamingPCM.swift');
    assert.match(streaming,/await worker.result/);
    assert.match(streaming,/collector.installCancellation \{ worker.cancel\(\) \}/);
    assert.match(streaming,/if let failure \{ throw failure \}/);
    assert.match(pcm,/samples.count <= \(limit-data.count\)\/2/);
    assert.match(pcm,/sample.isFinite/);
});

const speech = read('NativeTifloLector.swift');
test('only Phonon uses local lookahead; Gemini remains demand-driven', () => {
    const next = speech.split('private func playNextGeminiSegment()')[1].split('private func pumpPhonon()')[0];
    assert.match(next,/if isPhonon \{ pumpPhonon\(\); return \}/);
    assert.match(next,/NativeGeminiSpeech.generate\(segment/);
    const pump = speech.split('private func pumpPhonon()')[1].split('func updateLiveGeneratedVolume()')[0];
    assert.match(pump,/geminiSegmentIndex \+ \(phononActiveData == nil \? 0 : 1\)/);
    assert.match(pump,/guard phononTask == nil, phononPrepared == nil, phononFailure == nil/);
    assert.match(pump,/generation == self.geminiGeneration, self.isPhonon/);
    assert.match(pump,/guard isPhonon, isPlaying, !isPaused/);
    assert.match(pump,/NativeRemotePlaybackOwner.current == .reader/);
    assert.doesNotMatch(pump,/NativeGeminiSpeech.generate\(/);
});
test('local producer remains occupied until native work returns; pause does not consume text', () => {
    const pump = speech.split('private func pumpPhonon()')[1].split('func updateLiveGeneratedVolume()')[0];
    assert.match(pump,/self.phononSynthesisGuard.finish\(now: self.phononNow\)\s*self.phononTask = nil\s*defer \{ self.pumpPhonon\(\)/);
    assert.match(pump,/geminiSegments.replaceSubrange\(index\.\.\.index/);
    const stop = speech.split('func stop() {')[1].split('struct NativeReaderLibraryScreen')[0];
    assert.match(stop,/phononTask\?\.cancel\(\)/);
    assert.doesNotMatch(stop,/phononTask = nil/);
    assert.match(stop,/phononPrepared = nil/);
    const resume = speech.split('func resume() {')[1].split('func refresh()')[0];
    assert.match(resume,/pumpPhonon\(\)\s*return/);
});

test('native recovery retains the current WAV and uses a bounded monotonic policy', () => {
    const monitor = speech.split('private func pollPhonon()')[1].split('private func pumpPhonon()')[0];
    assert.match(monitor,/phononSynthesisGuard.poll\(now: now\)/);
    assert.match(monitor,/phononTask\?\.cancel\(\)/);
    assert.match(monitor,/startPhononAudio\(data, frame: frame, fresh: false\)/);
    assert.match(monitor,/audio.currentTime = Double\(frame\) \/ 24_000/);
    assert.match(monitor,/phononPlaybackGuard.poll\(now: now\)/);
    assert.doesNotMatch(monitor,/generatedCharacters \+=/);
    const pause = speech.split('func pause() {')[1].split('func resume()')[0];
    assert.match(pause,/samplePhononFrame\(\)\s*phononPlaybackGuard.clear\(\)/);
});

test('durable audio resumes only for the current text cursor, revision and session', () => {
    assert.match(speech,/ReaderPhononCheckpointStore.load\(identity: identity, cursor: baseCharacters\)/);
    assert.match(speech,/self.geminiGeneration == generation/);
    assert.match(speech,/self.phononModelRevision == NativePhononModelStore.resumeRevision/);
    assert.match(speech,/self.phononRestoredFrame = saved.frame/);
    assert.match(speech,/startPhononAudio\(next.data, frame: restoredFrame, fresh: true\)/);
    assert.match(speech,/cursor == generatedBaseCharacters \+ generatedCharacters/);
    assert.match(speech,/ReaderPhononCheckpointStore.save\(value\)/);
    const checkpoint=read('ReaderPhononCheckpoint.swift');
    assert.match(checkpoint,/\.cachesDirectory/);
    assert.match(checkpoint,/\.atomic, \.completeFileProtectionUntilFirstUserAuthentication/);
});

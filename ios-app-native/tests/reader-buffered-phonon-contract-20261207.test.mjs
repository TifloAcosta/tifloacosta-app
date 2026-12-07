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
    assert.match(body,/tts.voices.contains\(voice\)/);
    assert.match(body,/ReaderLocalPCM\(limit: budget\)/);
    assert.match(body,/pcm.append\(samples, cancelled: \{ Task.isCancelled \}\)/);
    assert.match(body,/pcm.finish\(cancelled: \{ Task.isCancelled \}\)/);
    assert.match(pcm,/samples.count <= \(limit-data.count\)\/2/);
    assert.match(pcm,/sample.isFinite/);
});

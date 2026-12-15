import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = p => readFileSync(new URL('../' + p, import.meta.url), 'utf8');
test('Kokoro has exact speaker identities and never assumes catalog order', () => {
    const source = read('NeuralRuntimeCandidate/ReaderNeuralKokoroInventory.swift');
    const entries = [...source.matchAll(/\.init\(voice: "([^"]+)", sid: (\d+), locale: "([^"]+)"\)/g)]
        .map(m => ({ id: m[1], sid: Number(m[2]), locale: m[3] }));
    const catalog = JSON.parse(read('Resources/reader-neural-voice-catalog.json')).voices.filter(v => v.engine === 'kokoro');
    assert.equal(entries.length, 54);
    assert.deepEqual(entries.map(v => v.sid), Array.from({length: 54}, (_,i) => i));
    const retained = entries.filter(v => v.sid < 31 || v.sid > 34);
    assert.equal(retained.length, 50);
    assert.deepEqual(retained.map(v => v.id).sort(), catalog.map(v => v.id).sort());
    for (const e of retained) assert.equal(e.locale, catalog.find(v => v.id === e.id).providerLocale);
    assert.ok(source.includes('static var releaseEntries: [Entry] { entries.filter { !(31...34).contains($0.sid) } }'));
    assert.ok(source.includes('guard let entry = releaseEntries.first'));
    assert.ok(source.includes('releaseEntries.filter { diagnosticLanguage'));
    assert.equal(entries[53].id, 'kokoro:em_santa');
    assert.equal(entries[19].id, 'kokoro:am_santa');
});
test('international route remains restricted to unsigned diagnostic builds', () => {
    const spec = read('NeuralRuntimeCandidate/prepare-project.py');
    assert.match(spec, /if not signing_validation:/);
    assert.match(spec, /TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC/);
    const registry = read('NeuralRuntimeCandidate/ReaderNeuralCandidateRegistry.swift');
    assert.match(registry, /#if TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC/);
    const engine = read('NeuralRuntimeCandidate/ReaderNeuralKokoroEngine.swift');
    assert.match(engine, /frontend\.phonemes\(for:part, language:language\)/);
    assert.match(engine, /if language == "es"/);
});

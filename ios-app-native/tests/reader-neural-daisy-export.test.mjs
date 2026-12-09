import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const source = readFileSync(new URL('../Sources/NativeGeminiDaisyExport.swift', import.meta.url), 'utf8');
test('local DAISY headings retain complete navigation labels while rendering bounded fragments', () => {
    assert.match(source, /let localFragmentLimit, size\(unit\) > limit/);
    assert.match(source, /ReaderNeuralTextFragments\.exportParts\(unit, limit: localFragmentLimit\)/);
    assert.match(source, /heading: index == first \? spokenLine\.trimmingCharacters/);
    assert.match(source, /let preparedText = localSynthesizer != nil \? segment\.text :/);
    assert.match(source, /headingPoints\.append\(\(heading, par, level\)\)/);
});

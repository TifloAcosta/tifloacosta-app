import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const source=readFileSync(new URL('../Sources/NativeReaderFormats.swift',import.meta.url),'utf8');
test('archive enumeration remains cancellable and checks storage before extraction', () => {
  assert.match(source, /for entry in archive \{\s*try Task\.checkCancellation\(\)/);
  assert.match(source, /total\.addingReportingOverflow\(entry\.uncompressedSize\)/);
  assert.match(source, /try requireStorage\(needed, at: directory\)/);
});

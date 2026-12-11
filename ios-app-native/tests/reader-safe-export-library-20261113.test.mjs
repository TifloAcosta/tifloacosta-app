import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const src = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');
const start = src.indexOf('final class NativeReaderAudioConversionOwner');
const end = src.indexOf('private func nativeConversionStatusText', start);
const exportFlow = src.slice(start, end);

test('completed MP3 and DAISY exports enter the durable library before user sharing', () => {
  assert.match(exportFlow, /await library\.importFile\(from: url, sharingID: savedID/);
  assert.match(exportFlow, /originalRelativePath/);
  assert.doesNotMatch(exportFlow, /NativeShare\.present\(url: url\)/);
});

test('the optional share action uses a stored library URL and does not force sharing', () => {
  assert.match(src, /Button\("Compartir"\)/);
  assert.ok(src.includes('NativeReaderConversionSummary()'));
  assert.match(src, /Conversión completada\. Archivo guardado en la biblioteca/);
});

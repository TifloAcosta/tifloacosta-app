import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = file => readFileSync(new URL('../Sources/' + file, import.meta.url), 'utf8');
test('Reader export labels, help and filenames do not advertise competing readers', () => {
  for (const file of ['NativeTifloLector.swift','NativeGeminiAudioExport.swift','NativeGeminiDaisyExport.swift']) {
    const source = read(file);
    const code = source.split('\n').filter(line => !line.trimStart().startsWith('//')).join('\n');
    assert.doesNotMatch(code, /"[^"\n]*Voice Dream[^"\n]*"/i, file);
  }
  for (const language of ['en','fr','de','it','pt']) {
    const catalog = read(language + '.lproj/Localizable.strings');
    assert.doesNotMatch(catalog, /Voice Dream/i, language);
    assert.ok(catalog.includes('"Audiolibro (ZIP de MP3)" = '), language);
    assert.ok(catalog.includes('"Conserva la voz generada, sin texto ni navegación DAISY." = '), language);
  }
  assert.match(read('NativeGeminiAudioExport.swift'), /case voiceDreamMP3Zip = "Audiolibro \(ZIP de MP3\)"/);
  assert.match(read('NativeTifloLector.swift'), /Button\("Audiolibro \(ZIP de MP3\)"\)/);
});

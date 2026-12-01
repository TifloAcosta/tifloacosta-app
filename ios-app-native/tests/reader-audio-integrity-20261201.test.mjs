import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = name => readFileSync(new URL('../Sources/' + name, import.meta.url), 'utf8');
const system = read('NativeSystemSpeechExport.swift');
const audio = read('NativeGeminiAudioExport.swift');
const daisy = read('NativeGeminiDaisyExport.swift');
const reader = read('NativeTifloLector.swift');

test('system export requires the exact selected voice and uses bounded requests', () => {
  assert.match(system, /selected\.identifier == voice/);
  assert.match(system, /content\.count > 240/);
  assert.match(system, /utterance\.voice = selected/);
  assert.doesNotMatch(system, /AVSpeechSynthesisVoice\(language:/);
  assert.match(system, /seconds >= minimumSeconds/);
});

test('audio export checks text preservation and refuses empty PCM', () => {
  assert.match(audio, /result\.joined\(\) == text/);
  assert.match(audio, /length > 0, length\.isMultiple\(of: 2\)/);
  assert.match(audio, /if !verified \{ try\? FileManager\.default\.removeItem\(at: destination\)/);
  assert.equal((audio.match(/try verifyDuration\(destination, expectedSeconds: expectedSeconds\)/g) ?? []).length, 2);
});

test('structured heading normalization is shared by ordinary audio and DAISY', () => {
  const block = reader.split('enum NativeReaderHeadingDisplay {')[1].split('static func title(')[0];
  for (const format of ['md', 'markdown', 'html', 'htm', 'epub', 'docx', 'odt', 'pptx', 'ppsx', 'pptm', 'fb2', 'daisy']) {
    assert.ok(block.includes('"' + format + '"'), format);
  }
  assert.ok(!block.includes('"txt"'));
  assert.match(block, /structuredFormats\.contains\(format\) else \{ return source \}/);
  assert.match(block, /next\.isWhitespace && !next\.isNewline/);
  assert.match(block, /guard fence == nil else \{ return line \}/);
  for (const source of [audio, daisy]) {
    assert.match(source, /NativeReaderHeadingDisplay\.mask\(in: text, format: sourceFormat\)/);
  }
});

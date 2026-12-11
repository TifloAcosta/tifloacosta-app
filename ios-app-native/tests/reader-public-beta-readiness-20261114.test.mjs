import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const sources = new URL('../Sources/', import.meta.url);
const reader = readFileSync(new URL('NativeTifloLector.swift', sources), 'utf8');
const voices = readFileSync(new URL('NativeReaderExternalVoiceCredentials.swift', sources), 'utf8');

test('temporary Pocket TTS trial is absent from published voice settings', () => {
  assert.doesNotMatch(voices, /NavigationLink\("Pocket TTS/);
});

test('reader controls and settings precede uninterrupted text', () => {
  const chrome = reader.slice(reader.indexOf('private var readerChrome:'), reader.indexOf('private var readerWithSheets:'));
  assert.match(chrome, /quickControls\s+Divider\(\)\.accessibilityHidden\(true\)\s+translatedReadingContent/);
  const controls = reader.slice(reader.indexOf('private var quickControls:'), reader.indexOf('// The button, VoiceOver reader action'));
  assert.ok(controls.includes('playbackRow'));
  assert.ok(controls.includes('readerLayoutControl(id)'));
  assert.ok(controls.includes('Button(layoutText(0)) { showReaderLayoutSettings = true }'));
});

test('a saved DAISY can be shared as the full original ZIP', () => {
  assert.match(reader, /Compartir DAISY original/);
});

test('opening playback is manual and the selected focus is applied', () => {
  assert.doesNotMatch(reader, /if readingMode == 1 \{ play\(\) \}/);
  assert.doesNotMatch(reader, /startAutomaticReadingAfterOpening/);
  assert.match(reader, /guard !Task[.]isCancelled, readerIsVisible,/);
  assert.match(reader, /!tracks\.isEmpty \|\| presentationMode == 0 else \{ return \}\s*playbackButtonFocused = true/);
});

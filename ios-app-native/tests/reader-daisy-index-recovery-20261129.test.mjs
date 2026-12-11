import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = f => readFileSync(new URL('../Sources/' + f, import.meta.url), 'utf8');
const formats = read('NativeReaderFormats.swift');
const reader = read('NativeTifloLector.swift');
test('DAISY recovery verifies full audio equality and order before reusing existing track paths', () => {
  assert.match(formats, /existingTrackPaths: trackPaths/);
  assert.match(formats, /audioFiles\.count == existingTrackPaths\.count/);
  assert.match(formats, /zip\(audioFiles, existingTrackPaths\)/);
  assert.match(formats, /try sameRecording\(/);
  assert.match(formats, /guard left == right else \{ return false \}/);
  assert.match(formats, /media = existingTrackPaths\s*if let selectionAt \{\s*daisySelectionText = NativeDaisyAudioOrder\.synchronizedText\([\s\S]*?\n\s*\}\s*\} else \{/);
});
test('DAISY recovery commits only navigation on a current library snapshot', () => {
  const block = reader.split('func recoverDaisyNavigation(_ document: NativeReadingDocument)')[1].split('private func persistImportedDocument')[0];
  assert.match(block, /Task\.detached/);
  assert.match(block, /documents\[index\]\.trackPaths == paths/);
  assert.match(block, /revision == documentsRevision/);
  assert.match(block, /Darwin\.rename/);
  assert.match(block, /documents\[index\]\.daisyNavigation = points/);
  assert.doesNotMatch(block, /documents\[index\]\.(?:daisyClips|trackPaths|audioBookmarks|lastTrackIndex|lastAudioSeconds)\s*=(?!=)/);
  assert.match(reader, /Button\("Recuperar índice DAISY"\)/);
  assert.match(reader, /Button\("Cancelar recuperación del índice DAISY"\)/);
  for (const language of ['en','fr','de','it','pt']) {
    assert.match(read(language + '.lproj/Localizable.strings'), /^"Recuperar índice DAISY" = /m);
  }
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');

test('DAISY text selection uses exact SMIL interval and unambiguous original anchor, not NCC title',()=>{
 const s=read('NativeDaisyAudioOrder.swift');
 assert.match(s,/time >= begin, time < end/);
 assert.match(s,/refs\.count == 1/);
 assert.match(s,/names\.count == 1, let path = names\.first, !isNCC\(path\)/);
 assert.match(s,/matched\.count == 1 \? matched\.first : nil/);
 assert.match(s,/matches == 1 && !result\.isEmpty/);
 assert.match(s,/parser\.shouldResolveExternalEntities = false/);
});
test('existing tracks are verified before recovering text from original package',()=>{
 const f=read('NativeReaderFormats.swift'), reader=read('NativeTifloLector.swift');
 assert.match(f,/existingTrackPaths: trackPaths, selectionAt: \(track, seconds\)/);
 assert.ok(f.indexOf('try sameRecording(directory.appendingPathComponent(path), stored)') < f.indexOf('daisySelectionText = NativeDaisyAudioOrder.synchronizedText'));
 assert.match(reader,/if speech\.isPlaying \{ pausePlayback\(\) \}/);
 assert.match(reader,/try NativeReaderFormats\.recoverDaisySelection/);
 assert.match(reader,/selectionCapturedText = text\s+selectionCapturedOffset = 0/);
 assert.match(reader,/canSelectDaisyText/);
});

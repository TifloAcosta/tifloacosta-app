import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const s=readFileSync(new URL('../Sources/NativeTifloLector.swift',import.meta.url),'utf8');
test('DAISY resume distinguishes repeated occurrences and persists confirmed end',()=>{
 assert.match(s,/var lastDaisyClipIndex: Int\? = nil/);
 assert.match(s,/var lastDaisyFinished: Bool\? = nil/);
 const save=s.split('func saveAudioPosition(')[1].split('private func savePendingReadingPosition()')[0];
 assert.match(save,/clips\.indices\.contains\(\$0\) && clips\[\$0\]\.track == track/);
 assert.match(save,/documents\[i\]\.lastDaisyClipIndex = occurrence/);
 assert.match(save,/documents\[i\]\.lastDaisyFinished = finished/);
 const play=s.split('func playDaisySequence(')[1].split('private func scheduleDaisyBoundary()')[0];
 assert.match(play,/let candidate = occurrence \?\? clips\.firstIndex\(where: containsResume\)/);
 assert.match(play,/clips\.indices\.contains\(\$0\) && containsResume\(clips\[\$0\]\)/);
 const end=s.split('private func finishRecordedAudio(')[1].split('func seek(to percent:')[0];
 assert.match(end,/player = nil\s*finishedPlayer\.stop\(\)/);
 assert.match(end,/finished\?\(track, percent, end, clip\)/);
 assert.match(end,/seconds:clip\.end \?\? player\.duration, clip:daisyClipIndex/);
 assert.match(s,/daisyClip:speech\.recordedDaisyClipIndex/);
 assert.match(s,/useSavedOccurrence, latest\.lastDaisyFinished == true/);
 assert.match(s,/daisyClip:clip,daisyFinished:clip != nil/);
});
test('library shortcut starts recorded audio at exact time, without an audible preliminary seek',()=>{
 const library=s.split('private func play(_ document: NativeReadingDocument)')[1].split('private func shareDocumentFromLibrary')[0];
 assert.match(library,/at: latest\.lastPercent \?\? 0, atSeconds:latest\.lastAudioSeconds/);
 assert.doesNotMatch(library,/speech\.seek\(toSeconds:/);
 assert.match(library,/resumeClip:latest\.lastDaisyClipIndex/);
});
test('conversion recovery recognizes exact result committed before cancellation or failure',()=>{
 const recovery=s.split('func recoverResult(in library: NativeReaderLibrary)')[1].split('func manageCheckpoint')[0];
 assert.match(recovery,/record == "failed" \|\| record == "cancelled"/);
 assert.match(recovery,/library\.documents\.first\(where: \{ \$0\.id == id \}\)/);
 assert.ok(recovery.indexOf('FileManager.default.fileExists')<recovery.indexOf('completeQueued()'));
});

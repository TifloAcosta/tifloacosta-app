import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const s=readFileSync(new URL('../Sources/NativeTifloLector.swift',import.meta.url),'utf8');
test('queued jobs persist only configuration and document identity, not text or credentials',()=>{
 const job=s.split('struct QueuedJob: Codable, Identifiable {')[1].split('    }')[0];
 assert.match(job,/let digest: String/);
 assert.doesNotMatch(job,/let text:|credential|apiKey/);
 assert.match(s,/JSONEncoder\(\)\.encode\(value\)/);
 assert.match(s,/JSONDecoder\(\)\.decode\(\[QueuedJob\]\.self,from:data\)/);
 assert.match(s,/NativeReaderConversionCheckpoint\.hash\(\[book\.body\]\) == job\.digest/);
});
test('queue is explicitly started and an interrupted job blocks unrelated checkpoints',()=>{
 assert.match(s,/Button\(nativeConversionQueueCopy\(2\)\) \{ conversion\.startQueued/);
 assert.match(s,/\(!hasCheckpoint \|\| activeQueueID == id\)/);
 assert.match(s,/activeQueueID == nil \|\| activeQueueID == queueID/);
 assert.match(s,/completeQueued\(\)\s*try\? NativeReaderConversionCheckpoint\.discard\(\)/);
 assert.match(s,/Button\(nativeConversionQueueCopy\(1\)\) \{ exportGeneratedAudio\(queueOnly:true\) \}/);
});

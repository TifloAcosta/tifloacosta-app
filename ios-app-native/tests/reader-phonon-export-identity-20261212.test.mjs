import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');
test('Phonon export snapshots normalizer and model revision, including queued jobs',()=>{
 const owner=read('NativeTifloLector.swift'), context=read('NativeReaderConversionCheckpoint.swift'), exportSource=read('NativeGeminiAudioExport.swift');
 assert.match(owner,/phononRevision:phononRevision/);
 assert.match(owner,/NativePhononModelStore\.resumeRevision == revision/);
 assert.match(owner,/\["phonon-v2",\$0\.language,\$0\.revision\]/);
 assert.match(owner,/\$phononConfiguration\.withValue\(phononConfiguration\)/);
 assert.match(context,/guard NativePhononModelStore\.resumeRevision == revision/);
 assert.match(exportSource,/phononConfiguration\?\.validate\(\)[\s\S]*?checkpoint\.render/);
 assert.match(exportSource,/languageCode:configuration\.language/);
 assert.match(exportSource,/try configuration\.validate\(\)\s*return wav/);
});

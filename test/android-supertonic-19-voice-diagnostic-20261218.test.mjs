import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const root=new URL('../android-native-prototype/',import.meta.url);
const read=name=>readFileSync(new URL(name,root),'utf8');
const kotlin='app/src/main/java/com/tifloacosta/nativeprototype/';
const spec=read(kotlin+'ReaderNeuralSupertonicSpec.kt');
const registry=read('neural-runtime-candidate/src/main/java/com/tifloacosta/nativeprototype/ReaderNeuralCandidateRegistry.kt');
const engine=read('neural-runtime-candidate/supertonic/ReaderNeuralSupertonicEngine.kt');
const pins=JSON.parse(read('neural-runtime-candidate/supertonic-pins.json'));
const catalog=JSON.parse(read('app/src/main/assets/reader-neural-voice-catalog.json'));
const workflow=readFileSync(new URL('../.github/workflows/tiflolector-android-supertonic-19-probe.yml',import.meta.url),'utf8');

test('Supertonic model identity and original license exactly match compiled inventory',()=>{
 assert.equal(pins.artifacts.length,7);
 assert.match(spec,new RegExp('const val base = "'+pins.base.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')+'"'));
 const rows=[...spec.matchAll(/FilePin\("([^"]+)", "([^"]+)", (\d+)L, "([a-f0-9]{64})"\)/g)]
   .map(([,remote,local,bytes,sha256])=>({remote,local,bytes:Number(bytes),sha256}));
 assert.deepEqual(rows,pins.artifacts);
 assert.ok(spec.includes('const val licenseSHA256 = "'+pins.license.sha256+'"'));
 assert.ok(spec.includes('const val licenseSource = "'+pins.license.url+'"'));
 assert.ok(spec.includes('const val licenseBytes = '+pins.license.bytes+'L'));
});
test('all nineteen intended Supertonic variants match existing catalog speaker and language values',()=>{
 const expected=catalog.voices.filter(v=>v.engine==='supertonic3');
 assert.equal(expected.length,19);
 const readList=name=>JSON.parse('['+spec.match(new RegExp('private val '+name+' = listOf\\(([^)]+)\\)'))[1]+']');
 const speakers=readList('speakers'),languages=readList('locales');
 const ids=speakers.map(n=>'supertonic3:'+n+':es').concat(speakers.slice(1).map((n,i)=>'supertonic3:'+n+':'+languages[i+1]));
 assert.deepEqual([...new Set(ids)].sort(),expected.map(v=>v.id).sort());
 assert.equal(catalog.engines.find(e=>e.id==='supertonic3').distributionApproved,false);
});
test('real native synthesis and canonical conversion are isolated from release and the existing registry',()=>{
 assert.doesNotMatch(registry,/ReaderNeuralSupertonicEngine|ReaderNeuralSupertonicSpec/);
 assert.match(engine,/ReaderNeuralModelVerifier.verify\(root, ReaderNeuralSupertonicSpec.files.map/);
 assert.match(engine,/OfflineTtsSupertonicModelConfig\(/);
 assert.match(engine,/GenerationConfig\(sid = variant.speaker, numSteps = 5, extra = mapOf\("lang" to variant.language\)\)/);
 assert.match(engine,/ReaderNeuralResampler.toReaderRate\(audio.samples, audio.sampleRate, cancelled\)/);
 assert.match(engine,/ReaderNeuralAudioContract.validate\(wav\)/);
 assert.match(workflow,/ubuntu-latest/);
 assert.match(workflow,/api-level: 26/);
 assert.match(workflow,/len\(actual\)==19 and set\(actual\)==expected/);
 assert.match(workflow,/SUPER_RECOVERY_PASS/);
 assert.doesNotMatch(workflow,/Google Play|bundleRelease|publish:|upload.*apk/i);
});

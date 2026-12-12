import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const source=readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/NativeReaderConversionOwner.kt',import.meta.url),'utf8');
test('Phonon jobs bind checkpoint and selected model revision before rendering or reusing cached audio',()=>{
 assert.match(source,/NativePhononModelStore\.resumeRevision\(context\)/);
 assert.match(source,/"phonon-v2:"\+language\+":"\+revision/);
 assert.match(source,/phononConversionIdentity\(app,job\.phononLanguage\)\}==job\.identity/);
 assert.match(source,/openLocal\(app,r\.book\.id,text,actualVoice,\s*r\.formatIndex\.toString\(\),identity\)/);
 assert.match(source,/validateModel\(\)\s*val chosenVoice/);
 assert.match(source,/synth\.render\(fragment,chosen\)\.also\{validateModel\(\)\}/);
 assert.match(source,/try\{validateModel\(\);output\}catch\(e:Exception\)\{output\.delete\(\);throw e\}/);
});

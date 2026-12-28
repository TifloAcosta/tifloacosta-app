import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(path+name,'utf8');
test('text-only DTBook uses the extracted files and native SMIL ordering without modifying audio fallback',()=>{
 const store=read('NativeReaderStore.kt');
 assert.match(store,/if \(plan\.daisy && plan\.audioPaths\.isEmpty\(\)\) \{\s*NativeReaderTextDaisy\.read\(extracted, NativeReaderDaisy\.smilOrder\(extracted\), NativeReaderDaisy::resolve\)/);
 assert.match(store,/if \(dtbookText == null\) for \(\(path, file\) in extracted\.entries\.sortedBy/);
 assert.match(store,/val text = dtbookText \?: selected\.joinToString/);
 assert.match(store,/tracks = copied, audioSegments = plan\.segments/);
});
test('both DAISY text formats appear in the accessible format selector with distinct suggested archive names',()=>{
 const engine=read('NativeReaderBatchDocumentExport.kt'), ui=read('NativeReaderBatchExportScreen.kt');
 assert.match(engine,/DAISY2\("zip", "DAISY 2\.02"\), DAISY3\("zip", "DAISY 3"\)/);
 assert.match(engine,/DAISY2 -> "daisy2"\s*DAISY3 -> "daisy3"/);
 assert.match(ui,/ReaderCompactChoice[\s\S]*formats\.map[\s\S]*readerBatchExportText\(language, 8\)/);
 assert.match(ui,/save\.launch\("TifloLector-\$\{format\.archiveTag\}\.zip"\)/);
});

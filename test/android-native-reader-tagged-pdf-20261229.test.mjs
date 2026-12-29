import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(path+name,'utf8');
test('PDF is offered through the existing accessible selector and private archive staging',()=>{
 const engine=read('NativeReaderBatchDocumentExport.kt'), ui=read('NativeReaderBatchExportScreen.kt');
 assert.match(engine,/PDF\("pdf", "PDF"\)/);
 assert.match(engine,/Format\.PDF -> requireNotNull\(pdfRenderer\)/);
 assert.match(ui,/ReaderCompactChoice[\s\S]*Format\.PDF/);
 assert.match(ui,/NativeReaderTaggedPdf\.render\(context, title, text, sourceFormat\)/);
 assert.match(ui,/staging\?\.delete\(\)/);
});
test('PDF uses embedded text with a document structure and per-page parent-tree mappings',()=>{
 const pdf=read('NativeReaderTaggedPdf.kt');
 assert.match(pdf,/PDType0Font\.load/);
 assert.match(pdf,/PDStructureElement\("Document", root\)/);
 assert.match(pdf,/PDStructureElement\(tag, structure\)/);
 assert.match(pdf,/setStructParents/);
 assert.match(pdf,/setMCID/);
 assert.match(pdf,/setParentTree/);
 assert.match(pdf,/beginMarkedContent/);
 assert.match(pdf,/showText/);
 assert.match(pdf,/setMarked\(true\)/);
});

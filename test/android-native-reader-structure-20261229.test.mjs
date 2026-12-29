import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(path+name,'utf8');
test('batch export carries the source format into semantic conversion',()=>{
 const ui=read('NativeReaderBatchExportScreen.kt'), engine=read('NativeReaderBatchDocumentExport.kt');
 assert.match(ui,/Source\(id, book.title, book.format\)/);
 assert.match(engine,/NativeReaderDocumentPackages\.render\(format, source.title, text, source.sourceFormat\)/);
 assert.match(engine,/NativeReaderDocumentStructure\.html/);
});
test('existing explicit headings become navigable EPUB anchors and PDF tags',()=>{
 const packages=read('NativeReaderDocumentPackages.kt'), pdf=read('NativeReaderTaggedPdf.kt');
 assert.match(packages,/text\.xhtml#heading-/);
 assert.match(packages,/NativeReaderDocumentStructure\.html/);
 assert.match(pdf,/NativeReaderDocumentStructure\.lines/);
 assert.match(pdf,/PDStructureElement\(tag, structure\)/);
 assert.match(pdf,/COSName\.getPDFName\(tag\)/);
});

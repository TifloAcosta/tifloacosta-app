import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(path+name,'utf8');
const lib=read('NativeTifloLector.kt'), store=read('NativeReaderStore.kt'), settings=read('NativeReaderSettings.kt');
test('bulk targets are confined to visible keys and selected IDs are captured before execution',()=>{
 assert.match(lib,/NativeReaderBulkSelection.visible\(shown.take\(visibleCount\), selectedBookIds\)/);
 assert.match(lib,/val targetIDs = visibleSelection\.map \{ it.id \}\.toSet\(\)/);
 assert.match(lib,/pendingDeleteBooks = visibleSelection/);
});
test('bulk metadata uses latest indexed books, saves once and never rewrites book files',()=>{
 const change=store.slice(store.indexOf('fun changeSelectedBooks('),store.indexOf('fun replaceAccessibleText('));
 assert.match(change,/synchronized\(NativeReaderPersistence.lock\)/);
 assert.match(change,/NativeReaderBulkSelection.transform\(list\(\), ids, change\)/);
 assert.match(change,/save\(updated\)/);
 assert.doesNotMatch(change,/textFile|originalFile|\.delete\(/);
 assert.match(lib,/store.changeSelectedBooks\(targetIDs\) \{ it.copy\(favorite = favorite\) \}/);
 assert.match(lib,/organization.moveSelectedBooks\(targetIDs, folder, create, store\)/);
});
test('sharing is explicitly requested, confirms fallback, and grants only read access',()=>{
 const share=read('NativeReaderBulkSelection.kt');
 assert.match(share,/store.originalFile\(book\)/);
 assert.match(share,/store.textFile\(book\)/);
 assert.match(share,/Intent.ACTION_SEND_MULTIPLE/);
 assert.match(share,/FLAG_GRANT_READ_URI_PERMISSION/);
 assert.doesNotMatch(share,/FLAG_GRANT_WRITE_URI_PERMISSION/);
 assert.match(lib,/prepared.fallbackCount > 0/);
 assert.match(lib,/pendingBulkShare = prepared/);
 assert.match(lib,/NativeReaderBulkShare.present\(context, prepared/);
});
test('root and detailed settings preserve separate scroll positions',()=>{
 assert.match(settings,/val rootSettingsScroll = rememberScrollState\(\)/);
 assert.match(settings,/val detailSettingsScroll = remember\(selectedGroup\)/);
 assert.match(settings,/verticalScroll\(if \(selectedGroup < 0\) rootSettingsScroll else detailSettingsScroll\)/);
});

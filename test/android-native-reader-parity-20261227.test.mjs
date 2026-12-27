import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(path+name,'utf8');
const lib=read('NativeTifloLector.kt'), settings=read('NativeReaderSettings.kt'), audio=read('NativeReaderAudio.kt'), nav=read('ReaderNavigation.kt'), playback=read('NativeReaderPlaybackStrings.kt'), backup=read('NativeReaderBackup.kt');
test('book and reading title honor the selected app menu mode and gestures move one action',()=>{
 assert.match(lib,/val adjustableBookActions = LocalNativeAdjustableMenus.current/);
 assert.match(lib,/if \(adjustableBookActions\)/);
 assert.match(lib,/NativeReaderBookMenuRow\(/);
 assert.match(lib,/action = NativeReaderGestureSteps.next\(action, v, actions.lastIndex\)/);
 assert.match(lib,/selectedAction = NativeReaderGestureSteps.next\(selectedAction, value, actions.lastIndex\)/);
 assert.match(audio,/LocalNativeAdjustableMenus.current/);
 assert.match(audio,/selectedAction = NativeReaderGestureSteps.next\(selectedAction, value, actions.lastIndex\)/);
});
test('library returns to the same lazy-list position and selection hides unrelated actions',()=>{
 assert.match(lib,/val libraryListState = rememberLazyListState\(\)/);
 assert.match(lib,/state = libraryListState/);
 assert.match(lib,/items\(shown.take\(visibleCount\), key = \{ it.id \}\)/);
 assert.match(lib,/if \(!selectionMode\) \{\s*item\(key = "library-options"\)/);
});
test('page and heading navigation uses real available boundaries without changing old IDs',()=>{
 assert.match(nav,/fun pdfPageStarts\(/);
 assert.match(nav,/fun headingStarts\(/);
 assert.match(playback,/hasPages: Boolean = false, hasHeadings: Boolean = false/);
 assert.match(lib,/ReaderNavigation.pdfPageStarts\(fullText, book.format\)/);
 assert.match(lib,/8 -> ReaderNavigation.chapterStep\(pages, here, forward\)/);
 assert.match(lib,/9 -> ReaderNavigation.chapterStep\(headings, here, forward\)/);
 assert.match(settings,/val generalUnits = NativeReaderPlaybackStrings.modes\(uiLanguage, hasChapters = true, hasPages = true, hasHeadings = true\)/);
 assert.match(backup,/"unit" -> integer\(0\.\.9\)/);
});
test('settings expose quick bookmark and OCR guidance and use single accessible pause switch',()=>{
 assert.match(settings,/nested = "quickMarks"/);
 assert.match(settings,/nested = "ocrGuide"/);
 assert.match(settings,/toggleable\(value = pauseBookmark/);
});

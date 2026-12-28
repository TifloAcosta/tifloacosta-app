import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const path = '../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read = name => readFileSync(new URL(path + name, import.meta.url), 'utf8');
test('explicit bookmarks use one atomic writer and retain existing metadata', () => {
    const store = read('NativeReaderStore.kt');
    const start = store.indexOf('fun saveExplicitBookmark(');
    assert.ok(start >= 0);
    const writer = store.slice(start, store.indexOf('One atomic metadata write', start));
    assert.match(writer, /changeBook\(id\) \{ latest ->/);
    assert.match(writer, /latest\.copy\(marks = update\.marks\)/);
    assert.match(writer, /latest\.copy\(audioMarks = update\.marks\)/);
    assert.match(writer, /latest\.audioMarks\.ifEmpty/);
    assert.match(writer, /\?: return ReaderBookmarkWrite\(null, NativeReaderFeedback\.Outcome\.ERROR\)/);
});
test('service bookmark command validates book identity and emits only completed result', () => {
    const service = read('NativeReaderPlaybackService.kt');
    assert.match(service, /ACTION_BOOKMARK -> bookmark\(intent\.getStringExtra\(EXTRA_BOOK\)\.orEmpty\(\)\)/);
    const writer = service.slice(service.indexOf('private fun bookmark('), service.indexOf('private fun savePhononCheckpoint()'));
    assert.match(writer, /if \(current\.id != requestedBookId\) return/);
    assert.match(writer, /store\.saveExplicitBookmark/);
    assert.match(writer, /bookmarkConfirmations\.tryEmit\(ReaderBookmarkConfirmation\(current\.id, kind, result\.outcome\)\)/);
    assert.match(service, /MutableSharedFlow<ReaderBookmarkConfirmation>\(extraBufferCapacity = 16\)/);
});
test('text routes share a confirmed bookmark action and do not claim success before persistence', () => {
    const reader = read('NativeTifloLector.kt');
    assert.match(reader, /4 -> saveBookmark\(\)/);
    assert.match(reader, /Button\(onClick = ::saveBookmark\)/);
    assert.match(reader, /store\.saveExplicitBookmark\(book\.id, textMark = mark\)/);
    assert.match(reader, /onBookmarkSaved\(saved\)/);
    assert.match(reader, /bookmarkConfirmations\.collect/);
    assert.match(reader, /confirmation\.bookId == book\.id && confirmation\.kind == "text"/);
    assert.doesNotMatch(reader, /bookmarkMessage = NativeReaderInlineStrings\.get\(uiLanguage, "bookmarkCreated"\)/);
});
test('audio and DAISY consume only their live-book confirmation and expose status accessibly', () => {
    const audio = read('NativeReaderAudio.kt');
    assert.match(audio, /bookmarkConfirmations\.collect/);
    assert.match(audio, /confirmation\.bookId == book\.id && confirmation\.kind == "audio"/);
    assert.match(audio, /NativeReaderFeedback\.confirmBookmark\(feedbackView, prefs, confirmation\.outcome\)/);
    assert.match(audio, /Text\(bookmarkMessage, modifier = NativeReaderFeedback\.announcementModifier\(prefs\)\)/);
});
test('confirmation outcomes distinguish saved, duplicate and failed; no audio focus or global volume changes', () => {
    const feedback = read('NativeReaderFeedback.kt');
    assert.match(feedback, /enum class Outcome \{ IMPORTED, SAVED, DUPLICATE, ERROR \}/);
    assert.match(feedback, /Outcome\.DUPLICATE -> ToneGenerator\.TONE_PROP_BEEP/);
    assert.match(feedback, /Outcome\.ERROR -> ToneGenerator\.TONE_PROP_NACK/);
    assert.match(feedback, /fun confirmBookmark/);
    assert.doesNotMatch(feedback, /requestAudioFocus|setStreamVolume|FLAG_IGNORE_GLOBAL_SETTING/);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
const path = '../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read = name => readFileSync(new URL(path + name, import.meta.url), 'utf8');
test('TifloLector opens an independent feedback settings screen', () => {
  const settings = read('NativeReaderSettings.kt');
  assert.match(settings, /nested == "feedback"/);
  assert.match(settings, /NativeHomeDestinationRow\(nativeReaderFeedbackText\(uiLanguage, 0\)\) \{ nested = "feedback" \}/);
  assert.match(settings, /NativeReaderFeedbackSettings\(/);
});
test('completed document import reports its actual outcome outside cancellation cleanup', () => {
  const reader = read('NativeTifloLector.kt');
  assert.match(reader, /NativeReaderFeedback\.confirmImport\(feedbackView, preferences, sharedUris\.size, importedSharedBooks\.size\)/);
  assert.match(reader, /NativeReaderFeedback\.confirmImport\(feedbackView, preferences, uris\.size, imported\)\s*\} finally/);
});
test('speech feedback can be switched off without removing visible status or error text', () => {
  const reader = read('NativeTifloLector.kt');
  assert.match(reader, /Text\(importResult,\s*modifier = NativeReaderFeedback\.announcementModifier\(preferences\)\)/);
  assert.match(reader, /Text\(sharedImportNotice,\s*modifier = NativeReaderFeedback\.announcementModifier\(preferences\)\)/);
  assert.match(reader, /Text\(error, modifier = Modifier\.semantics \{ liveRegion = LiveRegionMode\.Polite \}\)/);
  assert.equal((reader.match(/Text\(bookmarkMessage,\s*modifier = NativeReaderFeedback\.announcementModifier\(prefs\)\)/g)||[]).length,2);
});
test('feedback does not request audio focus or change the reader audio configuration', () => {
  const url = new URL(path+'NativeReaderFeedback.kt', import.meta.url);
  assert.ok(existsSync(url), 'Feedback adapter absent');
  const feedback=read('NativeReaderFeedback.kt');
  assert.doesNotMatch(feedback, /requestAudioFocus|setStreamVolume|setMode\(|FLAG_IGNORE_GLOBAL_SETTING|VIBRATE/);
  assert.match(feedback, /performHapticFeedback/);
  assert.match(feedback, /ToneGenerator\(AudioManager\.STREAM_MUSIC,/);
});

test('feedback switches are portable booleans, not unvalidated backup keys', () => {
  const backup=read('NativeReaderBackup.kt');
  assert.match(backup, /NativeReaderFeedback\.SOUNDS, NativeReaderFeedback\.SPOKEN, NativeReaderFeedback\.HAPTICS -> value is Boolean/);
});

test('pending shared documents use reader feedback only for the reader, not Mi Música', () => {
  const inbox=read('NativeSharedInboxScreen.kt');
  assert.match(inbox, /if \(!music\) NativeReaderFeedback\.confirmImport\(feedbackView, readerPreferences, batch\.size, count\)/);
  assert.match(inbox, /readerConfirmation = !music/);
  assert.match(inbox, /if \(readerConfirmation\) NativeReaderFeedback\.announcementModifier\(readerPreferences\)/);
});

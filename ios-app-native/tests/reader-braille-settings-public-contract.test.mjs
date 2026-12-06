import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = file => readFileSync(new URL('../Sources/' + file, import.meta.url), 'utf8');
const settings = read('NativeReaderSettings.swift');
const reader = read('NativeTifloLector.swift');

test('braille has controls for TifloLector and directs system-only options to VoiceOver', () => {
  assert.match(settings, /struct NativeReaderBrailleControls: View/);
  assert.match(settings, /Unidad de navegación en braille/);
  assert.match(settings, /Cómo configurar el braille/);
  assert.doesNotMatch(settings, /@AppStorage\("native-reader-reading-mode"\)/);
});

test('braille settings show the documented path without private Settings schemes', () => {
  const controls = settings.split('struct NativeReaderBrailleControls: View {')[1]
    .split('struct NativeReaderSettingsScreen: View {')[0];
  assert.match(controls, /showManualBrailleSettingsHelp = true/);
  assert.match(controls, /Abre Ajustes > Accesibilidad > VoiceOver > Braille/);
  assert.doesNotMatch(controls, /prefs:root|UIApplication\.shared\.open|UIApplication\.openSettingsURLString/i);
});

test('braille controls only appear in braille mode', () => {
  assert.doesNotMatch(settings, /Toggle\("Foco inicial en Reproducir"/);
  const readingModeScreen = settings.slice(settings.indexOf('NavigationLink("Modo de lectura")'));
  assert.match(readingModeScreen, /else\s*\{\s*NativeReaderBrailleControls\(\)/);
  assert.doesNotMatch(readingModeScreen, /NavigationLink\("Lectura con línea braille"\)/);
});

test('the actual document title exposes conversion as a VoiceOver action', () => {
  assert.match(reader, /ToolbarItem\(placement: \.principal\)/);
  assert.match(reader, /accessibilityAction\(named: Text\("Convertir a audio o DAISY"\)\)/);
  assert.match(reader, /accessibilityAction\(named: Text\("Compartir"\)\)/);
  assert.match(reader, /private func shareCurrentDocument\(\)/);
});

test('opening in Voice focuses playback without automatic speech', () => {
  assert.doesNotMatch(settings, /Toggle\("Foco inicial en Reproducir"/);
  assert.match(reader, /@AccessibilityFocusState private var playbackButtonFocused: Bool/);
  assert.match(reader, /\.accessibilityFocused\(\$playbackButtonFocused\)/);
  assert.match(reader, /guard !Task[.]isCancelled, readerIsVisible,/);
  assert.match(reader, /!tracks\.isEmpty \|\| presentationMode == 0 else \{ return \}\s*playbackButtonFocused = true/);
  assert.doesNotMatch(reader, /startAutomaticReadingAfterOpening\(/);
});

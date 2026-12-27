import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const base = '../../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const source = await readFile(new URL(base + 'NativeReaderDocumentActions.kt', import.meta.url), 'utf8');
const reader = await readFile(new URL(base + 'NativeTifloLector.kt', import.meta.url), 'utf8');

test('Braille document actions use the separate navigation preference, not the voice/visual book preference', () => {
  for (const screen of [source, reader]) {
    assert.match(screen, /val unitPreferenceKey = if \(presentationMode == NativeReaderPresentation\.BRAILLE\)\s*NativeReaderPresentation\.BRAILLE_UNIT else "unit\." \+ book\.id/);
  }
  assert.match(source, /prefs\.getInt\(unitPreferenceKey, prefs\.getInt\("unit", 1\)\)/);
  assert.match(source, /prefs\.edit\(\)\.putInt\(unitPreferenceKey, chosen\)\.apply\(\)/);
  assert.doesNotMatch(source, /putInt\("unit\." \+ book\.id/);
});

test('in-book settings reuse the reader choices and map the selected index to the actual unit ID', () => {
  assert.match(reader, /NativeReaderDocumentActions\(book[\s\S]*?navigationModes = availableModes,\s*navigationUnit = effectiveUnitType/);
  assert.match(source, /val unitModes = navigationModes \?:/);
  assert.match(source, /unitModes\.map \{ it\.second \}/);
  assert.match(source, /unitModes\.indexOfFirst \{ it\.first == unit \}/);
  assert.match(source, /val chosen = unitModes\[choice\]\.first/);
  assert.match(source, /onUnitChange\(chosen\)/);
  assert.match(source, /mutableIntStateOf\(navigationUnit \?:/);
});

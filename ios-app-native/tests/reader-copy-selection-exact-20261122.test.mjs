import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const component = readFileSync(new URL('../Sources/NativeReaderSelectableText.swift', import.meta.url), 'utf8');
const reader = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');

test('VoiceOver selection is captured in UTF-16 and not the entire document', () => {
  assert.match(component, /let range = textView.selectedRange/);
  assert.match(component, /range.length > 0/);
  assert.match(component, /contents.substring\(with: range\)/);
  assert.match(component, /parent.selectedText = exact/);
  assert.match(component, /guard view.text != accessibleText else \{ return \}/);
});

test('copying uses the absolute selected range and reports success accessibly', () => {
  assert.match(reader, /NativeReaderSelectionPanel\(\s*text: selectionCapturedText/);
  assert.match(component, /Button\("Copiar texto seleccionado"\)/);
  assert.match(component, /UIPasteboard\.general\.string = source\.substring\(with: NSRange\(location: lower, length: upper - lower\)\)/);
  assert.match(component, /\.disabled\(upper == lower\)/);
  assert.match(component, /speak\(MusicLocalized\.message\("Texto seleccionado copiado\."\)\)/);
  assert.match(component, /UIAccessibility\.post\(notification: \.announcement, argument: message\)/);
  assert.match(component, /windowStart \+ NSMaxRange\(range\)/);
  assert.match(component, /windowStart \+ 8000/);
  assert.match(component, /rangeOfComposedCharacterSequence/);
});

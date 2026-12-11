import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = name => readFileSync(new URL('../Sources/' + name, import.meta.url), 'utf8');

test('Un documento permite abrir un texto seleccionable y copiar solo un fragmento', () => {
  const reader = read('NativeTifloLector.swift');
  const selectable = read('NativeReaderSelectableText.swift');
  assert.match(reader, /Button\("Seleccionar y copiar texto"\)/);
  assert.match(reader, /\.accessibilityAction\(named: Text\("Seleccionar y copiar texto"\)\)/);
  assert.match(reader, /\.sheet\(isPresented: \$showTextSelection, onDismiss:/);
  assert.match(reader,/checkpointLiveTextPosition\(\)[\s\S]*?selectionCapturedOffset = max/);
  assert.match(reader,/if speech\.isPlaying \{ pausePlayback\(\) \}/);
  assert.match(reader,/requestedOffset: selectionCapturedOffset/);
  assert.match(selectable,/scrollRangeToVisible\(initialRange\)/);
  assert.match(selectable, /UIViewRepresentable/);
  assert.match(selectable, /view\.isEditable = false/);
  assert.match(selectable, /view\.isSelectable = true/);
  assert.match(selectable, /view\.selectedRange = NSRange\(location: utf16Offset, length: 0\)/);
});

test('Buscar en el documento sigue inmediatamente después de Añadir marca por defecto', () => {
  const reader = read('NativeTifloLector.swift');
  const defaults = reader.slice(reader.indexOf('private var layoutDefaults:'), reader.indexOf('private var layoutOrder:'));
  assert.match(defaults, /"addMark", "search"/);
  const controls = reader.slice(reader.indexOf('private func readerLayoutControl('), reader.indexOf('private var readerLayoutSettings:'));
  assert.match(controls, /case "addMark": Button\("Añadir marca"\) \{ addBookmarkFromReaderSelection\(\) \}/);
  assert.match(controls, /case "search": Button\("Buscar en el documento"\) \{ openDocumentSearch\(\) \}/);
  assert.match(reader, /case "search": return !latest.body.isEmpty/);
});

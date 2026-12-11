import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');
const section = (begin, end) => source.split(begin)[1]?.split(end)[0] ?? '';

test('reader controls default to requested order before text', () => {
  const defaults = section('private var layoutDefaults:', 'private var layoutOrder:');
  assert.match(defaults, /\["speed", "navigation", "tracks", "addMark", "search", "sleep", "marks", "audio", "visual"\]/);
  const controls = section('private var quickControls: some View {', '// The button, VoiceOver');
  assert.ok(controls.indexOf('playbackRow') >= 0);
  assert.ok(controls.indexOf('playbackRow') < controls.indexOf('ForEach(applicableLayoutControls'));
  const renderer = section('private func readerLayoutControl(', 'private var readerLayoutSettings:');
  assert.match(renderer, /case "navigation":[\s\S]*?title: "Modo de navegación"/);
  assert.match(renderer, /case "addMark": Button\("Añadir marca"\)/);
  assert.match(renderer, /case "search": Button\("Buscar en el documento"\)/);
  assert.match(renderer, /case "sleep": NativeChoiceMenu\(title: "Apagado automático"/);
  assert.doesNotMatch(renderer, /Ir a posición/);
  assert.match(source, /Button\("Ir a posición"\) \{ showAbsolutePosition = true \}/);
});

test('marks and visual/audio settings precede the document text by default and remain recoverable', () => {
  const chrome = section('private var readerChrome: some View {', 'private var readerWithSheets');
  assert.match(chrome, /quickControls\s+Divider\(\)\.accessibilityHidden\(true\)\s+translatedReadingContent/);
  const renderer = section('private func readerLayoutControl(', 'private var readerLayoutSettings:');
  assert.match(renderer, /case "marks": Button\("Marcas guardadas"/);
  assert.match(renderer, /case "audio":[\s\S]*?Button\("Audio"/);
  assert.match(renderer, /case "visual":[\s\S]*?Button\("Visual"/);
  const controls = section('private var quickControls: some View {', '// The button, VoiceOver');
  assert.match(controls, /ForEach\(applicableLayoutControls.filter \{ !layoutHidden.contains\(\$0\) \}/);
  assert.match(controls, /if showReaderHiddenControls \{[\s\S]*?ForEach\(applicableLayoutControls.filter \{ layoutHidden.contains\(\$0\) \}/);
  assert.match(controls, /readerLayoutControl\(id\)/);
});

test('book layout uses persistent stable IDs, preserves defaults and supports reset', () => {
  assert.match(source, /@AppStorage\("native-reader-control-order-v1"\)/);
  assert.match(source, /@AppStorage\("native-reader-hidden-controls-v1"\)/);
  const settings = section('private var readerLayoutSettings:', 'private var quickControls:');
  assert.match(settings, /moveLayoutControl\(id, -1\)/);
  assert.match(settings, /moveLayoutControl\(id, 1\)/);
  assert.match(settings, /readerControlOrder = ""\s+readerHiddenControls = ""/);
  assert.match(source, /layoutDefaults.contains\(\$0\) && seen.insert\(\$0\).inserted/);
});

test('actions retain information without duplicating search or bookmark controls', () => {
  const actions = section('private var documentActions: some View {', 'private var bookmarksSheetContent');
  assert.match(actions, /Button\("Información de la obra"/);
  assert.doesNotMatch(actions, /Button\("Buscar en el documento"|Button\("Marcas guardadas"|Button\("Añadir marca"/);
});

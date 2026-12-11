import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');

test('La fase 6 ofrece un único botón de Reproducir y Pausar y gestos por unidad', () => {
  const row = source.slice(source.indexOf('private var playbackRow: some View'), source.indexOf('private var trackButtons: some View'));
  assert.match(row, /Button\(MusicLocalized\.message\(speech\.isPlaying \? "Pausar" : "Reproducir"\)\)/);
  assert.match(row, /\.accessibilityAdjustableAction/);
  assert.match(row, /moveUnit\(1\)/);
  assert.match(row, /moveUnit\(-1\)/);
  assert.doesNotMatch(row, /Button\("Detener"\)/);
});

test('Navegación adaptable no conserva un modo inexistente del libro anterior', () => {
  assert.match(source, /private var effectiveNavigationUnit: Int/);
  assert.match(source, /let unit = effectiveNavigationUnit/);
  assert.match(source, /unit: unit/);
});

test('Navegación, marcas y apagado preceden a ajustes secundarios por defecto', () => {
  const defaults = source.slice(source.indexOf('private var layoutDefaults:'), source.indexOf('private var layoutOrder:'));
  const ids = ['"navigation"', '"addMark"', '"sleep"', '"marks"', '"audio"', '"visual"'];
  const indices = ids.map(s => defaults.indexOf(s));
  assert.ok(indices.every(i => i >= 0));
  assert.ok(indices.every((v, i) => i === 0 || v > indices[i-1]));
  const renderer = source.slice(source.indexOf('private func readerLayoutControl('), source.indexOf('private var readerLayoutSettings:'));
  for (const label of ['title: "Modo de navegación"', 'Button("Añadir marca")', 'title: "Apagado automático"', 'Button("Marcas guardadas")', 'Button("Audio")', 'Button("Visual")']) {
    assert.ok(renderer.includes(label));
  }
  assert.match(source, /LabeledContent\("Páginas identificadas"/);
  assert.match(source, /Tiempo restante estimado/);
});

test('Toque mágico pausa, reanuda e inicia la lectura a petición', () => {
  const chrome = source.slice(source.lastIndexOf('.accessibilityAction(.magicTap)'), source.lastIndexOf('.accessibilityAction(named: Text("Añadir marca"))'));
  assert.match(chrome, /\.accessibilityAction\(\.magicTap\)/);
  assert.match(chrome, /toggleReaderPlayback\(\)/);
  assert.match(source, /if speech\.isPaused \{\s*if !tracks.isEmpty \{ speech\.updateLiveRecordedAudioSpeed\(speed\) \}\s*speech\.resume\(\)/);
  assert.match(source, /private func toggleReaderPlayback\(\) \{\s*if speech\.isPlaying \{ pausePlayback\(markPause: true\) \}\s*else \{ play\(\) \}/);
});

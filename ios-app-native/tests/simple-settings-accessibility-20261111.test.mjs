import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = name => readFileSync(new URL('../Sources/' + name, import.meta.url), 'utf8');
const settings = source('NativeUpdatesSettings.swift');
const controls = source('NativeScreens.swift');

test('Idioma es un único selector directo sin encabezado duplicado ni párrafo', () => {
  assert.match(settings, /Section \{\s*NativeAdjustableChoice\(\s*title: "Idioma",\s*choices: NativeAppLanguage\.names,/);
  assert.doesNotMatch(settings, /Section\("Idioma"\)/);
  assert.doesNotMatch(settings, /Text\("El idioma elegido se conserva\./);
});

test('Cada ajustable anuncia etiqueta y valor a VoiceOver en un único elemento', () => {
  const start = controls.indexOf('struct NativeAdjustableChoice: View');
  assert.ok(start > -1);
  const end = controls.indexOf('struct NativeResourcesScreen: View', start);
  const adjustable = controls.slice(start, end);
  assert.match(adjustable, /\.accessibilityElement\(children: \.ignore\)/);
  assert.match(adjustable, /\.accessibilityLabel\(Text\(LocalizedStringKey\(title\)\)\)/);
  assert.match(adjustable, /\.accessibilityValue\(Text\(LocalizedStringKey\(currentValue\)\)\)/);
  assert.match(adjustable, /\.accessibilityAdjustableAction/);
  assert.doesNotMatch(adjustable, /Desliza arriba o abajo para cambiar/);
});

test('Presentación y VoiceOver sin títulos repetidos antes de sus controles', () => {
  assert.match(settings, /title: "Tamaño del texto"/);
  assert.doesNotMatch(settings, /title: "Detalle de VoiceOver"/);
  assert.doesNotMatch(settings, /Text\("Color y contraste"\)|Text\("Legibilidad"\)|Section\("Detalle de VoiceOver"\)/);
});


test('Los selectores de lectura y exportación no tienen una etiqueta estática duplicada', () => {
  const readerSettings = source('NativeReaderSettings.swift');
  const reader = source('NativeTifloLector.swift');
  const music = source('NativeMyMusic.swift');
  const modeScreen = readerSettings.split('NavigationLink("Modo de lectura") {')[1]
    .split('NavigationLink("Motores externos")')[0];
  assert.match(modeScreen, /\.navigationTitle\(""\)/);
  assert.match(modeScreen, /\.navigationBarTitleDisplayMode\(\.inline\)/);
  assert.doesNotMatch(modeScreen, /Text\("Modo de lectura"\)|\.navigationTitle\("Modo de lectura"\)|ToolbarItem\(placement: \.principal\)/);
  assert.match(modeScreen, /\.accessibilityIdentifier\("tiflo.reader.presentation.mode"\)/);
  assert.match(readerSettings, /NativeAdjustableChoice\(\s*title: "Modo de lectura"/);
  assert.doesNotMatch(readerSettings, /Section\("Desplazamiento"\)\s*\{\s*NativeAdjustableChoice/);
  for (const label of ['Formato de salida', 'Idioma del libro DAISY', 'Motor de voz']) {
    assert.ok(reader.includes('title: "' + label + '"'));
    assert.ok(!reader.includes('Section("' + label + '") {\n' + ' '.repeat(label === 'Idioma del libro DAISY' ? 24 : 20) + 'NativeAdjustableChoice'));
  }
  assert.match(music, /NativeAdjustableChoice\(title: "Información de VoiceOver"/);
  assert.doesNotMatch(music, /Section\("Información de VoiceOver"\)\s*\{\s*NativeAdjustableChoice/);
});

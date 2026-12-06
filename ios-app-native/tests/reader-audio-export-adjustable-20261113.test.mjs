import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const reader = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');
const sheet = reader.slice(reader.indexOf('private var audioExportSheet: some View'), reader.indexOf('private func exportText()'));

test('export format engine and voice have accessible menus', () => {
  for (const title of ['Formato de salida', 'Motor de voz', 'Voz']) {
    assert.match(sheet, new RegExp(`NativeChoiceMenu\\(\\s*title: "${title}"`));
  }
  assert.doesNotMatch(sheet, /Picker\(/);
});

test('DAISY document language has an accessible menu', () => {
  assert.match(sheet, /NativeChoiceMenu\(\s*title: "Idioma del libro DAISY"/);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = f => readFileSync(new URL('../Sources/' + f, import.meta.url), 'utf8');
test('equalizer describes the five existing bands and signed levels in plain language', () => {
  const music = read('NativeMyMusic.swift');
  const player = read('NativeMusicPlayer.swift');
  const controls = read('NativeScreens.swift');
  const keys = ['Graves profundos','Graves y cuerpo','Medios y voces','Medios altos y claridad','Agudos y brillo','Sin cambios','Reducción %d de 12','Realce %d de 12'];
  assert.match(player, /frequencies: \[Float\] = \[80, 250, 1000, 4000, 12000\]/);
  assert.match(music, /\["Graves profundos", "Graves y cuerpo", "Medios y voces",\s*"Medios altos y claridad", "Agudos y brillo"\]/);
  assert.match(music, /title: equalizerBandTitles\[index\]/);
  assert.match(music, /gain < 0.*MusicLocalized.format\("Reducción %d de 12", -gain\)/);
  assert.match(music, /gain > 0.*MusicLocalized.format\("Realce %d de 12", gain\)/);
  assert.match(music, /MusicLocalized.message\("Sin cambios"\)/);
  assert.match(music, /Float\(selected - 12\) - player.gains\[index\]/);
  assert.match(music, /wrapsAccessibilityAdjustments: false/);
  assert.match(controls, /var wrapsAccessibilityAdjustments = true/);
  assert.match(controls, /min\(choices.count - 1, max\(0, validIndex \+ delta\)\)/);
  assert.match(controls, /case \.increment: advance\(1, wraps: wrapsAccessibilityAdjustments\)/);
  assert.match(controls, /case \.decrement: advance\(-1, wraps: wrapsAccessibilityAdjustments\)/);
  for (const language of ['en','fr','de','it','pt']) {
    const catalog = read(language + '.lproj/Localizable.strings');
    for (const key of keys) {
      const row = catalog.split('\n').find(line => line.startsWith('"' + key + '" = '));
      assert.ok(row, language + ': ' + key);
      if (key.includes('%d')) assert.equal((row.split(' = ')[1].match(/%d/g) || []).length, 1);
    }
  }
});

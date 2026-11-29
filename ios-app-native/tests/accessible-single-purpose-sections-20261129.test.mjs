import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = f => readFileSync(new URL('../Sources/' + f, import.meta.url), 'utf8');
test('single-purpose controls do not require repeated static headings', () => {
  const podcasts = read('NativePodcasts.swift');
  const news = read('NativeNews.swift');
  const screens = read('NativeScreens.swift');
  const cinema = read('NativeAccessibleCinema.swift');
  assert.match(podcasts, /Section \{\s*Toggle\("Reproducir el siguiente episodio automáticamente",\s*isOn: \$continuousPlayback\)/);
  assert.doesNotMatch(podcasts, /Section\("Reproducción continua"\)/);
  assert.match(news, /Section \{\s*NativeAdjustableChoice\(\s*title: "Seleccionar contenidos multimedia"/);
  assert.doesNotMatch(news, /Section\("Podcasts y canales de YouTube"\)/);
  assert.match(screens, /Section \{\s*TextField\("Buscar vídeos de este canal", text: \$channelQuery\)/);
  assert.match(screens, /Button\("Buscar en este canal"\)/);
  assert.doesNotMatch(screens, /Section\("Buscar en este canal"\)/);
  assert.match(cinema, /Section \{\s*Text\("Añade tus propios archivos de audio o vídeo/);
  assert.match(cinema, /\.navigationTitle\("Importar"\)/);
  // Preserve meaningful group boundaries and accessibility instructions.
  assert.match(podcasts, /Section\("Episodios recientes"\)/);
  assert.match(news, /Section\("Filtrar noticias"\)/);
  assert.match(screens, /Section\("Vídeos del canal"\)/);
});

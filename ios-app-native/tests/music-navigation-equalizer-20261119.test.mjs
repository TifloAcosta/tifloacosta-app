import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const music = readFileSync(new URL('../Sources/NativeMyMusic.swift', import.meta.url), 'utf8');

test('Mi Música prioritizes songs and separates management into explicit pages', () => {
  const body = music.slice(music.indexOf('    var body: some View {', music.indexOf('struct NativeMyMusicScreen')), music.indexOf('.navigationTitle(LocalizedStringKey(musicPage.rawValue))'));
  const main = body.split('if musicPage == .library {')[1].split('} else {')[0];
  assert.match(main, /\bmusicPlayerSection\b[\s\S]*\bmusicPlatformsSection\b[\s\S]*Button\("Organizar mi música"\)[\s\S]*\bmusicLibrarySection\b/);
  assert.doesNotMatch(main, /musicAlbumsSection|musicFoldersSection|musicPlaylistsSection|musicSmartFoldersSection/);
  assert.match(music, /private var musicPlayerSection: some View \{\s*if !player.currentName.isEmpty \{\s*Section\("Reproductor"\)/);
  assert.match(music, /DisclosureGroup\("Opciones de reproducción"/);
  assert.match(music, /private var musicLibrarySection: some View \{\s*Section\("Mi biblioteca"\)/);
  const organize = music.slice(music.indexOf('    private var musicOrganizeSection:'), music.indexOf('    var body: some View {', music.indexOf('    private var musicOrganizeSection:')));
  assert.doesNotMatch(organize, /Menu\("Organizar mi música"\)/);
  assert.match(main, /NavigationLink\("Ajustes"\)/);
  assert.match(music, /private var musicPlatformsSection: some View \{[\s\S]*?NavigationLink\("Plataformas musicales"\)/);
  assert.doesNotMatch(organize, /NavigationLink\("Plataformas musicales"\)/);
  assert.doesNotMatch(main, /Section\("Ecualizador"\)|Section\("Copias de seguridad"\)/);
  for (const section of ['albums','folders','playlists','smartFolders']) assert.ok(body.includes('case .'+section+':'));
});

test('organize screen contains import and creation actions without duplicate top level controls', () => {
  const menu = music.split('private var musicOrganizeSection:')[1].split('var body: some View')[0];
  for (const label of ['Importar canciones','Importar carpeta desde Archivos o nube','Crear carpeta','Crear lista de reproducción','Crear carpeta inteligente']) {
    assert.ok(menu.includes(`Button("${label}")`), label);
  }
});

test('equalizer uses one VoiceOver adjustable control per preset and band', () => {
  assert.match(music, /NativeAdjustableChoice\(\s*title: "Perfil de ecualización"/);
  assert.match(music, /selectedIndex: equalizerPresetChoice/);
  assert.match(music, /selectedIndex: equalizerBandChoice\(index\)/);
  assert.ok(!music.includes('Button("Reducir'));
  assert.ok(!music.includes('Button("Aumentar'));
});

const player = readFileSync(new URL('../Sources/NativeMusicPlayer.swift', import.meta.url), 'utf8');
test('enabling shuffle preserves repeated playlist entries and stopping clears the sleep timer', () => {
  const shuffle = player.split('func toggleShuffle()')[1].split('func setSleep(')[0];
  assert.ok(shuffle.includes('remaining.remove(at: index)'));
  assert.ok(shuffle.includes('queue = [current] + remaining.shuffled()'));
  assert.ok(shuffle.includes('queue = originalQueue'));
  assert.match(player.split('func stop()')[1], /duration = 0\s*cancelSleep\(\)/);
});

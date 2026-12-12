import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const swift = name => readFileSync(new URL('../Sources/' + name, import.meta.url), 'utf8');
const formats = swift('NativeReaderFormats.swift');
const reader = swift('NativeTifloLector.swift');
const settings = swift('NativeReaderSettings.swift');

test('audio standalone: formatos veraces y reproductor con control real', () => {
  for (const ext of ['mp3', 'm4a', 'm4b', 'aac', 'wav', 'aif', 'aiff', 'caf']) {
    assert.match(formats, new RegExp('"' + ext + '"'));
  }
  assert.match(reader, /AVAudioPlayer\(contentsOf: url\)/);
  assert.match(reader, /audio\.delegate = audioDelegate/);
  assert.match(reader, /playPlaylist\(/);
});

test('ZIP: audiolibros de varias pistas y DAISY, sin aceptar ZIP arbitrarios', () => {
  assert.match(formats, /isDaisy \|\| \(ext == "zip" && !audioFiles\.isEmpty\)/);
  assert.match(formats, /localizedStandardCompare/);
  assert.match(formats, /format = isDaisy \? "daisy" : "zip"/);
  assert.ok(formats.includes('total.addingReportingOverflow(entry.uncompressedSize)'));
  assert.match(formats, /try requireStorage\(needed, at: directory\)/);
  assert.match(formats, /!rawPath\.hasPrefix\("\/"\)/);
  assert.match(formats, /NativeReaderFormatError\.invalidArchive/);
});

test('reproducción automática continúa de pista en pista, sin saltar al pausar', () => {
  assert.match(reader, /audioPlayerDidFinishPlaying/);
  const finish = reader.split('audioDelegate.onFinish =')[1].split('private var player: AVAudioPlayer?')[0];
  assert.match(finish, /guard self\.isPlaying, !self\.isPaused else \{ return \}/);
  assert.match(finish, /guard success else \{/);
  assert.match(finish, /guard self\.playlistURLs\.indices\.contains\(self\.playlistIndex \+ 1\) else \{\s*self\.finishRecordedAudio/);
  assert.match(reader, /self\.playlistIndex = next/);
  assert.match(reader, /self\.onTrackChanged\?\(next\)/);
  assert.match(reader, /player\.pause\(\)/);
  // Save the current speech checkpoint before the reader engine stops.
  const screen = reader.split('    private var readerOpeningLifecycle: some View {\n        readerWithSheets')[1] ?? '';
  const disappear = screen.split('        .onDisappear {')[1]?.split('        .accessibilityAction(.magicTap)')[0] ?? '';
  assert.match(disappear, /unregisterRemotePlaybackCommands/);
  assert.match(disappear, /NativeReaderPlaybackBridge/);
  const helper = reader.split('private func checkpointLiveTextPosition() {')[1]
    ?.split('private func pausePlayback(markPause: Bool = false)')[0] ?? '';
  assert.match(helper, /speech[.]textCharacterOffset/);
  assert.match(disappear, /checkpointLiveTextPosition[(][)]/);
  assert.ok(disappear.indexOf('checkpointLiveTextPosition()') < disappear.indexOf('persistPosition()'));
  assert.ok(disappear.indexOf('persistPosition()') < disappear.indexOf('speech.stop()'));
});

test('progreso conserva pista y porcentaje; marcas de audio distinguen capítulos', () => {
  assert.match(reader, /var lastTrackIndex: Int\? = nil/);
  assert.match(reader, /func saveAudioPosition/);
  assert.match(reader, /startTrack \?\? latest\.lastTrackIndex/);
  assert.match(reader, /struct NativeAudioBookmark: Codable, Hashable/);
  assert.match(reader, /func addAudioBookmark/);
  assert.match(reader, /func removeAudioBookmark/);
  assert.match(reader, /trackIndex/);
  assert.match(reader, /trackIndex/);
  assert.match(reader, /title: "Seleccionar pista"/);
  assert.match(reader, /trackIndex/);
});

test('la declaración distingue formatos y límites que requieren otra integración', () => {
  assert.match(formats, /navegación SMIL completa sigue en desarrollo/);
  assert.match(formats, /No se admiten ZIP arbitrarios, RAR, 7Z ni CBR\/CBZ/);
  assert.match(formats, /PPS y PPT antiguas todavía no están admitidas/);
  assert.match(formats, /XLS antiguos todavía no están admitidos/);
  assert.match(settings, /NativeReaderFormats\.supportedFormatGroups/);
  assert.match(formats, /"ppsx", "pptm"/);
  assert.match(formats, /"xlsx", "xlsm"/);
});

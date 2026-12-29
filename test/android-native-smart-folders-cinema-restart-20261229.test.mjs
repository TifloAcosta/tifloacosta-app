import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/' + name + '.kt', import.meta.url), 'utf8');

test('custom smart folders are persisted independently and evaluated against current tracks and play counts', () => {
    const screen = read('NativeMusicScreen');
    const service = read('NativeStreamPlaybackService');
    const store = read('NativeMusicStore');
    assert.match(screen, /NativeMusicSmartFolderStore\.read\(context\)/);
    assert.match(screen, /NativeMusicSmartFolders\.matching\(folder, filtered, playCounts\)/);
    assert.match(screen, /ReaderCompactChoice\(NativeMusicSmartFolders\.text\(language, "rule"\)/);
    assert.match(screen, /NativeMusicSmartFolderStore\.add\(context,/);
    assert.match(screen, /NativeMusicSmartFolderStore\.remove\(context, folder\.id\)/);
    assert.match(store, /fun playCounts\(\): Map<String, Long>/);
    assert.match(service, /recordPlayback\(id\)[\s\S]*musicHistoryRevision\.value\+\+/);
    assert.match(screen, /LaunchedEffect\(playback\.musicId, playback\.playing, historyRevision\)/);
});

test('restart cinema is accessible, session-scoped, and pending seeks cannot overwrite confirmed progress', () => {
    const transport = read('NativeStreamTransport');
    const service = read('NativeStreamPlaybackService');
    assert.match(transport, /NativeStreamPlaybackService\.seekCinema\(context, stream\.cinemaSession, 0\)/);
    assert.match(transport, /nativeCinemaRestartLabel\(language\)/);
    assert.match(service, /private fun persist\(\) \{[\s\S]*?if \(current\.cinema && cinemaSeekQueue\.target != null\) return/);
    assert.match(service, /if \(cinemaSeekQueue\.target == null\) cinemaSeekOrigin = state\.value\.position/);
    assert.match(service, /private fun fail\([\s\S]*?if \(state\.value\.cinema && cinemaSeekQueue\.target != null\)[\s\S]*?position = cinemaSeekOrigin/);
});

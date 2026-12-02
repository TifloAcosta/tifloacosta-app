import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const music = readFileSync(new URL('../Sources/NativeMyMusic.swift', import.meta.url), 'utf8');

test('failed multi-file music imports restore library memory and remove newly copied audio', () => {
  const importer = music.slice(music.indexOf('func importFiles(_ urls: [URL])'), music.indexOf('func importFolder(_ folder: URL)'));
  assert.match(importer, /let previousFiles = files/);
  assert.match(importer, /var copiedDestinations: \[URL\] = \[\]/);
  assert.match(importer, /copiedDestinations\.append\(target\)/);
  assert.match(importer, /files = previousFiles/);
  assert.match(importer, /copiedDestinations\.forEach\s*\{/);
  assert.match(importer, /FileManager\.default\.removeItem\(at:/);
});

test('the importer does not publish success until the library index is saved', () => {
  const importer = music.slice(music.indexOf('func importFiles(_ urls: [URL])'), music.indexOf('func importFolder(_ folder: URL)'));
  assert.ok(importer.indexOf('try save()') < importer.indexOf('Task { await refreshAlbumMetadata'));
});

test('La identificación local conserva el archivo de la biblioteca hasta guardar el nuevo nombre', () => {
  const audio = music.slice(music.indexOf('private func refreshAlbumMetadata'), music.indexOf('func importFiles'));
  assert.match(audio, /commonIdentifierTitle/);
  assert.match(audio, /commonIdentifierArtist/);
  assert.match(audio, /try saveTracks\(\)[\s\S]*?files\[index\] = previous[\s\S]*?removeItem\(at: original\)/);
  assert.match(audio, /try FileManager\.default\.linkItem\(at: source, to: candidate\)/);
  assert.match(audio, /CocoaError\.fileWriteFileExists/);
});

test('AcoustID solo recibe una huella local, con activación voluntaria y coincidencia inequívoca', () => {
  const recognition = readFileSync(new URL('../Sources/NativeMusicRecognition.swift', import.meta.url), 'utf8');
  const build = readFileSync(new URL('../scripts/prepare-chromaprint.sh', import.meta.url), 'utf8');
  assert.match(recognition, /AVAudioFile\(forReading: url\)/);
  assert.match(recognition, /chromaprint_feed/);
  assert.match(recognition, /URLQueryItem\(name: "fingerprint", value: sample.value\)/);
  assert.match(readFileSync(new URL('../Sources/NativeAcoustIDLookup.swift', import.meta.url), 'utf8'), /candidates\.count == 1/);
  assert.doesNotMatch(recognition, /uploadTask|Data\(contentsOf: audioURL/);
  assert.match(build, /-DFFT_LIB=vdsp -DUSE_INTERNAL_AVRESAMPLE=OFF/);
  const account = readFileSync(new URL('../Sources/NativeAcoustIDAccount.swift', import.meta.url), 'utf8');
  assert.match(account, /@AppStorage\("mi-musica-acoustid-auto"\).* = false/);
  assert.match(recognition, /Acoustid-User-Key/);
  assert.match(account, /PasteButton/);
});

test('El motor heredado conserva protección de credenciales y Shazam no depende de cuentas AcoustID', () => {
  const recognition = readFileSync(new URL('../Sources/NativeMusicRecognition.swift', import.meta.url), 'utf8');
  assert.match(recognition, /willPerformHTTPRedirection[\s\S]*?completionHandler\(nil\)/);
  assert.match(recognition, /URLSessionConfiguration\.ephemeral/);
  assert.doesNotMatch(music, /guard NativeMusicRecognition\.hasActiveAccount/);
  assert.match(recognition, /request\("lookup", client: client, user: user/);
  assert.match(recognition, /path == "lookup", NativeAcoustIDLookup.requiresUserKey/);
  assert.doesNotMatch(music, /pendingRecognitionIDs|showRecognitionAccount|NativeAcoustIDAccount/);
  assert.match(music, /NativeShazamRecognition\.identify/);
  assert.match(music, /guard recognitionConsent else \{ throw CancellationError\(\) \}/);
});

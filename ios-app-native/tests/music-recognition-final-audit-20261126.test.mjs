import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=n=>readFileSync(new URL('../Sources/'+n,import.meta.url),'utf8');
const music=read('NativeMyMusic.swift');
const recognition=read('NativeMusicRecognition.swift');
test('Shazam identifies local audio without modifying library metadata',()=>{
  const engine=recognition.slice(recognition.indexOf('enum NativeShazamRecognition'));
  assert.match(engine,/SHSession\(/);
  assert.match(engine,/let generator = SHSignatureGenerator\(\)/);
  assert.match(engine,/generator\.append\(output, at: nil\)/);
  assert.match(engine,/let limit = min\(input.length, AVAudioFramePosition\(seconds \* rate\)\)/);
  assert.doesNotMatch(engine,/\.slices\(/);
  assert.match(engine,/signature.duration >= minimum, signature.duration <= maximum/);
  assert.match(engine,/session\.result\(from: query\)/);
  assert.match(engine,/appleMusicURL: item\.appleMusicURL/);
  assert.match(engine,/case \.noMatch:/);
  assert.match(engine,/case \.error\(/);
  const library=music.slice(music.indexOf('func recognizeTrack('),music.indexOf('func updateTrackInformation('));
  assert.match(library,/recognizingTrackIDs.insert\(id\).inserted/);
  assert.match(library,/NativeShazamRecognition.identify/);
  assert.match(library,/Task.checkCancellation/);
  assert.doesNotMatch(library,/storeTrack\(|updated\.|UserDefaults|AcoustID/);
  assert.doesNotMatch(music,/NativeAcoustIDAccount|mi-musica-acoustid|NativeMusicRecognition\.clientKey/);
  assert.match(music,/func updateTrackInformation\(/);
  assert.match(music,/try storeTrack\(track, at: index, rename: !artist.isEmpty\)/);
});
test('Shazam results are transient, accessible and localized with cancellation and progress',()=>{
  assert.match(music,/recognitionMatches.append\(/);
  assert.match(music,/Text\(result.match.title/);
  assert.match(music,/Text\(result.match.artist/);
  assert.match(music,/Link\("Apple Music", destination: url\)/);
  assert.match(music,/recognitionMatches = \[\]/);
  assert.match(music,/recognitionMatched, recognitionTotal, recognitionFailed/);
  assert.match(music,/ProgressView\(value: Double\(recognitionCompleted\)/);
  assert.match(music,/recognitionTask\?\.cancel\(\)/);
  for(const lang of ['en','de','fr','it','pt']){
    const strings=read(lang+'.lproj/Localizable.strings');
    for(const key of ['Identificación cancelada.','Procesadas: %d de %d.','Identificar con Shazam','Shazam consulta su catálogo mediante una firma acústica. No se modifica el archivo.']) assert.ok(strings.includes('"'+key+'" = '),lang+': '+key);
  }
});

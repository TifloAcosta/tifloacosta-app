import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const swift = (name) => readFileSync(new URL('../Sources/' + name, import.meta.url), 'utf8');
const reader = swift('NativeTifloLector.swift');
const formats = swift('NativeReaderFormats.swift');
const office = swift('NativeOfficeText.swift');
const settings = swift('NativeReaderSettings.swift');
const plist = swift('Info.plist');
const ncx = swift('NativeDaisyNCX.swift');
const order = swift('NativeDaisyAudioOrder.swift');

test('la voz informa el progreso real por palabra sin avanzar al pausar', () => {
  assert.match(reader, /willSpeakRangeOfSpeechString/);
  assert.match(reader, /guard let self, self\.isPlaying, !self\.isPaused/);
  assert.match(reader, /guard \(!speech\.hasAudio \|\| speech\.isGeneratedSpeech\), speech\.isPlaying else \{ return \}/);
  assert.match(reader, /onReceive\(speech\.\$textPercent\)/);
  assert.match(reader, /baseUTF16:/);
  assert.match(reader, /startTextSpeech\(\)/);
});

test('salto al porcentaje retoma voz por la nueva posición y conserva pausa', () => {
  assert.match(reader, /else if speech\.isPlaying \|\| speech\.isPaused/);
  assert.match(reader, /if wasPaused \{ speech\.pause\(\) \}/);
  assert.match(reader, /speech\.seek\(to: value\)/);
  assert.match(reader, /speech\.seek\(to: value\)/);
});

test('progreso y temporizador accesibles por documento', () => {
  assert.match(reader, /Tiempo restante estimado/);
  assert.match(reader, /Tiempo realizado/);
  assert.match(reader, /Apagado automático/);
  assert.match(reader, /sleep\(after: 0\)/);
  assert.match(reader, /Añadir marca/);
});

test('modos de navegación incluyendo páginas y encabezados', () => {
  assert.match(reader, /pageStarts/);
  assert.match(reader, /headingStarts/);
  assert.match(settings, /"Página", "Encabezado"/);
});

test('Office mantiene secuencia de diapositivas y textos compartidos de Excel', () => {
  assert.match(office, /slide\[0-9\]/);
  assert.match(office, /SharedStringsReader/);
  assert.match(office, /WorksheetReader/);
  assert.match(office, /Fila/);
  assert.match(formats, /NativeOfficeText\.slides/);
  assert.match(formats, /NativeOfficeText\.spreadsheet/);
});

test('PDF muestra identificadores de página, sin afirmar soporte para binarios antiguos', () => {
  assert.match(formats, /Página/);
  assert.match(formats, /PPS y PPT antiguas todavía no están admitidas/);
  assert.match(formats, /XLS antiguos todavía no están admitidos/);
});

test('se declara reproducción de audio en segundo plano', () => {
  assert.match(plist, /<key>UIBackgroundModes<\/key>\s*<array>(?:(?!<\/array>)[\s\S])*<string>audio<\/string>(?:(?!<\/array>)[\s\S])*<\/array>/);
});

test('la navegación accesible del lector salta de cinco en cinco por ciento', () => {
  assert.match(reader, /Avanzar cinco por ciento/);
  assert.match(reader, /Retroceder cinco por ciento/);
  assert.ok(reader.includes('live + (direction > 0 ? 5 : -5)'));
  assert.ok(reader.includes('moveFivePercentagePoints(1)'));
  assert.ok(reader.includes('moveFivePercentagePoints(-1)'));
  assert.doesNotMatch(reader, /Avanzar diez por ciento|Retroceder diez por ciento/);
});

test('Botón Reproducir usa el modo elegido para los gestos y mantiene doble toque', () => {
  assert.match(reader, /\.accessibilityAdjustableAction \{ direction in/);
  assert.match(reader, /case \.increment: moveUnit\(1\)/);
  assert.match(reader, /case \.decrement: moveUnit\(-1\)/);
  assert.match(reader, /if unit == 5 \{/);
  assert.match(reader, /if unit == 6 \{/);
  assert.match(reader, /private func activatePlaybackButton\(\)/);
  assert.match(reader, /private func toggleReaderPlayback\(\) \{/);
  assert.match(reader, /private func activatePlaybackButton\(\) \{\s*toggleReaderPlayback\(\)/);
});
test('Toque mágico solo controla la reproducción actual', () => {
  assert.match(reader, /\.accessibilityAction\(\.magicTap\)/);
  assert.match(reader, /if speech\.isPlaying\s*\{\s*pausePlayback\(\)/);
  assert.match(reader, /if speech\.isPaused \{\s*if !tracks.isEmpty \{ speech\.updateLiveRecordedAudioSpeed\(speed\) \}\s*speech\.resume\(\)/);
  assert.match(reader, /\.accessibilityAction\(\.magicTap\) \{ toggleReaderPlayback\(\) \}/);
});
test('Marcas incluyen contexto y borrado anuncia el título exacto', () => {
  assert.match(reader, /private func bookmarkDescription\(at percent: Int\)/);
  assert.match(reader, /Button\(".*bookmarkDescription\(at: percent\)/);
  assert.match(reader, /MusicLocalized\.format\("¿Quieres eliminar «%@»\?", documentToDelete\?\.title/);
});

test('Navegación y marcas son accesibles junto a los controles principales', () => {
  assert.match(reader, /title: "Modo de navegación"/);
  assert.match(reader, /choices: navigationOptions\.map\s*\{ \$0\.label \}/);
  assert.match(reader, /selectedIndex: navigationSelection/);
  assert.match(reader, /chapterStarts/);
  assert.match(reader, /"Capítulo"/);
  assert.doesNotMatch(reader, /Button\("Unidad anterior"\)/);
  assert.doesNotMatch(reader, /Button\("Unidad siguiente"\)/);
  assert.match(reader, /Button\("Marcas guardadas"\) \{ showSavedMarks = true \}/);
});

test('el temporizador no se reinicia al pasar a otra pista y se cancela al pausar', () => {
  assert.match(reader, /@State private var sleepDeadline: Date\?/);
  assert.match(reader, /func sleep\(afterSeconds seconds: TimeInterval\)/);
  assert.match(reader, /try await Task\.sleep\(for: \.seconds\(seconds\)\)/);
  assert.match(reader, /sleepDeadline = Date\(\)\.addingTimeInterval/);
  assert.match(reader, /speech\.sleep\(afterSeconds: seconds\)/);
  assert.match(reader, /applySleepTimer\(reset: true\)/);
  assert.match(reader, /sleepDeadline = nil/);
});

test('La posición exacta del texto se guarda y recupera sin romper bibliotecas anteriores', () => {
  assert.match(reader, /var lastTextOffset: Int\? = nil/);
  assert.match(reader, /func saveTextPosition\(_ document: NativeReadingDocument, offset: Int, markPause: Bool = false\)/);
  assert.match(reader, /library\.saveTextPosition\(document, offset: readingOffset, markPause: markPause\)/);
  assert.match(reader, /latest\.lastTextOffset \?\?/);
  assert.match(reader, /startPercent == nil \? \(latest\.lastTextOffset/);
  // A whole-library JSON write still preserves precise positions, but now
  // it occurs for actual changes, not every NavigationLink opening.
  assert.match(reader, /try JSONEncoder\(\)\.encode\(documentsForPersistence\(\)\)/);
  assert.match(reader, /copy[.]lastOpenedAt = lastOpenedAt[(]for: document[)]/);
});

test('DAISY conserva encabezados NCC vinculados a SMIL en los metadatos del libro', () => {
  assert.match(formats, /NativeDaisyAudioOrder\.isNCC\(\$0\)/);
  assert.match(formats, /NativeDaisyAudioOrder\.nccEntries\(raw\)/);
  assert.ok(formats.includes('NativeDaisyNavigationPoint('));
  assert.match(formats, /track: target[.]track/);
  assert.match(formats, /daisyNavigation: daisyNavigation/);
  assert.match(reader, /var daisyNavigation: \[NativeDaisyNavigationPoint\]\? = nil/);
  assert.match(reader, /daisyNavigation: payload\.daisyNavigation/);
  assert.match(reader, /Section\("Navegación DAISY"\)/);
  assert.match(reader, /Button\(point\.kind == "Página"/);
});

test('TTS mantiene progreso exacto en caracteres con aviso por palabra', () => {
  assert.match(reader, /@Published private\(set\) var textCharacterOffset = 0/);
  assert.match(reader, /self\.previousCharacterCount = self\.spokenOffsets\.characterOffset/);
  assert.match(reader, /self\.textCharacterOffset = self\.baseCharacters \+ self\.previousCharacterCount/);
  assert.match(reader, /baseCharacters: readingOffset/);
  assert.match(reader, /\.onReceive\(speech\.\$textCharacterOffset\)/);
  assert.match(reader, /readingOffset = max\(0, min\(textLayout\.totalCharacters, offset\)\)/);
});

test('El índice DAISY respeta fragmentos SMIL y tiempos dentro de las pistas', () => {
  assert.match(formats, /NativeDaisyAudioOrder[.]navigationAudio/);
  assert.ok(order.includes('private static func seconds(_ clock: String?)'));
  assert.match(order, /seconds\(source[.]begin\)/);
  assert.match(formats, /seconds: target\.seconds/);
  assert.match(reader, /var seconds: TimeInterval\? = nil/);
  assert.match(reader, /func seek\(toSeconds seconds: TimeInterval\)/);
  const track = reader.split('private func playTrack()')[1].split('private func restoreAudioPosition()')[0];
  assert.match(track, /let seconds = pendingDaisyAudioSeconds\s*\?\?/);
  assert.match(track, /try speech\.playDaisySequence[\s\S]*?seconds: seconds,/);
  assert.match(track, /try speech\.playPlaylist[\s\S]*?atSeconds: seconds,/);
  const start = reader.split('private func startAudio(')[1].split('func playAudio(')[0];
  assert.ok(start.indexOf('audio.currentTime =') >= 0 && start.indexOf('audio.currentTime =') < start.indexOf('guard audio.play()'));
  assert.match(reader, /jumpToDaisy\(point\)/);
});

test('DAISY 3 admite un índice NCX con jerarquía y fragmentos de audio', () => {
  assert.match(ncx, /class NativeDaisyNCXDelegate: NSObject, XMLParserDelegate/);
  assert.match(ncx, /stack\.append\(Item\(level: level, kind: kind, order: nextOrder\)\)/);
  assert.match(ncx, /case "navpoint", "pagetarget", "navtarget":/);
  assert.match(ncx, /case "content":/);
  assert.match(ncx, /XMLParser\(data: data\)/);
  assert.match(formats, /NativeDaisyNCX\.parse\(ncxData\)/);
  assert.match(formats, /if isDaisy,\s*let ncx/);
  assert.match(formats, /if !daisyNavigation\.contains\(where:/);
  assert.ok(formats.includes('fragment: parts.count > 1 ? parts[1] : nil'));
});

test('NCX conserva páginas y puntos especiales además de encabezados', () => {
  assert.match(ncx, /case "navpoint", "pagetarget", "navtarget":/);
  assert.match(ncx, /tag == "pagetarget" \? "Página"/);
  assert.match(reader, /var kind: String\? = nil/);
  assert.match(reader, /point\.kind == "Referencia"/);
  assert.match(formats, /kind: link\.kind/);
});

test('DAISY guarda la posición exacta en segundos, conservando libros anteriores', () => {
  assert.match(reader, /var lastAudioSeconds: TimeInterval\? = nil/);
  assert.match(reader, /func saveAudioPosition\(_ document: NativeReadingDocument, track: Int, percent: Int,/);
  assert.match(reader, /documents\[i\]\.lastAudioSeconds = position/);
  assert.match(reader, /let seconds = speech\.hasAudio \? speech\.audioElapsed\s+: \(pendingDaisyAudioSeconds \?\?/);
  const track = reader.split('private func playTrack()')[1].split('private func restoreAudioPosition()')[0];
  assert.match(track, /let seconds = pendingDaisyAudioSeconds\s*\?\?/);
  assert.match(track, /try speech\.playDaisySequence[\s\S]*?seconds: seconds,/);
  assert.match(track, /try speech\.playPlaylist[\s\S]*?atSeconds: seconds,/);
  const start = reader.split('private func startAudio(')[1].split('func playAudio(')[0];
  assert.ok(start.indexOf('audio.currentTime =') >= 0 && start.indexOf('audio.currentTime =') < start.indexOf('guard audio.play()'));
  assert.match(reader, /restoreAudioPosition\(\)/);
  assert.match(reader, /didRestoreAudioPosition = true/);
});

test('Las marcas de audio guardan segundos exactos con compatibilidad anterior', () => {
  assert.match(reader, /struct NativeAudioBookmark: Codable, Hashable/);
  assert.match(reader, /var seconds: TimeInterval\? = nil/);
  assert.match(reader, /func addAudioBookmark\(_ document: NativeReadingDocument, track: Int, percent: Int,/);
  assert.match(reader, /let seconds = speech\.hasAudio \? speech\.audioElapsed\s+: \(pendingDaisyAudioSeconds \?\?/);
  assert.match(reader, /selectAudioLocation\(track: mark\.track, percent: mark\.percent,\s+seconds: mark\.seconds, resumeIfPlaying: false\)\s*showSavedMarks = false\s*play\(\)/);
  const track = reader.split('private func playTrack()')[1].split('private func restoreAudioPosition()')[0];
  assert.match(track, /let seconds = pendingDaisyAudioSeconds\s*\?\?/);
  assert.match(track, /try speech\.playDaisySequence[\s\S]*?seconds: seconds,/);
  assert.match(track, /try speech\.playPlaylist[\s\S]*?atSeconds: seconds,/);
  const start = reader.split('private func startAudio(')[1].split('func playAudio(')[0];
  assert.ok(start.indexOf('audio.currentTime =') >= 0 && start.indexOf('audio.currentTime =') < start.indexOf('guard audio.play()'));
});

test('Detener conserva la posición de audio antes de liberar el reproductor', () => {
  assert.match(reader, /private func stopPlayback[(][)] [{]\s*\/\/ Capture a live text cursor/);
  const stop = reader.match(/private func stopPlayback\(\) \{([\s\S]*?)\n    \}/)?.[1] ?? '';
  assert.ok(stop.indexOf('checkpointLiveTextPosition()') >= 0);
  assert.ok(stop.indexOf('checkpointLiveTextPosition()') < stop.indexOf('persistPosition()'));
  assert.ok(stop.indexOf('persistPosition()') < stop.indexOf('speech.stop()'));
});

test('Las marcas de texto son precisas, persisten y permanecen dentro de cada libro', () => {
  assert.match(reader, /struct NativeTextBookmark: Codable, Hashable, Identifiable/);
  assert.match(reader, /var textBookmarks: \[NativeTextBookmark\]\? = nil/);
  assert.match(reader, /func addTextBookmark\(_ document: NativeReadingDocument, offset: Int\)/);
  assert.match(reader, /documents\[i\]\.textBookmarks = bookmarks\.sorted/);
  assert.match(reader, /library\.addTextBookmark\(document, offset: readingOffset\)/);
  assert.match(reader, /ForEach\(Array\(latest\.savedTextBookmarks\.enumerated\(\)\)/);
  assert.match(reader, /jump\(to: mark\.offset, focusReader: false\)\s*showSavedMarks = false\s*play\(\)/);
  assert.doesNotMatch(reader, /Section\("Marcas"\)\s*\{/);
});

test('NCX mantiene orden de lectura padre-hijo y profundidad de encabezados', () => {
  assert.match(ncx, /sortedLinks\.sorted/);
  assert.match(ncx, /order: nextOrder/);
  assert.match(ncx, /stack\.filter \{ \$0\.kind == "Encabezado" \}\.count \+ 1/);
});

test('El temporizador guarda la posición antes de apagar el audio', () => {
  assert.match(reader, /var onSleepExpired: \(\(\) -> Void\)\?/);
  assert.match(reader, /self\?\.onSleepExpired\?\(\)/);
  assert.match(reader, /speech[.]onSleepExpired = [{]\s*checkpointLiveTextPosition[(][)]\s*persistPosition[(][)]/);
  assert.match(reader, /speech\.onSleepExpired = nil/);
  const expired = reader.indexOf('self?.onSleepExpired?()');
  const stopped = reader.indexOf('self?.stop()', expired);
  assert.ok(expired >= 0 && stopped > expired);
});

test('Enlaces visibles se recorren con el selector sin alterar el texto ni las posiciones', () => {
  assert.match(reader, /let linkStarts: \[Int\]/);
  assert.match(reader, /NSRegularExpression\(pattern: urlPattern/);
  assert.match(reader, /body\.distance\(from: body\.startIndex, to: range\.lowerBound\)/);
  assert.match(reader, /case 8: boundaries = linkStarts/);
  assert.match(reader, /options\.append\(\(8, "Enlaces"\)\)/);
  assert.match(reader, /case \.increment: moveUnit\(1\)/);
  assert.match(reader, /case \.decrement: moveUnit\(-1\)/);
});

test('HTML y EPUB retienen enlaces estructurados sin desplazar los marcadores', () => {
  assert.match(formats, /private static func textLinks\(in html: String, extracted text: String,/);
  assert.match(formats, /textLinks = Self\.textLinks\(in: html, extracted: text, sourceURL: sourceURL\)/);
  assert.match(formats, /Self\.textLinks\(in: html, extracted: pageText, includeInternal: true\)/);
  assert.match(formats, /offset: baseOffset \+ link\.offset/);
  assert.match(reader, /var textLinks: \[NativeReaderTextLink\]\? = nil/);
  assert.match(reader, /textLinks: payload\.textLinks/);
  assert.match(reader, /if unit == 8/);
  assert.match(reader, /\(latest\.textLinks \?\? \[\]\)\.map/);
});

test('Un solo control de reproducción navega por un minuto y estructura DAISY', () => {
  assert.match(reader, /\(5, "Un minuto"\)/);
  assert.doesNotMatch(reader, /title: "Intervalo de tiempo"/);
  assert.match(reader, /private let timeStep = 60/);
  assert.match(reader, /TimeInterval\(direction \* timeStep\)/);
  assert.match(reader, /unit == 9 \|\| unit == 10/);
  assert.match(reader, /moveDaisyPoint\(direction, kind:/);
  assert.match(reader, /"Página DAISY"/);
  assert.match(reader, /"Referencia DAISY"/);
  assert.doesNotMatch(reader, /Button\("Pista anterior"\)/);
  assert.doesNotMatch(reader, /Button\("Pista siguiente"\)/);
});

test('Enlaces con etiquetas repetidas se guardan solo con correspondencia inequívoca', () => {
  assert.match(formats, /let linkCounts = Dictionary\(candidates\.map/);
  assert.match(formats, /offsets\.count == linkCounts\[title\]/);
  assert.match(formats, /consumed\[title, default: 0\]/);
  assert.match(formats, /cursor = range\.upperBound/);
});

test('EPUB resuelve destinos internos seguros y permite abrirlos con VoiceOver', () => {
  assert.match(formats, /private static func targetOffset\(fragment: String, html: String, text: String\)/);
  assert.match(formats, /pageOffsets\[targetPath\]/);
  assert.match(formats, /targetOffset: targetBase \+ target/);
  assert.match(reader, /var targetOffset: Int\? = nil/);
  assert.match(reader, /private func activateCurrentLink\(\)/);
  assert.match(reader, /let target = link\.targetOffset/);
  assert.match(reader, /\.accessibilityAction\(named: Text\("Abrir enlace actual"\)\)/);
});

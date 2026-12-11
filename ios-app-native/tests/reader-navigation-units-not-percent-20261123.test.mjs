import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const reader = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');
const part = (start, end) => reader.split(start)[1]?.split(end)[0] ?? '';

test('VoiceOver adjustable playback exposes the reached unit, never a percent', () => {
  const playback = part('private var playbackRow: some View {',
                        '@ViewBuilder\n    private var trackButtons');
  assert.match(playback, /[.]accessibilityValue[(]navigationAccessibilityValue[)]/);
  assert.match(playback, /case [.]increment: moveUnit[(]1[)]/);
  assert.match(playback, /case [.]decrement: moveUnit[(]-1[)]/);
  assert.doesNotMatch(playback, /por ciento|currentPercent|textPercent/);
  const accessibility = part('private var navigationAccessibilityValue: String {',
                             'private func textNavigationFeedback(');
  assert.match(accessibility, /navigationFeedback/);
  assert.match(accessibility, /Modo de navegación/);
  assert.doesNotMatch(accessibility, /percent|por ciento/);
});

test('each text unit announces the actual reached content rather than another unit', () => {
  const feedback = part('private func textNavigationFeedback(at offset: Int, unit: Int) -> String {',
                        'private func navigateText(to offset: Int, unit: Int) {');
  assert.match(feedback, /navigationOptions[.]first[(]where: [{$] /);
  assert.match(feedback, /if unit == 3, let page = textLayout[.]namedPages[.]first/);
  assert.match(feedback, /if [(]unit == 4 [|][|] unit == 7[)]/);
  assert.match(feedback, /textLayout[.]namedHeadings[.]first/);
  assert.match(feedback, /NativeReaderHeadingDisplay[.]title/);
  assert.match(feedback, /textLayout[.]nearbyOffset[(]offset, direction: 1, unit: unit[)]/);
  assert.match(feedback, /min[(]120, end - offset[)]/);
  assert.doesNotMatch(feedback, /percent|por ciento/);
});

test('text navigation keeps active speech and announces the mode without replaying the passage in VoiceOver', () => {
  const nav = part('private func navigateText(to offset: Int, unit: Int) {',
                   'private var excerpt: String {');
  assert.match(nav, /jump[(]to: offset, focusReader: false[)]/);
  assert.match(nav, /if wasPlaying \{[\s\S]*?Modo de navegación: %@[\s\S]*?\} else \{[\s\S]*?navigationFeedback = textNavigationFeedback[(]at: readingOffset, unit: unit[)]/);
  assert.match(nav, /if speech[.]isPaused \{ stopPlayback[(][)] \}/);
  assert.doesNotMatch(nav, /startTextSpeech[(]|playTrack[(]/);
  const move = part('private func moveUnit(_ direction: Int) {',
                    'private func moveDaisyPoint(');
  assert.match(move, /navigateText[(]to: next, unit: unit[)]/);
  assert.doesNotMatch(move, /navigationFeedback = MusicLocalized[.]format[(]"%@: %@"[^]*?unit == 4 [?] "Encabezado"/);
});

test('the artificial end position is not announced as an empty block or page', () => {
  const offset = part('func nearbyOffset(_ offset: Int, direction: Int, unit: Int) -> Int? {',
                      'func fragmentIndex(for offset: Int) -> Int {');
  assert.ok(offset.includes('boundaries.first(where: { $0 > offset && $0 < totalCharacters })'));
  assert.ok(offset.includes('boundaries.last(where: { $0 < offset && $0 < totalCharacters })'));
});

test('structural navigation retains DAISY chapter/page labels and minute feedback', () => {
  const move = part('private func moveUnit(_ direction: Int) {',
                    'private func moveDaisyPoint(');
  assert.match(move, /moveDaisyPoint[(]direction, kind: unit == 9 [?] "Página" : "Referencia"[)]/);
  assert.match(move, /moveDaisyPoint[(]direction, kind: "Capítulo"[)]/);
  assert.match(move, /skipReading[(]direction[)]/);
  assert.match(reader, /navigationFeedback = MusicLocalized[.]format[(]"%@: %@"[\s\S]*?NativeReaderHeadingDisplay[.]title[(]point[.]title/);
});

test('live playback flicks use exact current cursor and resume audio without restarting timer',()=>{
  const move=part('private func moveUnit(_ direction: Int) {','private func moveDaisyPoint(');
  assert.ok(move.indexOf('checkpointLiveTextPosition()') < move.indexOf('let unit = effectiveNavigationUnit'));
  const jump=part('private func jump(to offset: Int, focusReader: Bool = true) {','private func activateCurrentLink()');
  assert.match(jump,/if speech\.isPlaying \|\| speech\.isPaused \{[\s\S]*?startTextSpeech\(\)/);
  assert.match(jump,/if focusReader \{/);
  const daisy=part('private func moveDaisyPoint(','private func moveBetweenMarks(');
  assert.match(daisy,/let wasPlaying = speech\.isPlaying[\s\S]*?jumpToDaisy\(point, announce: false\)[\s\S]*?if wasPlaying \{[\s\S]*?sleepDeadline = previousDeadline[\s\S]*?play\(\)/);
  const audio=part('private func selectAudioLocation(','private func changeTrack(');
  assert.match(audio,/if resumeIfPlaying && wasPlaying \{[\s\S]*?sleepDeadline = previousDeadline[\s\S]*?play\(\)/);
  const value=part('private var navigationAccessibilityValue: String {','private func textNavigationFeedback(');
  assert.match(value,/if speech\.isPlaying \{ return navigationFailure \? navigationFeedback : "" \}/);
  const row=part('private var playbackRow: some View {','@ViewBuilder\n    private var trackButtons');
  assert.match(row,/guard speech\.isPlaying else \{ return \}/);
});

test('DAISY offers every real heading level, never missing levels or page targets',()=>{
  const options=part('private var navigationOptions:', 'private var effectiveNavigationUnit:');
  assert.match(options,/daisySections = [\s\S]*?\$0.kind != "Página" && \$0.kind != "Referencia"/);
  assert.match(options,/Set\(daisySections.map\(\\\.level\)\)\.filter\(\{ \(1\.\.\.6\)\.contains\(\$0\) \}\)\.sorted\(\)/);
  assert.match(options,/options.append\(\(10 \+ level, MusicLocalized.format\("Nivel %d", level\)\)\)/);
  const move=part('private func moveUnit(_ direction: Int) {','private func moveDaisyPoint(');
  assert.match(move,/if \(11\.\.\.16\).contains\(unit\) && !tracks.isEmpty[\s\S]*?moveDaisyPoint\(direction, kind: nil, level: unit - 10\)/);
  const target=part('private func moveDaisyPoint(','private func moveBetweenMarks(');
  assert.match(target,/level == nil \|\| point.level == level/);
  assert.match(target,/if wasPlaying \{[\s\S]*?play\(\)/);
  assert.match(target,/MusicLocalized.format\("Nivel %d", level\)/);
  for(const lang of ['en','fr','de','it','pt']) assert.ok(readFileSync(new URL('../Sources/'+lang+'.lproj/Localizable.strings',import.meta.url),'utf8').includes('"Nivel %d" = '));
});


test('five percentage points are an explicit navigation mode and absolute jump stays available in actions', () => {
    const options = part('private var navigationOptions:', 'private var effectiveNavigationUnit:');
    assert.ok(options.includes('options.append((17, readerPercentageStepLabel()))'));
    const move = part('private func moveUnit(_ direction: Int) {','private func moveDaisyPoint(');
    assert.ok(move.includes('if unit == 17'));
    assert.ok(move.includes('moveFivePercentagePoints(direction)'));
    const step = part('private func moveFivePercentagePoints','private func move(to percent:');
    assert.ok(step.includes('checkpointLiveTextPosition()'));
    assert.ok(step.includes('speech.audioPercent'));
    assert.ok(step.includes('live + (direction > 0 ? 5 : -5)'));
    assert.ok(reader.includes('Button("Ir a posición") { showAbsolutePosition = true }'));
    assert.ok(reader.includes('NativeAccessibleChoicePages(title: "Ir a posición", choices: Self.percentages'));
});

test('previous chapter moves before the current structural chapter for text and DAISY', () => {
    const text = part('func nearbyOffset(_ offset: Int, direction: Int, unit: Int) -> Int? {','func fragmentIndex(');
    assert.ok(text.includes('chapters.lastIndex(where: { $0 <= offset })'));
    assert.ok(text.includes('return chapters[current - 1]'));
    const daisy = part('private func moveDaisyPoint(','private func moveBetweenMarks(');
    assert.ok(daisy.includes('if kind == "Capítulo"'));
    assert.ok(daisy.includes('point.track < trackIndex || (point.track == trackIndex && (point.seconds ?? 0) <= currentTime)'));
    assert.ok(daisy.includes('current.map { $0 - 1 }'));
});

test('long voice menus use bounded non-lazy pages with reachable explicit next and previous controls', () => {
    const screens = readFileSync(new URL('../Sources/NativeScreens.swift', import.meta.url), 'utf8');
    const choices = screens.slice(screens.indexOf('struct NativeChoiceMenu: View'),screens.indexOf('/// A folder is derived'));
    assert.ok(choices.includes('choices.count > NativeAccessibleChoicePages.pageSize'));
    assert.ok(choices.includes('NativeAccessibleChoicePages(title: title, choices: choices, selectedIndex: $selectedIndex)'));
    assert.ok(choices.includes('static let pageSize = 12'));
    assert.ok(choices.includes('(choices.count + Self.pageSize - 1) / Self.pageSize'));
    assert.ok(choices.includes('ForEach(first..<last'));
    assert.ok(choices.includes('currentPage + 1 >= pageCount'));
    assert.ok(choices.includes('selectedIndex = index'));
    assert.ok(choices.includes('proxy.scrollTo("choice-page-heading"'));
    assert.doesNotMatch(choices,/LazyVStack/);
    const exportSheet = part('private var audioExportSheet: some View','private func exportText()');
    assert.match(exportSheet,/NativeChoiceMenu\(\s*title: "Voz", choices: labels/);
});

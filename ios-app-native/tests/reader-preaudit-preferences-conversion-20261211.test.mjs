import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../Sources/'+name,import.meta.url),'utf8');

test('common selector preference is persistent, opt-in and does not change model on switching',()=>{
    const s=read('NativeScreens.swift');
    const settings=read('NativeUpdatesSettings.swift');
    assert.ok(s.includes('@AppStorage("native-menu-adjustable-v1") private var adjustable = false'));
    assert.ok(settings.includes('@AppStorage("native-menu-adjustable-v1") private var adjustable = false'));
    assert.ok(s.includes('if adjustable {'));
    assert.ok(s.includes('case .increment: adjust(1)'));
    assert.ok(s.includes('case .decrement: adjust(-1)'));
    assert.ok(s.includes('if target != validIndex { selectedIndex = target }'));
    assert.ok(s.includes('choices.count > NativeAccessibleChoicePages.pageSize'));
    assert.ok(settings.includes('NativeMenuStyleSettings()'));
});

test('automatic pause bookmark does not disable position saving or erase marks',()=>{
    const s=read('NativeTifloLector.swift'), settings=read('NativeReaderSettings.swift');
    assert.ok(settings.includes('@AppStorage("native-reader-pause-bookmark-v1") private var pauseBookmark = true'));
    assert.equal((s.match(/if markPause && \(UserDefaults.standard.object\(forKey: "native-reader-pause-bookmark-v1"\) as\? Bool \?\? true\)/g)||[]).length,2);
    assert.ok(s.includes('library.saveTextPosition(document, offset: readingOffset, markPause: markPause)'));
    assert.ok(s.includes('library.saveAudioPosition(document, track: trackIndex, percent: currentPercent,'));
});

test('conversion task belongs to app owner, captures settings, publishes validated result before sharing',()=>{
    const s=read('NativeTifloLector.swift');
    const owner=s.slice(s.indexOf('final class NativeReaderAudioConversionOwner'),s.indexOf('private func nativeConversionStatusText'));
    const reader=s.slice(s.indexOf('struct NativeReadingScreen: View'));
    assert.ok(owner.includes('static let shared = NativeReaderAudioConversionOwner()'));
    assert.ok(owner.includes('private var task: Task<Void,Never>?'));
    assert.ok(owner.includes('UserDefaults.standard.set("running",forKey:Self.recordKey)'));
    assert.ok(owner.includes('if old == "running"'));
    assert.ok(owner.includes('beginBackgroundTask'));
    assert.match(owner, /private func expireConversion\(_ id: UUID\) \{\s+guard activeConversionID == id, busy else \{ return \}[\s\S]*?cancel\(\)/);
    assert.ok(owner.includes('self?.expireConversion(id)'));
    assert.ok(owner.includes('self.expireConversion(conversionID)'));
    assert.ok(owner.indexOf('try await library.importFile')<owner.indexOf('savedURL = persistentURL'));
    assert.ok(owner.includes('settings.authorizationStatus == .authorized'));
    assert.ok(reader.includes('audioConversion.start(bookID:document.id'));
    assert.ok(reader.includes('Button("Cerrar") { showAudioExport = false }'));
    assert.ok(!reader.includes('@State private var audioExportTask'));
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const source = readFileSync(new URL('../Sources/NativeTifloLector.swift', import.meta.url), 'utf8');
test('reader lifecycle is split into typed views without duplicating playback events', () => {
    const start = source.indexOf('private var readerOpeningLifecycle: some View');
    assert.ok(start >= 0);
    const lifecycle = source.slice(start);
    for (const [view, parent] of [
        ['readerOpeningLifecycle','readerWithSheets'],
        ['readerSettingsLifecycle','readerOpeningLifecycle'],
        ['readerProgressLifecycle','readerSettingsLifecycle'],
        ['readerInterruptionLifecycle','readerProgressLifecycle'],
        ['readerTimerLifecycle','readerInterruptionLifecycle'],
        ['body','readerTimerLifecycle']
    ]) assert.ok(lifecycle.includes('var '+view+': some View {\n        '+parent));
    const ordered = ['.onAppear {', '.onChange(of: sleepIndex)', '.onReceive(speech.$textPercent)', '.onReceive(speech.$textCharacterOffset)', '.onChange(of: speech.systemSpeechInterruption)', '.onChange(of: scenePhase)', '.onReceive(Timer.publish(every: 1,', '.onDisappear {', '.accessibilityAction(.magicTap)'];
    const button = source.split('private var playbackRow: some View')[1].split('private var trackButtons')[0];
    assert.match(button, /\.accessibilityFocused\(\$playbackButtonFocused\)\s*\.task\(id: readerIsVisible\)/);
    assert.equal(button.split('.task(id: readerIsVisible)').length,2);
    assert.doesNotMatch(lifecycle, /didApplyOpeningMode = true/);
    let last = -1;
    for (const marker of ordered) {
        const index = lifecycle.indexOf(marker);
        assert.ok(index > last, marker);
        assert.equal(lifecycle.split(marker).length,2,marker);
        last = index;
    }
});

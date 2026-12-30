import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const source = readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/ReaderNeuralCatalogScreen.kt', import.meta.url), 'utf8');
const screen = source.slice(source.indexOf('internal fun ReaderNeuralCatalogScreen('), source.indexOf('/** Explicit confirmation carries'));

test('engine entry is generated from the catalog and detail filters only the selected engine', () => {
    assert.match(screen, /catalog\.engines\.filter \{ engine -> catalog\.voices\.any \{ it.engine == engine.id \} \}/);
    assert.match(screen, /selectedEngineId = engine.id/);
    assert.match(screen, /Text\(engine.name\)/);
    assert.match(screen, /catalog\.filtered\(selected\)\.filter \{ it.engine == activeEngine.id \}/);
    assert.match(screen, /val engineVoices = catalog\?\.voices\?\.filter \{ it.engine == activeEngine\?\.id \}/);
    assert.match(screen, /val tags = engineVoices.map \{ it.locale \}/);
    assert.match(screen, /ReaderCompactChoice\(/);
});
test('back exits engine detail first, restores root list state and stops preview', () => {
    assert.match(screen, /fun goBack\(\) \{\s*preview.stop\(\)\s*if \(selectedEngineId != null\) \{\s*selectedEngineId = null\s*selected = ""\s*\} else onBack\(\)/);
    assert.match(screen, /BackHandler \{ goBack\(\) \}/);
    assert.match(screen, /state = if \(activeEngine == null\) rootListState else engineListState/);
    assert.match(screen, /paneTitle = pane/);
});
test('navigation does not bypass approval, runtime, preview or maintenance gates', () => {
    assert.match(screen, /if\(Build.VERSION.SDK_INT>=26 && installer!=null && installer\.approved\(voice.id\) && state!=null\)/);
    assert.match(screen, /!maintenanceBusy && \(selectedInstallVoice==null \|\| selectedInstallVoice==voice.id\)/);
    assert.match(screen, /if\(Build.VERSION.SDK_INT>=26 && installer!=null && installer\.canPreview\(voice.id\)\)/);
    assert.match(screen, /if\(state\?\.phase==ReaderNeuralInstallPresentation\.Phase\.INSTALLED\)/);
    assert.match(screen, /preview\.playLocal\(voice,installer,onBeforePreview\)/);
    assert.match(screen, /catalog\.approvedPreview\(voice\) == null/);
    assert.match(screen, /installer\?\.hasApprovals\(\)\s*!=\s*true/);
    assert.match(screen, /ReaderNeuralStorageControls\(summary,language,selectedInstallVoice==null && !maintenanceBusy/);
    assert.match(screen, /installer\?\.pauseOnExit\(\)/);
});

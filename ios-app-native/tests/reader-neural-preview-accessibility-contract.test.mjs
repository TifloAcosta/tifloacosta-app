// Also run the shared final evidence tests in the existing iOS contract job.
import "../../test/reader-neural-preview-final-evidence.test.mjs";
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
const s=readFileSync(new URL("../Sources/ReaderNeuralCatalogScreen.swift",import.meta.url),"utf8");
test("neural preview keeps one labelled control per voice, including the stop action",()=>{
  assert.match(s,/ForEach\(voices\)/);
  assert.match(s,/if preview\.activeVoice == voice\.id \{ preview\.stop\(\) \}/);
  assert.match(s,/tr\(preview\.activeVoice == voice\.id \? 6 : 5\) \+ ": " \+ name/);
  assert.match(s,/Escuchar muestra generada por IA/);
});
test("neural preview lifecycle, interruptions and integrity guards remain connected to native playback",()=>{
  assert.match(s,/AVAudioSession\.interruptionNotification/);
  assert.match(s,/\.oldDeviceUnavailable \{ preview\.stop\(\) \}/);
  assert.match(s,/\.onDisappear \{ preview\.stop\(\);\s*installer\.pauseOnExit\(\) \}/);
  assert.match(s,/scenePhase\) \{ _, phase in if phase != \.active \{ preview\.stop\(\);\s*installer\.pauseOnExit\(\) \}/);
  assert.ok(s.indexOf("catalog.verifySample(bytes, for: voice)")<s.indexOf("AVAudioPlayer(data: bytes)"));
  assert.match(s,/completionHandler\(nil\)/);
  assert.match(s,/Content-Encoding/);
});

test("neural catalog can be opened from general reader settings in release and internal beta builds",()=>{
  const settings=readFileSync(new URL("../Sources/NativeReaderSettings.swift",import.meta.url),"utf8");
  const link=settings.slice(settings.indexOf("private struct NativeReaderNeuralCatalogLink"),settings.indexOf("struct NativeReaderAudioSettingsScreen"));
  assert.match(link,/ReaderNeuralCatalogScreen\(\)/);
  assert.match(link,/tiflo\.reader\.neural\.catalog/);
  const general=settings.slice(settings.indexOf("struct NativeReaderSettingsScreen: View"));
  assert.match(general,/NativeReaderNeuralCatalogLink\(\)/);
  assert.doesNotMatch(general,/#if DEBUG/);
  assert.doesNotMatch(settings.slice(settings.indexOf("struct NativeReaderAudioSettingsScreen"),settings.indexOf("struct NativeReaderVisualSettingsScreen")),/#if DEBUG/);
  const manifest=readFileSync(new URL("../Sources/ReaderNeuralApprovedManifest.swift",import.meta.url),"utf8");
  assert.match(manifest,/#else\s+return compile\(\[\]\)/);
});

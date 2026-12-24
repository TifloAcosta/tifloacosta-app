import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
const s=readFileSync(new URL("../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/ReaderNeuralCatalogScreen.kt",import.meta.url),"utf8");
test("neural preview control remains in the same keyed voice row and offers an accessible stop action",()=>{
  assert.match(s,/items\(voices,key = \{ it\.id \}\)/);
  assert.match(s,/if \(preview\.activeVoice == voice\.id\) preview\.stop\(\)/);
  assert.match(s,/tr\(if \(preview\.activeVoice == voice\.id\) 6 else 5\) \+ ": " \+ name/);
  assert.match(s,/Escuchar muestra generada por IA/);
});
test("neural preview stops on navigation, lifecycle, audio focus loss and verifies bytes before preparing",()=>{
  assert.match(s,/BackHandler \{ goBack\(\) \}/);
  assert.match(s,/TextButton\(onClick = \{ goBack\(\) \}\)/);
  assert.match(s,/fun goBack\(\) \{\s*preview.stop\(\)\s*if \(selectedEngineId != null\) \{\s*selectedEngineId = null\s*selected = ""\s*\} else onBack\(\)/);
  assert.match(s,/Lifecycle\.Event\.ON_STOP\)\s*\{\s*preview\.stop\(\);[^}]*pauseOnExit\(\)/);
  assert.match(s,/onDispose \{ lifecycle\.removeObserver\(observer\); preview\.stop\(\);[^}]*pauseOnExit\(\)/);
  assert.match(s,/change != AudioManager\.AUDIOFOCUS_GAIN\) stop\(\)/);
  assert.ok(s.indexOf("catalog.verifySample(it,voice)")<s.indexOf("p.prepareAsync()"));
  assert.match(s,/instanceFollowRedirects = false/);
  assert.match(s,/contentEncoding\.equals\("identity",ignoreCase = true\)/);
});

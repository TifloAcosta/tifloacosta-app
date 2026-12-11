import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = f => readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');
test('conversion checkpoint is private, atomic and identity-bound',()=>{
 const s=read('NativeReaderConversionCheckpoint.swift');
 assert.match(s, /isExcludedFromBackup = true/);
 assert.match(s, /completeFileProtectionUntilFirstUserAuthentication/);
 assert.match(s, /Data\(SHA256.hash\(data: wav\)\) \+ wav/);
 assert.match(s, /Data\(bytes.prefix\(32\)\) == Data\(SHA256.hash\(data: wav\)\)/);
 assert.match(s, /if remote && fm.fileExists\(atPath: marker.path\) \{ throw Failure.uncertain \}/);
 assert.ok(s.indexOf('Self.write(Data([1]), to: marker)') < s.indexOf('let wav = try await synthesize()'));
});
test('all supported synthesis paths use the owner-scoped checkpoint',()=>{
 const s=read('NativeGeminiAudioExport.swift'), owner=read('NativeTifloLector.swift');
 assert.match(s,/checkpoint.render\(text: text, voice: voice\)/);
 assert.match(s,/checkpoint.render\(text: text, voice: "neural"\)/);
 assert.match(owner,/NativeConversionCheckpointContext\.\$current\.withValue\(checkpoint\)/);
 assert.match(owner,/ReaderNeuralSelection.encode\(ReaderNeuralPreferenceStore\(\).effective\(book: bookID\)\)/);
 assert.match(owner,/remote: !useLocal && engine == \.gemini/);
 assert.match(owner,/case \.uncertain: status = nativeCheckpointCopy\(6\)/);
 assert.match(owner,/Button\(nativeCheckpointCopy\(1\), role: \.destructive\) \{ conversion.manageCheckpoint\(discard: false\) \}/);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
const get = p => fs.readFileSync(new URL('../'+p,import.meta.url),'utf8');

test('dedicated internal neural registry stays fail-closed and does not reuse synthetic IDs',()=>{
  const manifest=get('Sources/ReaderNeuralApprovedManifest.swift');
  const registry=get('NeuralRuntimeCandidate/ReaderNeuralInternalBetaRegistry.swift');
  assert.match(manifest,/#if TIFLO_NEURAL_INTERNAL_BETA && TIFLO_NEURAL_JOINT_DIAGNOSTIC/);
  assert.match(manifest,/#error\("Internal beta must not resolve the isolated diagnostic registry"\)/);
  assert.match(registry,/#if TIFLO_NEURAL_INTERNAL_BETA/);
  for(const key of ['com.tifloacosta.app','1.7.3','Probadores TifloAcosta','internal-testflight','reader-neural-internal-evidence','reviewed-internal']) assert.ok(registry.includes(key),key);
  assert.match(registry,/ReaderNeuralApprovedManifest\.compile\(records\)/);
  assert.doesNotMatch(registry,/ReaderNeuralJointDiagnosticRegistry\.manifest\(/);
  assert.match(registry,/records\.count == 98/);
  assert.match(registry,/additionalPackageLicenses\.count == group\.packages\.count/);
});
test('no active project enables the new release flag or bundles a placeholder approval',()=>{
  for(const path of ['project.yml','NeuralRuntimeCandidate/prepare-project.py','NeuralDiagnostics/prepare-joint-neural-project.py']) {
    assert.ok(!get(path).includes('TIFLO_NEURAL_INTERNAL_BETA'),path);
  }
  assert.ok(!fs.existsSync(new URL('../NeuralRuntimeCandidate/reader-neural-internal-evidence.json',import.meta.url)));
});

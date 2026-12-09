import test from 'node:test';
import assert from 'node:assert/strict';
import {bundledInstallApprovals,installationGate} from '../shared/reader-neural-install-policy.mjs';
const fixture={"distributionApproved":true,"localRuntimeValidated":true,"generalReadingApproved":true,"licenseApproved":true,"offline":true,"additionalCost":false,"platforms":["ios","android"],"artifacts":[{"name":"model.onnx","sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","bytes":1024,"kind":"model-data","licenseApproved":true,"url":"https://example.invalid/releases/v1/model.onnx","immutablePin":true}]};
const d={platform:'ios',runtimeCompatible:true};
test('current production approvals are empty',()=>{assert.equal(Object.keys(bundledInstallApprovals).length,0);assert.equal(installationGate('kokoro:ef_dora',bundledInstallApprovals,d,999999999).allowed,false);});
test('synthetic approved model gate',()=>{assert.equal(installationGate('v',{v:fixture},d,2048).allowed,true);assert.equal(installationGate('v',{v:fixture},d,1023).reason,'insufficient-space');});
test('missing fidelity or runtime validation blocks installation',()=>{assert.equal(installationGate('v',{v:{...fixture,generalReadingApproved:false}},d,2048).allowed,false);assert.equal(installationGate('v',{v:fixture},{...d,runtimeCompatible:false},2048).allowed,false);});
test('reject unsafe or duplicate artifacts and non-HTTPS',()=>{const f=fixture.artifacts[0];for(const artifacts of [[{...f,name:'preview.wav'}],[{...f,name:'../model.onnx'}],[f,f],[{...f,url:'http://example.invalid/model.onnx'}],[{...f,sha256:'bad'}]])assert.equal(installationGate('v',{v:{...fixture,artifacts}},d,4096).allowed,false);});

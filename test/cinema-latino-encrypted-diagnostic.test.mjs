import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,privateDecrypt,createDecipheriv,constants} from 'node:crypto';
import {encryptReport} from '../scripts/cinema-latino-encrypted-diagnostic.mjs';
test('report is encrypted and round-trips with the private recipient key only',()=>{
  const {publicKey,privateKey}=generateKeyPairSync('rsa',{modulusLength:2048});
  const report={unresolved:[{location:['Root','Private example'],targetKind:'folder'}]};
  const raw=encryptReport(report,publicKey);
  assert.doesNotMatch(raw,/Private example|location|Root/);
  const e=JSON.parse(raw);
  const key=privateDecrypt({key:privateKey,padding:constants.RSA_PKCS1_OAEP_PADDING,oaepHash:'sha256'},Buffer.from(e.wrapped,'base64'));
  const decipher=createDecipheriv('aes-256-gcm',key,Buffer.from(e.iv,'base64'));
  decipher.setAAD(Buffer.from('audesc-latino-diagnostic-v1'));
  decipher.setAuthTag(Buffer.from(e.tag,'base64'));
  assert.deepEqual(JSON.parse(Buffer.concat([decipher.update(Buffer.from(e.ciphertext,'base64')),decipher.final()]).toString()),report);
  assert.notEqual(encryptReport(report,publicKey),raw);
});

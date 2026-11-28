// One-off encrypted report, no publication, no target IDs, no media downloads.
import { readFile } from 'node:fs/promises';
import { createCipheriv, publicEncrypt, randomBytes, constants, createPublicKey } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { resolve } from 'node:path';
import { buildIndex, makeListPage } from './cinema-central-index.mjs';
export function encryptReport(report, publicKey) {
  const key = randomBytes(32), iv = randomBytes(12);
  const cipher = createCipheriv('aes-256-gcm', key, iv);
  const aad = Buffer.from('audesc-latino-diagnostic-v1');
  cipher.setAAD(aad);
  const ciphertext = Buffer.concat([cipher.update(JSON.stringify(report),'utf8'),cipher.final()]);
  const wrapped = publicEncrypt({key:publicKey,padding:constants.RSA_PKCS1_OAEP_PADDING,oaepHash:'sha256'},key);
  key.fill(0);
  return JSON.stringify({schema:1,wrapped:wrapped.toString('base64'),iv:iv.toString('base64'),
    tag:cipher.getAuthTag().toString('base64'),ciphertext:ciphertext.toString('base64')});
}
async function main() {
  const key = process.env.TIFLO_CINEMA_SERVER_DRIVE_KEY;
  if (!key || !/^AIza[A-Za-z0-9_-]{20,}$/.test(key)) throw Error('Missing credential');
  const publicKey = createPublicKey(await readFile(process.env.TIFLO_DIAGNOSTIC_PUBLIC_KEY,'utf8'));
  const config = JSON.parse(await readFile(process.env.TIFLO_CINEMA_INDEX_CONFIG,'utf8'));
  let report=null, pages=0, requests=0;
  const unresolved=[];
  const client=await makeListPage(key,{onRequest:()=>requests++});
  try {
    await buildIndex({sourceID:'audesc-latino',root:config['audesc-latino'],
      listPage:async (...args)=>{const page=await client(...args);pages++;return page},
      onShortcutReport:r=>{report=r},onUnresolvedShortcut:r=>unresolved.push(r)});
  } catch(error) {
    if(error?.message!=='Unresolved shortcut; publisher scope must be confirmed' || !report) throw error;
  }
  if(!report || unresolved.length!==report.outsideOrMissing+report.invalid) throw Error('Incomplete diagnostic');
  const envelope=encryptReport({sourceID:'audesc-latino',generatedAt:new Date().toISOString(),report,unresolved},publicKey);
  const encoded=Buffer.from(envelope).toString('base64');
  const chunks=encoded.match(/.{1,512}/g);
  // Only ciphertext in logs. No names, paths, identifiers, private key or server key.
  for(let i=0;i<chunks.length;i++) console.log('AUDESC_ENCRYPTED_REPORT '+(i+1)+'/'+chunks.length+' '+chunks[i]);
  console.log(JSON.stringify({report,pages,requests,encrypted:true,publication:false}));
}
if(process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  main().catch(()=>{console.error('Encrypted diagnostic failed; no plaintext report emitted');process.exitCode=1;});
}

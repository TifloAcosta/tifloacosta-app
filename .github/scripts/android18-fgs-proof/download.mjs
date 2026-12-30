// Download only the private, Google-generated testing splits for an already
// serving version. Official Generated APKs API; do not modify any APK, signing,
// protection setting, tester list or release. Never retain APKs as artifacts.
import { writeFile, mkdir } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { createGoogleAccessToken } from '../../../mobile/scripts/google-play-release.mjs';
const api=Number(process.argv[2]);
if(![34,35].includes(api)) throw Error('Expected emulator API 34 or 35');
const credentials=JSON.parse(process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON || 'null');
if (!credentials) throw Error('Google Play service account missing');
const token=await createGoogleAccessToken(credentials);
const base='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/com.tifloacosta.app/generatedApks/26';
const get=async(url,accept='application/json')=>{
  const response=await fetch(url,{headers:{Authorization:'Bearer '+token,Accept:accept}});
  if(!response.ok) throw Error('Generated APK request failed: HTTP '+response.status);
  return response;
};
const list=await(await get(base)).json();
const options=(list.generatedApks||[]).filter(x=>x.unprotectedGeneratedSplitApks?.length);
if(options.length!==1) throw Error('Expected a unique Google-signed development split set for code 26');
const entry=options[0];
const apks=entry.unprotectedGeneratedSplitApks.filter(x=>x.moduleName==='base');
const variants=entry.targetingInfo?.variant || [];
const names=['','config.x86_64','config.xxhdpi','config.en'];
const candidates=variants.map(v=>{
  const min=Number(v.targeting?.sdkVersionTargeting?.value?.[0]?.min ?? 0);
  const items=names.map(name=>apks.filter(x=>Number(x.variantId)===Number(v.variantNumber)&&String(x.splitId||'')===name));
  return {id:v.variantNumber,min,items};
}).filter(v=>v.min<=api&&v.items.every(x=>x.length===1)).sort((a,b)=>b.min-a.min);
if(!candidates.length || (candidates.length>1&&candidates[0].min===candidates[1].min))
  throw Error('No unique compatible x86_64 test variant; review actual targeting before retrying');
const chosen=candidates[0];
const folder=process.env.RUNNER_TEMP+'/fgs26-package';
await mkdir(folder,{recursive:true});
console.log('Google-generated private testing variant '+chosen.id+'; SDK min '+chosen.min+'; emulator API '+api);
for(let i=0;i<names.length;i++){
  const item=chosen.items[i][0];
  const response=await get(base+'/downloads/'+encodeURIComponent(item.downloadId)+':download?alt=media','application/octet-stream');
  const data=Buffer.from(await response.arrayBuffer());
  if(data.length<1024||data.toString('ascii',0,2)!=='PK') throw Error('Not an APK');
  const file=names[i]||'base';
  await writeFile(folder+'/'+file+'.apk',data,{mode:0o600});
  console.log(file+' SHA-256 '+createHash('sha256').update(data).digest('hex'));
}
const cert=String(entry.certificateSha256Hash||'').replace(/:/g,'').trim();
const hex=/^[0-9a-f]{64}$/i.test(cert)?cert.toLowerCase():Buffer.from(cert,'base64').toString('hex');
if(!/^[0-9a-f]{64}$/.test(hex))throw Error('Missing or invalid expected Google signing certificate digest');
await writeFile(folder+'/certificate.txt',hex+'\n',{mode:0o600});

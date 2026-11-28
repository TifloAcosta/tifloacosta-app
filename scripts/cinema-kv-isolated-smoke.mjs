// Temporary synthetic pair only. Never touch the actual active-pair or publish media metadata.
import {randomUUID} from 'node:crypto';
import {publishPair} from './cinema-central-index-publish.mjs';
const {CLOUDFLARE_ACCOUNT_ID:account,TIFLO_CINEMA_KV_NAMESPACE:namespace,TIFLO_CINEMA_KV_TOKEN:token,TIFLO_CINEMA_INDEX_PUBLISH:enabled}=process.env;
const hex=/^[a-f0-9]{32}$/;
if(!hex.test(account??'')||!hex.test(namespace??'')||!token||enabled==='enabled')throw Error('Missing isolated test configuration or publication enabled');
const base='https://api.cloudflare.com/client/v4/accounts/'+account+'/storage/kv/namespaces/'+namespace;
const headers={Authorization:'Bearer '+token,'Cache-Control':'no-cache'};
const call=(url,method='GET',body)=>fetch(url,{method,headers,body,redirect:'error',signal:AbortSignal.timeout(30000)});
const check=await call(base);
if(!check.ok)throw Error('Namespace verification failed');
const meta=await check.json();
if(meta.success!==true||meta.result?.id!==namespace||meta.result?.title!=='tifloacosta-cinema-index')throw Error('Unexpected namespace');
const prefix='preflight/'+randomUUID()+'/';
const touched=new Set();
let reads=0,writes=0,deletes=0,edition=1;
function keyURL(key,ttl=false){
  if(key!=='active-pair'&&!/^[a-f0-9]{32}\/(audesc-es|audesc-latino)$/.test(key))throw Error('Unexpected isolated key');
  return base+'/values/'+encodeURIComponent(prefix+key)+(ttl?'?expiration_ttl=1200':'');
}
async function getBytes(key){
  reads++;
  const r=await call(keyURL(key));
  if(r.status===404)return null;
  if(!r.ok)throw Error('Temporary read failed');
  return Buffer.from(await r.arrayBuffer());
}
async function get(key){const v=await getBytes(key);return v===null?null:JSON.parse(v);}
async function put(key,value){
  touched.add(key);
  writes++;
  const r=await call(keyURL(key,true),'PUT',value);
  if(!r.ok||(await r.json()).success!==true)throw Error('Temporary write failed');
}
async function remove(key){
  deletes++;
  const r=await call(keyURL(key),'DELETE');
  if(!r.ok&&r.status!==404)throw Error('Temporary cleanup failed');
}
const expectedRoots={'audesc-es':'fixture_root_es','audesc-latino':'fixture_root_latino'};
const now=Date.now();
const options={read:sourceID=>Buffer.from(JSON.stringify({schema:1,sourceID,rootID:expectedRoots[sourceID],complete:true,generatedAt:new Date(now).toISOString(),hits:[{edition}]})),get,getBytes,put,remove,expectedRoots,now};
let verified=false,rollback=false,cleanup=false;
try{
  if(await get('active-pair')!==null)throw Error('Temporary prefix collision');
  await publishPair(options);
  const old=await get('active-pair');
  if(!/^[a-f0-9]{32}$/.test(old?.current??''))throw Error('Synthetic pointer missing');
  edition=2;
  let injected=false;
  try{await publishPair({...options,put:async(key,value)=>{
    if(key.endsWith('/audesc-latino')){injected=true;throw Error('Simulated second write failure');}
    await put(key,value);
  }});}catch(e){if(!injected||e.message!=='Simulated second write failure')throw e;}
  rollback=injected&&(await get('active-pair'))?.current===old.current;
  if(!rollback)throw Error('Pointer rollback failed');
  await publishPair(options);
  const next=await get('active-pair');
  verified=next?.previous===old.current&&next?.current!==old.current;
  if(!verified)throw Error('Synthetic pair verification failed');
}finally{
  const result=await Promise.allSettled([...touched].map(remove));
  cleanup=result.every(x=>x.status==='fulfilled');
  console.log(JSON.stringify({syntheticOnly:true,publication:false,verified,rollback,cleanup,reads,writes,deletes,expirySeconds:1200}));
  if(!cleanup)throw Error('Temporary cleanup incomplete; expiry configured');
}

import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { gzipSync } from 'node:zlib';

const sources = ['audesc-es', 'audesc-latino'];
const hour = 3600000;
const versionID = /^[a-f0-9]{32}$/;
const idOK = id => typeof id === 'string' && /^[A-Za-z0-9_-]{10,200}$/.test(id);

// KV visibility is eventually consistent, including previously cached misses.
// Read only; never retry the write on a stale read, and bound total waiting.
export async function awaitKVVisibility(read, matches, {delays=[1000,2000,4000,8000,15000,20000,20000,20000],sleep=ms=>new Promise(r=>setTimeout(r,ms)),message='KV readback mismatch'}={}) {
  for(let attempt=0;attempt<=delays.length;attempt++){
    if(attempt)await sleep(delays[attempt-1]);
    const value=await read();
    if(matches(value))return value;
  }
  throw Error(message);
}
export async function publishPair({read, get, getBytes, put, remove, expectedRoots, now = Date.now(), visibility={}}) {
  if(typeof getBytes !== 'function' || !sources.every(source=>idOK(expectedRoots?.[source])) ||
     expectedRoots['audesc-es']===expectedRoots['audesc-latino']) throw Error('Approved distinct roots required');
  const payload = await Promise.all(sources.map(async source => {
    const json = Buffer.from(await read(source));
    if (json.length > 64 * 1024 * 1024) throw Error('Index exceeds iOS capacity');
    const index = JSON.parse(json);
    const date = Date.parse(index.generatedAt);
    if (index.schema !== 1 || index.sourceID !== source || index.rootID !== expectedRoots[source] || index.complete !== true ||
        !(date <= now && now - date < hour) || !Array.isArray(index.hits) || !index.hits.length) {
      throw Error('Invalid or stale catalogue');
    }
    const compressed = gzipSync(json);
    if (compressed.length > 25 * 1024 * 1024) throw Error('Compressed index exceeds KV capacity');
    return compressed;
  }));
  const digest = createHash('sha256');
  for (const value of payload) digest.update(value);
  const version = digest.digest('hex').slice(0,32);
  const active = await get('active-pair');
  if(active !== null && (!versionID.test(active?.current ?? '') ||
      (active.previous !== undefined && (!versionID.test(active.previous) || active.previous===active.current)))) {
    throw Error('Invalid active pair pointer');
  }
  // Serialize publishers. Verify the actual compressed bytes through the KV API
  // before making the pointer visible. A failed stage leaves the old pointer intact.
  for (const [index, source] of sources.entries()) {
    const key=version+'/'+source;
    if(active?.current !== version) await put(key,payload[index]);
    await awaitKVVisibility(()=>getBytes(key), stored=>stored!=null && Buffer.from(stored).equals(payload[index]),
      {...visibility,message:'Staged catalogue readback mismatch'});
  }
  if(active?.current===version) return payload.map(value => value.length);
  const next={current:version, previous:active?.current};
  await put('active-pair', JSON.stringify(next));
  // Do not clean up any older generation until the new pointer is visible.
  // If verification times out, the write may still propagate: retain all data.
  await awaitKVVisibility(()=>get('active-pair'),
    value=>value?.current===next.current && value?.previous===next.previous,
    {...visibility,message:'Active pair visibility not confirmed; older data retained'});
  if (/^[a-f0-9]{32}$/.test(active?.previous ?? '') && active.previous !== version) {
    await Promise.allSettled(sources.map(source => remove(active.previous + '/' + source)));
  }
  return payload.map(value => value.length);
}

async function main() {
  const {CLOUDFLARE_ACCOUNT_ID:account, TIFLO_CINEMA_KV_NAMESPACE:namespace,
    TIFLO_CINEMA_KV_TOKEN:token, TIFLO_CINEMA_INDEX_OUTPUT:output, TIFLO_CINEMA_INDEX_CONFIG:configPath} = process.env;
  if (!/^[a-f0-9]{32}$/.test(account ?? '') || !/^[a-f0-9]{32}$/.test(namespace ?? '') ||
      !token || !output || !configPath) throw Error('Missing dedicated publication configuration');
  const config=JSON.parse(await readFile(configPath,'utf8'));
  const expectedRoots=Object.fromEntries(sources.map(source=>[source,config[source]?.id]));
  const base='https://api.cloudflare.com/client/v4/accounts/'+account+'/storage/kv/namespaces/'+namespace;
  const check=await fetch(base,{headers:{Authorization:'Bearer '+token,'Cache-Control':'no-cache'},redirect:'error',signal:AbortSignal.timeout(30000)});
  if(!check.ok)throw Error('Dedicated namespace verification failed');
  const metadata=await check.json();
  if(metadata.success!==true || metadata.result?.id!==namespace || metadata.result?.title!=='tifloacosta-cinema-index')throw Error('Unexpected namespace');
  const request = (key, method, body) => fetch(
    base + '/values/' + encodeURIComponent(key), {
      method, headers:{Authorization:'Bearer ' + token,'Cache-Control':'no-cache'}, body,
      redirect:'error', signal:AbortSignal.timeout(30000)
    });
  const get = async key => {
    const response = await request(key, 'GET');
    if (response.status === 404) return null;
    if (!response.ok) throw Error('KV pointer unavailable');
    return response.json();
  };
  const getBytes = async key => {
    const response=await request(key,'GET');
    if(response.status===404)return null;
    if(!response.ok)throw Error('KV readback unavailable');
    return Buffer.from(await response.arrayBuffer());
  };
  const put = async (key, body) => {
    const response = await request(key, 'PUT', body);
    if (!response.ok || (await response.json()).success !== true) throw Error('KV publication refused');
  };
  const remove = async key => {
    const response = await request(key, 'DELETE');
    if (!response.ok) throw Error('KV cleanup refused');
  };
  const bytes = await publishPair({read:source=>readFile(resolve(output, source + '.json')), get, getBytes, put, remove, expectedRoots});
  console.log(JSON.stringify({compressedBytes:bytes}));
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  main().catch(() => { console.error('Catalogue pair publication failed'); process.exitCode = 1; });
}

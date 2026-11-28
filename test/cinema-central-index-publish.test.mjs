import assert from 'node:assert/strict';
import test from 'node:test';
import {gunzipSync} from 'node:zlib';
import worker, {createWorker} from '../cinema-index-worker/index.mjs';
import {publishPair,awaitKVVisibility} from '../scripts/cinema-central-index-publish.mjs';
const expectedRoots={'audesc-es':'fixture_root_es','audesc-latino':'fixture_root_latino'};

test('publishes gzip as a pair and retains the active version after a failed update', async () => {
  const storage = new Map();
  const request = new Request('https://tifloacosta.com/multicines-indice/audesc-es.json');
  const env = {CINEMA_INDEX:{get(key, type) {
    const value = storage.get(key);
    if (!value) return null;
    return type === 'json' ? JSON.parse(value) : new Response(value).body;
  }}};
  let edition = 1;
  const now = Date.now();
  const options = {
    now, expectedRoots, getBytes:key=>storage.get(key)??null,
    read: sourceID => Buffer.from(JSON.stringify({
      schema:1, sourceID, rootID:expectedRoots[sourceID], complete:true, generatedAt:new Date(now).toISOString(),
      hits:[{edition}]
    })),
    get: key => JSON.parse(storage.get(key) ?? 'null'),
    put: (key, value) => storage.set(key, value),
    remove: key => storage.delete(key)
  };
  assert.equal((await worker.fetch(request, env)).status, 503);
  await publishPair(options);
  const current = storage.get('active-pair');
  edition = 2;
  await assert.rejects(publishPair({...options, put(key, value) {
    if (key.endsWith('/audesc-latino')) throw Error('simulated failure');
    storage.set(key, value);
  }}), /simulated failure/);
  assert.equal(storage.get('active-pair'), current);
  await publishPair(options);
  const pair = JSON.parse(storage.get('active-pair'));
  storage.delete(pair.current + '/audesc-latino');
  const response = await worker.fetch(request, env);
  assert.equal(response.headers.get('Content-Encoding'), 'gzip');
  const fallback = JSON.parse(gunzipSync(Buffer.from(await response.arrayBuffer())));
  assert.equal(fallback.hits[0].edition, 1);
});

test('short-lived edge cache avoids KV reads, uses canonical paths and never caches fallback or errors', async()=>{
  const storage=new Map(), cached=new Map(), pending=[];
  let reads=0, writes=0, failCache=false, edition=1;
  const edge={
    async match(key){ if(failCache) throw Error('cache unavailable'); return cached.get(key.url)?.clone(); },
    async put(key,response){ writes++; cached.set(key.url,response.clone()); }
  };
  const handler=createWorker(()=>edge),ctx={waitUntil:p=>pending.push(p)};
  const env={CINEMA_INDEX:{get(key,type){
    reads++;
    const value=storage.get(key);
    return value == null ? null : type==='json' ? JSON.parse(value) : new Response(value).body;
  }}};
  const now=Date.now();
  const options={now,expectedRoots,getBytes:key=>storage.get(key)??null,read:sourceID=>Buffer.from(JSON.stringify({schema:1,sourceID,rootID:expectedRoots[sourceID],complete:true,
    generatedAt:new Date(now).toISOString(),hits:[{edition}]})),
    get:key=>JSON.parse(storage.get(key)??'null'),put:(key,value)=>storage.set(key,value),remove:key=>storage.delete(key)};
  const url='https://tifloacosta.com/multicines-indice/audesc-es.json';
  assert.equal((await handler.fetch(new Request(url),env,ctx)).status,503);
  assert.equal(writes,0);
  await publishPair(options);
  let response=await handler.fetch(new Request(url+'?ignored=1'),env,ctx);
  assert.equal(response.headers.get('X-Cinema-Index-Fallback'),'no');
  assert.equal(JSON.parse(gunzipSync(Buffer.from(await response.arrayBuffer()))).hits[0].edition,1);
  await Promise.all(pending.splice(0));
  const before=reads;
  response=await handler.fetch(new Request(url),env,ctx);
  assert.equal(response.status,200);
  assert.equal(reads,before);
  assert.equal(writes,1);
  assert.equal((await handler.fetch(new Request(url,{method:'POST'}),env,ctx)).status,405);
  assert.equal((await handler.fetch(new Request(url.replace('audesc-es','other')),env,ctx)).status,404);
  assert.equal(reads,before);
  cached.clear();
  edition=2;
  await publishPair(options);
  const pair=JSON.parse(storage.get('active-pair'));
  storage.delete(pair.current+'/audesc-latino');
  response=await handler.fetch(new Request(url),env,ctx);
  assert.equal(response.headers.get('X-Cinema-Index-Fallback'),'yes');
  assert.equal(response.headers.get('Cache-Control'),'no-store');
  assert.equal(JSON.parse(gunzipSync(Buffer.from(await response.arrayBuffer()))).hits[0].edition,1);
  assert.equal(writes,1);
  failCache=true;
  assert.equal((await handler.fetch(new Request(url),env,ctx)).status,200);
  assert.equal(writes,1);
});

test('rejects wrong roots before writes and never switches pointer when staged bytes differ',async()=>{
  const storage=new Map(), now=Date.now();
  let edition=1,writes=0;
  const options={now,expectedRoots,visibility:{delays:[]},read:sourceID=>Buffer.from(JSON.stringify({
    schema:1,sourceID,rootID:expectedRoots[sourceID],complete:true,
    generatedAt:new Date(now).toISOString(),hits:[{edition}]})),
    get:key=>JSON.parse(storage.get(key)??'null'),
    getBytes:key=>storage.get(key)??null,
    put:(key,value)=>{writes++;storage.set(key,value)},remove:key=>storage.delete(key)};
  await assert.rejects(publishPair({...options,expectedRoots:{...expectedRoots,'audesc-latino':'wrong_root_0000'}}),/Invalid or stale/);
  assert.equal(writes,0);
  await publishPair(options);
  const old=storage.get('active-pair');
  edition=2;
  await assert.rejects(publishPair({...options,getBytes:key=>key.endsWith('/audesc-latino')?Buffer.from('corrupt'):storage.get(key)}),/readback mismatch/);
  assert.equal(storage.get('active-pair'),old);
  await publishPair(options);
  const active=JSON.parse(storage.get('active-pair'));
  storage.delete(active.current+'/audesc-es');
  await assert.rejects(publishPair(options),/readback mismatch/);
  assert.equal(JSON.parse(storage.get('active-pair')).current,active.current);
});

test('waits for stale misses and prior pointers without repeating writes',async()=>{
  const storage=new Map(), now=Date.now();
  let edition=1, stalePointer=null, staleReads=0, reads=0, writes=0, pauses=0, removes=0;
  const options={now,expectedRoots,visibility:{delays:[1,2,3],sleep:async()=>{pauses++}},
    read:sourceID=>Buffer.from(JSON.stringify({schema:1,sourceID,rootID:expectedRoots[sourceID],complete:true,generatedAt:new Date(now).toISOString(),hits:[{edition}]})),
    get:key=>{
      if(key==='active-pair'&&staleReads>0){staleReads--;return stalePointer;}
      return JSON.parse(storage.get(key)??'null');
    },
    getBytes:key=>{reads++;return reads%2===1?null:storage.get(key)??null;},
    put:(key,value)=>{
      writes++;
      if(key==='active-pair'){stalePointer=JSON.parse(storage.get(key)??'null');staleReads=2;}
      storage.set(key,value);
    },remove:key=>{removes++;storage.delete(key)}};
  await publishPair(options);
  assert.equal(writes,3);assert.equal(pauses,4);
  const old=JSON.parse(storage.get('active-pair'));
  edition=2;
  await publishPair(options);
  assert.equal(writes,6);assert.equal(pauses,8);
  assert.equal(JSON.parse(storage.get('active-pair')).previous,old.current);
  const current=JSON.parse(storage.get('active-pair'));
  edition=3;
  await assert.rejects(publishPair({...options,visibility:{delays:[1],sleep:async()=>{}},
    get:key=>key==='active-pair'?current:options.get(key)}),/visibility not confirmed/);
  assert.equal(removes,0);
  assert.ok(storage.has(old.current+'/audesc-es'));
  let attempts=0;
  await assert.rejects(awaitKVVisibility(async()=>{attempts++;return null},x=>x!==null,{delays:[1,2],sleep:async()=>{}}),/readback mismatch/);
  assert.equal(attempts,3);
});

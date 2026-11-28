import test from 'node:test';
import assert from 'node:assert/strict';
import {cron,validSlot,shouldRefresh} from '../scripts/cinema-index-schedule.mjs';
import {createScheduler} from '../cinema-index-scheduler/index.mjs';
const slot='2026-11-28T18:00:00.000Z',time=Date.parse(slot);
test('only accepts a genuine four-per-day UTC slot within one hour',()=>{
  assert.equal(cron,'0 */6 * * *');
  assert.equal(validSlot(slot,time),true);
  assert.equal(validSlot(slot,time+3600001),false);
  assert.equal(validSlot(slot,time-1),false);
  assert.equal(validSlot('2026-11-28T19:00:00.000Z',time+3600000),false);
});
test('scheduler is closed to HTTP and dispatches exactly the authorized workflow and branch only when enabled',async()=>{
  let calls=0;
  const handler=createScheduler(async(url,options)=>{
    calls++;
    assert.equal(url,'https://api.github.com/repos/TifloAcosta/tifloacosta-app/actions/workflows/433943308/dispatches');
    assert.equal(options.method,'POST');
    assert.deepEqual(JSON.parse(options.body),{ref:'development/next-public-1.6-500200-20261121',inputs:{mode:'scheduled',slot}});
    return new Response(null,{status:204});
  },()=>time);
  const event={cron,scheduledTime:time};
  assert.equal((await handler.fetch()).status,404);
  await assert.rejects(handler.scheduled(event,{}),/disabled/);
  await assert.rejects(handler.scheduled(event,{CINEMA_SCHEDULE_ENABLED:'yes'}),/credential/);
  assert.equal(calls,0);
  await handler.scheduled(event,{CINEMA_SCHEDULE_ENABLED:'yes',CINEMA_GITHUB_DISPATCH_TOKEN:'fixture'});
  assert.equal(calls,1);
});
test('recent complete matching pair avoids redundant regeneration, older or failed pair triggers refresh',async()=>{
  const fake=(date,split=false,failed=false)=>async url=>{
    const source=url.includes('audesc-es')?'audesc-es':'audesc-latino';
    if(failed)return new Response(null,{status:503});
    return new Response(JSON.stringify({schema:1,complete:true,sourceID:source,generatedAt:new Date(date).toISOString(),hits:[{}]}),{headers:{'x-cinema-index-fallback':'no','x-cinema-index-version':split&&source==='audesc-es'?'a'.repeat(32):'b'.repeat(32)}});
  };
  const s=Date.now()-60000;
  assert.equal(await shouldRefresh(s,fake(s)),false);
  assert.equal(await shouldRefresh(s,fake(s-7200000)),true);
  assert.equal(await shouldRefresh(s,fake(s,true)),true);
  assert.equal(await shouldRefresh(s,fake(s,false,true)),true);
});

test('temporary date-bound probe cannot publish and expires without enabling regular schedule',async()=>{
  const probeSlot='2026-11-28T19:40:00.000Z',t=Date.parse(probeSlot);
  let calls=0;
  const handler=createScheduler(async(url,options)=>{
    calls++;
    assert.deepEqual(JSON.parse(options.body),{ref:'development/next-public-1.6-500200-20261121',inputs:{mode:'probe'}});
    return new Response(JSON.stringify({workflow_run_id:123}),{status:200});
  },()=>t);
  const event={cron:'40 19 28 11 *',scheduledTime:t};
  const env={CINEMA_PROBE_SLOT:probeSlot,CINEMA_SCHEDULE_ENABLED:'no',CINEMA_GITHUB_DISPATCH_TOKEN:'fixture'};
  await assert.rejects(handler.scheduled(event,{...env,CINEMA_SCHEDULE_ENABLED:'yes'}),/probe slot/);
  await assert.rejects(handler.scheduled({...event,cron:'0 */6 * * *'},env),/probe slot/);
  await assert.rejects(handler.scheduled({...event,scheduledTime:t+60000},env),/probe slot/);
  await handler.scheduled(event,env);
  assert.equal(calls,1);
  await assert.rejects(createScheduler(()=>{throw Error('must not dispatch')},()=>t+900001).scheduled(event,env),/expired/);
});

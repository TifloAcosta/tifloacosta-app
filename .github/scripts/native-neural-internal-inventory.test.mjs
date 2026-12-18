import test from 'node:test';
import assert from 'node:assert/strict';
import { summarizeInventory, inspectInventory, planInternalBuild } from './native-neural-internal-inventory.mjs';
const approved={id:'a',attributes:{name:'Probadores TifloAcosta',isInternalGroup:true,hasAccessToAllBuilds:true}};
const other={id:'b',attributes:{name:'Other',isInternalGroup:false,hasAccessToAllBuilds:false}};
test('inventory reports highest number across trains and existing target version',()=>{
  const result=summarizeInventory([approved,other],[
    {version:'1.7.2',number:'500213',state:'VALID'},{version:'1.7.3',number:'500214',state:'VALID'}]);
  assert.equal(result.highestBuild,500214);
  assert.equal(result.existing173.length,1);
  assert.deepEqual(result.blockers,[]);
});
test('refuses ambiguous groups and incomplete processing',()=>{
  const processing=[{version:'1.7.3',number:'500214',state:'PROCESSING'}];
  assert.equal(summarizeInventory([approved,{...approved,id:'c'}],processing).blockers.length,2);
  assert.equal(summarizeInventory([approved,{...other,attributes:{...other.attributes,hasAccessToAllBuilds:true}}],processing).blockers.length,2);
  assert.equal(summarizeInventory([approved,{...other,attributes:{name:'Other'}}],[]).blockers.length,1);
  assert.equal(summarizeInventory([approved],[{number:null,state:'VALID'}]).blockers.length,1);
});
test('allows an explicitly external group with absent or null automatic setting, but not an unknown internal setting',()=>{
  for(const automatic of [undefined,null]) {
    const external={id:'b',attributes:{name:'External',isInternalGroup:false,hasAccessToAllBuilds:automatic}};
    assert.deepEqual(summarizeInventory([approved,external],[]).blockers,[]);
    const internal={id:'c',attributes:{name:'Internal',isInternalGroup:true,hasAccessToAllBuilds:automatic}};
    assert.equal(summarizeInventory([approved,internal],[]).blockers.length,1);
  }
});
test('detects an upload not yet registered as a build and tracks highest submitted number',()=>{
  const result=summarizeInventory([approved], [{version:'1.7.2',number:'500201',state:'VALID'}],
    [{version:'1.7.3',number:'500202',platform:'IOS',state:'AWAITING_UPLOAD'},
    {version:'1.7.3',number:'500203',platform:'IOS',state:'FAILED'},
    {version:'1.7.3',number:'500999',platform:'MAC_OS',state:'PROCESSING'}]);
  assert.equal(result.highestBuild,500201);
  assert.equal(result.highestSubmittedNumber,500203);
  assert.equal(result.pendingUploads.length,1);
  assert.equal(result.blockers.length,1);
});
test('old unrelated awaiting reservations retain their numbers, while recent, target or undated reservations block',()=>{
  const now=Date.parse('2026-12-16T18:00:00Z');
  const old={version:'1.7.2',platform:'IOS',number:'500205',state:'AWAITING_UPLOAD',createdDate:'2026-12-12T12:00:00Z'};
  const recent={...old,number:'500206',createdDate:'2026-12-16T17:00:00Z'};
  const target={...old,number:'500207',version:'1.7.3'};
  const undated={...old,number:'500208',createdDate:null};
  const result=summarizeInventory([approved],[],[old,recent,target,undated],now);
  assert.equal(result.historicalAwaitingCount,1);
  assert.equal(result.pendingUploads.length,3);
  assert.equal(result.highestSubmittedNumber,500208);
  assert.equal(result.blockers.length,1);
});
test('unknown build upload status fails closed',()=>{
  assert.equal(summarizeInventory([approved],[],[{platform:'IOS',number:'500202',state:null}]).blockers.length,1);
});
test('reads all Apple pages, all trains, and pending uploads without mutations',async()=>{
  const calls=[];
  const api=async route=>{
    calls.push(route);
    if(route.startsWith('apps?')) return {data:[{id:'app',attributes:{bundleId:'com.tifloacosta.app'}}]};
    if(route==='betaGroups?page=2')return {data:[other]};
    if(route.startsWith('betaGroups?')) return {data:[approved],links:{next:'https://api.appstoreconnect.apple.com/v1/betaGroups?page=2'}};
    if(route.startsWith('preReleaseVersions?')) return {data:[{id:'old',attributes:{version:'1.7.2',platform:'IOS'}},{id:'new',attributes:{version:'1.7.3',platform:'IOS'}}]};
    if(route.includes('=old&'))return {data:[{attributes:{version:'500213',processingState:'VALID'}}]};
    if(route.includes('=new&'))return {data:[{attributes:{version:'500214',processingState:'PROCESSING'}}]};
    if(route.startsWith('apps/app/buildUploads?'))return {data:[{attributes:{cfBundleShortVersionString:'1.7.3',cfBundleVersion:'500215',platform:'IOS',state:{state:'PROCESSING',warnings:[]},createdDate:'2026-12-16T17:00:00Z'}}]};
    throw Error('unexpected '+route);
  };
  const result=await inspectInventory(api);
  assert.equal(result.highestBuild,500214);
  assert.equal(result.pending.length,1);
  assert.equal(result.existing173.length,1);
  assert.equal(result.highestSubmittedNumber,500215);
  assert.equal(result.pendingUploads.length,1);
  assert.equal(calls.length,7);
});

const predecessor={version:'1.7.3',number:'500204',state:'VALID',audience:'INTERNAL_ONLY'};
const validInventory=(extraBuilds=[],uploads=[])=>summarizeInventory([approved,other],[predecessor,...extraBuilds],uploads,Date.parse('2026-12-18T14:00:00Z'));
const freshAttempt={GITHUB_RUN_ATTEMPT:'1'};

test('plans the authorized successor of the real internal-only 500204 and uses highest Apple number',()=>{
  assert.equal(planInternalBuild(validInventory(),freshAttempt),'500205');
  assert.equal(planInternalBuild(validInventory(),{...freshAttempt,TIFLO_IOS_BUILD_NUMBER:'500205'}),'500205');
  assert.equal(planInternalBuild(validInventory([{version:'1.7.2',number:'500250',state:'VALID'}]),freshAttempt),'500251');
  assert.throws(()=>planInternalBuild(validInventory(),{...freshAttempt,TIFLO_IOS_BUILD_NUMBER:'500204'}));
});
test('refuses missing, unexpected, pending or non-internal predecessors and duplicate submission',()=>{
  for(const builds of [
    [], [{...predecessor,audience:'APP_STORE_ELIGIBLE'}], [{...predecessor,audience:null}],
    [{...predecessor,state:'PROCESSING'}], [{...predecessor,state:'FAILED'}],
    [{...predecessor,number:'500205'}], [predecessor,{...predecessor,number:'500205'}]
  ]) assert.throws(()=>planInternalBuild(summarizeInventory([approved],builds),freshAttempt));
  for(const state of ['COMPLETE','FAILED','PROCESSING','AWAITING_UPLOAD'])
    assert.throws(()=>planInternalBuild(validInventory([], [{version:'1.7.3',number:'500205',platform:'IOS',state}]),freshAttempt));
  assert.throws(()=>planInternalBuild(validInventory(),{GITHUB_RUN_ATTEMPT:'2'}));
  assert.throws(()=>planInternalBuild({...validInventory(),highestSubmittedNumber:null},freshAttempt));
  assert.throws(()=>planInternalBuild({...validInventory(),highestSubmittedNumber:500203},freshAttempt));
  assert.throws(()=>planInternalBuild(summarizeInventory([approved,{...other,attributes:{...other.attributes,isInternalGroup:true,hasAccessToAllBuilds:true}}],[predecessor]),freshAttempt));
});

test('reconciles an older duplicate reservation only against the exact completed and installed internal 500204',()=>{
  const reservation={version:'1.7.3',number:'500204',platform:'IOS',state:'AWAITING_UPLOAD',createdDate:'2026-12-18T02:40:10-08:00'};
  const complete={...reservation,state:'COMPLETE',createdDate:'2026-12-18T02:40:23-08:00'};
  const reconciled=validInventory([], [reservation,complete]);
  assert.equal(reconciled.pendingUploads.length,0);
  assert.equal(reconciled.reconciledPredecessorReservations,1);
  assert.equal(planInternalBuild(reconciled,freshAttempt),'500205');
  for(const uploads of [
    [reservation], [{...reservation,createdDate:null},complete],
    [{...reservation,createdDate:'2026-12-18T02:40:30-08:00'},complete],
    [reservation,{...complete,number:'500205'}],
    [{...reservation,number:'500205'},complete],
    [{...reservation,state:'PROCESSING'},complete]
  ]) assert.throws(()=>planInternalBuild(validInventory([],uploads),freshAttempt));
  assert.throws(()=>planInternalBuild(summarizeInventory([approved],[{...predecessor,audience:'APP_STORE_ELIGIBLE'}],[reservation,complete]),freshAttempt));
});

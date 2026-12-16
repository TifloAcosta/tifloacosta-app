import test from 'node:test';
import assert from 'node:assert/strict';
import {assertInternalAudience,assertExclusiveGroup,internalOnlyExportOptions,inspectInternalOnlyBuild} from './native-neural-internal-only.mjs';
test('only Apple internal-only audience can be assigned',()=>{
  assert.doesNotThrow(()=>assertInternalAudience({attributes:{buildAudienceType:'INTERNAL_ONLY'}}));
  for (const audience of ['APP_STORE_ELIGIBLE',undefined,null]) assert.throws(()=>assertInternalAudience({attributes:{buildAudienceType:audience}}));
});
test('actual group linkage must be exclusive and confirmed',()=>{
  assert.equal(assertExclusiveGroup([], 'target'),false);
  assert.equal(assertExclusiveGroup([{id:'target'}],'target'),true);
  assert.throws(()=>assertExclusiveGroup([{id:'target'},{id:'other'}],'target'));
  assert.throws(()=>assertExclusiveGroup([{id:'other'}],'target'));
  assert.equal(assertExclusiveGroup([{id:'target'},{id:'target'}],'target'),false);
});
test('Xcode export and upload configurations prohibit public reuse and auto-renumbering',()=>{
  for(const destination of ['export','upload']) {
    const options=internalOnlyExportOptions({appProfile:'a',extensionProfile:'b',destination});
    assert.equal(options.destination,destination);
    assert.equal(options.testFlightInternalTestingOnly,true);
    assert.equal(options.manageAppVersionAndBuildNumber,false);
    assert.equal(options.provisioningProfiles['com.tifloacosta.app.ShareExtension'],'b');
  }
  assert.throws(()=>internalOnlyExportOptions({destination:'upload'}));
});

const opts={targetBuild:'500202',uploadStartedAt:'2026-12-16T18:00:00Z'};
function mock({audience='INTERNAL_ONLY',other=false,linked=true,old=false,state='VALID',beta='IN_BETA_TESTING'}={}) {
  const b={id:'b',attributes:{version:'500202',uploadedDate:old?'2026-12-15T18:00:00Z':'2026-12-16T18:01:00Z',processingState:state,buildAudienceType:audience}};
  return async route=>{
    if(route.startsWith('apps?'))return {data:[{id:'app',attributes:{bundleId:'com.tifloacosta.app'}}]};
    if(route.startsWith('betaGroups?'))return {data:[
      {id:'a',attributes:{name:'Probadores TifloAcosta',isInternalGroup:true,hasAccessToAllBuilds:true}},
      {id:'x',attributes:{name:'Pruebas TifloAcosta',isInternalGroup:false}}]};
    if(route.startsWith('preReleaseVersions?'))return {data:[{id:'train',attributes:{version:'1.7.3',platform:'IOS'}}]};
    if(route.startsWith('builds?'))return {data:[b]};
    if(route==='betaGroups/a/builds?limit=200')return {data:linked?[b]:[]};
    if(route==='betaGroups/x/builds?limit=200')return {data:other?[b]:[]};
    if(route==='builds/b?include=buildBetaDetail')return {data:{...b,relationships:{buildBetaDetail:{data:{id:'detail'}}}},included:[{type:'buildBetaDetails',id:'detail',attributes:{internalBuildState:beta}}]};
    throw Error('Unexpected API route '+route);
  };
}
test('availability requires Apple internal-only audience, exact fresh build, exclusive group and ready state',async()=>{
  assert.equal((await inspectInternalOnlyBuild(mock(),opts)).ready,true);
  await assert.rejects(inspectInternalOnlyBuild(mock({audience:'APP_STORE_ELIGIBLE'}),opts));
  await assert.rejects(inspectInternalOnlyBuild(mock({other:true}),opts));
  await assert.rejects(inspectInternalOnlyBuild(mock({old:true}),opts));
  await assert.rejects(inspectInternalOnlyBuild(mock({state:'FAILED'}),opts));
  for(const args of [{linked:false},{state:'PROCESSING'},{beta:'PROCESSING'}])
    assert.equal((await inspectInternalOnlyBuild(mock(args),opts)).ready,false);
});

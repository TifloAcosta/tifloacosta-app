import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { plannedBuild, collectApplePages, collectIOSBuilds, assertNewBuild } from './native-testflight-preflight.mjs';
const env = {GITHUB_RUN_NUMBER:'182', GITHUB_RUN_ATTEMPT:'1'};
const build = (version, processingState='VALID') => ({attributes:{version,processingState}});
test('allows another beta with a higher build number', () => {
  assert.equal(plannedBuild(env), '500182');
  assert.equal(assertNewBuild('500182', [build('500180')]), 500180);
  assert.equal(assertNewBuild('500182', []), 0);
});
test('rejects equal and lower candidate numbers, including rejected prior build', () => {
  for (const existing of [build('500182'),build('500190'),build('500182','INVALID')])
    assert.throws(() => assertNewBuild('500182',[existing]), /duplicada o no superior/);
});
test('blocks pending, unknown or malformed Apple build data', () => {
  for (const existing of [build('500180','PROCESSING'),build('500180','UNKNOWN'),build('500180.1'),build(undefined)])
    assert.throws(() => assertNewBuild('500182',[existing]));
});
test('blocks reruns and mismatches with prepared or signed build number', () => {
  assert.throws(() => plannedBuild({...env,GITHUB_RUN_ATTEMPT:'2'}), /No repetir/);
  assert.throws(() => plannedBuild({...env,IOS_BUILD_VERSION:'500181'}), /no coincide/);
  assert.throws(() => plannedBuild({...env,TIFLO_IOS_BUILD_NUMBER:'500183'}), /no coincide/);
  assert.throws(() => plannedBuild({...env,GITHUB_RUN_NUMBER:'NaN'}));
  assert.equal(plannedBuild({...env,TIFLO_IOS_BUILD_NUMBER:'500182',IOS_BUILD_VERSION:'500182'}),'500182');
});
test('checks every page, including a higher build on a later page', async () => {
  const route='builds?limit=200';
  const pages = {[route]:{data:[build('500180')],links:{next:'https://api.appstoreconnect.apple.com/v1/builds?cursor=two'}},'builds?cursor=two':{data:[build('500190')]}};
  const all=await collectApplePages(async r=>pages[r],route);
  assert.equal(all.length,2);
  assert.throws(()=>assertNewBuild('500182',all),/no superior/);
});
test('rejects incomplete or untrusted pagination and invalid lists', async () => {
  for(const next of ['https://example.com/v1/builds','https://api.appstoreconnect.apple.com/v1/apps','https://api.appstoreconnect.apple.com/v1/builds?limit=200'])
    await assert.rejects(collectApplePages(async()=>({data:[],links:{next}}),'builds?limit=200'));
  await assert.rejects(collectApplePages(async()=>({}),'builds?limit=200'));
});
test('upload checks numbering twice, validates IPA, and keeps internal group restriction', () => {
  const workflow=readFileSync(new URL('../workflows/ios-native-testflight-upload.yml',import.meta.url),'utf8');
  const verify=readFileSync(new URL('./verify-native-testflight.mjs',import.meta.url),'utf8');
  assert.equal(workflow.split('node .github/scripts/verify-native-testflight.mjs --preflight').length-1,2);
  assert.ok(workflow.indexOf('--preflight') < workflow.indexOf('Importar certificado sin exponer claves'));
  assert.ok(workflow.lastIndexOf('--preflight') > workflow.indexOf('Validar IPA y extensión antes de enviar'));
  assert.ok(workflow.lastIndexOf('--preflight') < workflow.indexOf('xcrun altool --upload-app'));
  assert.ok(verify.includes('hasAccessToAllBuilds === true'));
  assert.ok(verify.includes("x.attributes.isInternalGroup===true"));
  assert.ok(verify.includes('assertNewBuild(candidate, builds)'));
  assert.ok(verify.includes("TIFLO_IOS_BUILD_NUMBER="));
});

test('new 1.7.3 must exceed numbers from 1.7.2 and every earlier iOS train', async () => {
  const trains='preReleaseVersions?filter%5Bapp%5D=app123&filter%5Bplatform%5D=IOS&limit=200';
  const page2='preReleaseVersions?cursor=two';
  const previous={id:'old',attributes:{version:'1.7.2',platform:'IOS'}};
  const next={id:'new',attributes:{version:'1.7.3',platform:'IOS'}};
  const pages={
    [trains]:{data:[next],links:{next:'https://api.appstoreconnect.apple.com/v1/'+page2}},
    [page2]:{data:[previous]},
    'builds?filter%5BpreReleaseVersion%5D=new&limit=200':{data:[]},
    'builds?filter%5BpreReleaseVersion%5D=old&limit=200':{data:[build('500190')]}
  };
  const builds=await collectIOSBuilds(async route=>pages[route], 'app123');
  assert.equal(assertNewBuild('500191', builds),500190);
  for(const candidate of ['500189','500190']) assert.throws(()=>assertNewBuild(candidate,builds),/no superior/);
  pages['builds?filter%5BpreReleaseVersion%5D=old&limit=200'].data=[build('500190','PROCESSING')];
  const pending=await collectIOSBuilds(async route=>pages[route], 'app123');
  assert.throws(()=>assertNewBuild('500191',pending),/procesamiento no está resuelto/);
});

test('cross-train preflight fails closed on unknown or repeated train identifiers', async () => {
  for(const entries of [[{id:'one',attributes:{platform:'MAC_OS'}}],[{id:'one',attributes:{platform:'IOS'}},{id:'one',attributes:{platform:'IOS'}}]]) {
    await assert.rejects(collectIOSBuilds(async route=>route.startsWith('preReleaseVersions')?{data:entries}:{data:[]},'app123'),/no verificable/);
  }
  const verify=readFileSync(new URL('./verify-native-testflight.mjs',import.meta.url),'utf8');
  assert.ok(verify.includes("TIFLO_IOS_MARKETING_VERSION !== '1.7.3'"));
  assert.ok(verify.includes('collectIOSBuilds(api, app.id)'));
});

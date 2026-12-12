import test from 'node:test';
import assert from 'node:assert/strict';
import {listVideoCategories,searchVideos} from '../src/youtube-api.js';
const json=data=>new Response(JSON.stringify(data),{status:200});
test('official regional category list excludes unassignable and malformed items',async()=>{
 const page=await listVideoCategories('key','ES','es',async raw=>{
  const u=new URL(raw);assert.equal(u.pathname,'/youtube/v3/videoCategories');
  assert.equal(u.searchParams.get('regionCode'),'ES');assert.equal(u.searchParams.get('hl'),'es');
  return json({items:[{id:'28',snippet:{title:'Tecnología',assignable:true}},{id:'4',snippet:{title:'Other',assignable:false}},{id:'bad',snippet:{title:'bad',assignable:true}}]});
 });
 assert.deepEqual(page,{items:[{id:'28',title:'Tecnología'}]});
});
test('explicit category browsing and search preserve region, category and cursor',async()=>{
 for(const term of ['', 'VoiceOver']){
  const page=await searchVideos('key',term,'NEXT',async raw=>{
   const u=new URL(raw);assert.equal(u.searchParams.get('type'),'video');
   assert.equal(u.searchParams.get('regionCode'),'ES');assert.equal(u.searchParams.get('videoCategoryId'),'28');
   assert.equal(u.searchParams.get('q'),term||null);assert.equal(u.searchParams.get('pageToken'),'NEXT');
   return json({items:[],nextPageToken:'MORE'});
  },{filter:'category:28:ES'});
  assert.equal(page.nextPageToken,'MORE');
 }
});
test('malformed category and blank ordinary search do not consume quota',async()=>{
 for(const filter of ['category:0:ES','category:28:XXX','category:xx:ES','video']){
  await assert.rejects(searchVideos('key','','',async()=>{throw Error('unexpected network')},{filter}),{code:'INVALID_SEARCH'});
 }
});

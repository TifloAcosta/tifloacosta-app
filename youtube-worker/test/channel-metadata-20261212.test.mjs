import test from 'node:test';
import assert from 'node:assert/strict';
import {getPublicChannelDetails} from '../src/youtube-api.js';
test('public channel refresh uses exact ID and no account',async()=>{
 const id='UC'+'a'.repeat(22);
 const value=await getPublicChannelDetails('key',id,async(raw,options)=>{
  const u=new URL(raw);assert.equal(u.searchParams.get('id'),id);
  assert.equal(options.headers.Authorization,undefined);
  return new Response(JSON.stringify({items:[{id,snippet:{title:'New',description:'Current'}}]}));
 });
 assert.deepEqual(value,{id,title:'New',description:'Current'});
 await assert.rejects(getPublicChannelDetails('key',id,async()=>new Response(JSON.stringify({items:[]}))),{code:'CHANNEL_NOT_FOUND'});
});

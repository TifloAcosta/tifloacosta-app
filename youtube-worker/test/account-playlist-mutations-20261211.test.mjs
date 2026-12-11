import test from 'node:test';
import assert from 'node:assert/strict';
import { mutateAccountPlaylist } from '../src/youtube-api.js';

const id='PL123456789012345';
const video='abcdefghijk';
const item='UEx123456789012345';
function mock({owned=true,belongs=true}={}) {
  const calls=[];
  const fetchImpl=async (raw,options)=>{
    const url=new URL(raw);
    const resource=url.pathname.split('/').pop();
    const method=options.method;
    const body=options.body?JSON.parse(options.body):null;
    calls.push({resource,method,body,query:url.searchParams});
    if(method==='GET' && resource==='channels')return Response.json({items:[{id:'owner'}]});
    if(method==='GET' && resource==='playlists')return Response.json({items:[{id,snippet:{channelId:owned?'owner':'other',description:'Keep description',defaultLanguage:'es'},localizations:{en:{title:'English title',description:'English description'}}}]});
    if(method==='GET' && resource==='playlistItems')return Response.json({items:[{id:item,snippet:{playlistId:belongs?id:'PLother1234567890'}}]});
    if(method==='DELETE')return new Response(null,{status:204});
    return Response.json({id});
  };
  return {calls,fetchImpl};
}

test('creates privately without changing OAuth scope or other account data',async()=>{
 const {calls,fetchImpl}=mock();
 assert.deepEqual(await mutateAccountPlaylist('token',{operation:'create',title:'New'},fetchImpl),{ok:true,playlistId:id});
 assert.equal(calls.length,1);
 assert.deepEqual(calls[0].body,{snippet:{title:'New'},status:{privacyStatus:'private'}});
});

test('renaming preserves description, default language and localizations',async()=>{
 const {calls,fetchImpl}=mock();
 await mutateAccountPlaylist('token',{operation:'rename',playlistId:id,title:'Renamed'},fetchImpl);
 assert.deepEqual(calls.at(-1).body,{id,snippet:{title:'Renamed',description:'Keep description',defaultLanguage:'es'},localizations:{en:{title:'English title',description:'English description'}}});
 assert.equal(calls.at(-1).query.get('part'),'snippet,localizations');
});

test('denies a playlist not owned by current channel and denies special playlists',async()=>{
 const {calls,fetchImpl}=mock({owned:false});
 await assert.rejects(mutateAccountPlaylist('token',{operation:'delete',playlistId:id},fetchImpl),e=>e.code==='YOUTUBE_FORBIDDEN');
 assert.ok(calls.every(call=>call.method==='GET'));
 await assert.rejects(mutateAccountPlaylist('token',{operation:'delete',playlistId:'UU123456789012345'},fetchImpl),e=>e.code==='INVALID_PLAYLIST');
});

test('add and remove use official video ID and exact playlist item ID',async()=>{
 const {calls,fetchImpl}=mock();
 await mutateAccountPlaylist('token',{operation:'add',playlistId:id,videoId:video},fetchImpl);
 assert.deepEqual(calls.at(-1).body,{snippet:{playlistId:id,resourceId:{kind:'youtube#video',videoId:video}}});
 await mutateAccountPlaylist('token',{operation:'remove',playlistId:id,itemId:item},fetchImpl);
 assert.equal(calls.at(-1).resource,'playlistItems');
 assert.equal(calls.at(-1).method,'DELETE');
 assert.equal(calls.at(-1).query.get('id'),item);
});

test('rejects item from a different list without deleting anything',async()=>{
 const {calls,fetchImpl}=mock({belongs:false});
 await assert.rejects(mutateAccountPlaylist('token',{operation:'remove',playlistId:id,itemId:item},fetchImpl),e=>e.code==='YOUTUBE_FORBIDDEN');
 assert.ok(calls.every(call=>call.method==='GET'));
});

test('deleting a confirmed ordinary list uses its playlist ID',async()=>{
 const {calls,fetchImpl}=mock();
 await mutateAccountPlaylist('token',{operation:'delete',playlistId:id},fetchImpl);
 assert.equal(calls.at(-1).resource,'playlists');
 assert.equal(calls.at(-1).method,'DELETE');
 assert.equal(calls.at(-1).query.get('id'),id);
});

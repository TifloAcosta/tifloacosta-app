import assert from 'node:assert/strict';
import test from 'node:test';
import {listAccountCollection} from '../src/youtube-api.js';

const response=data=>new Response(JSON.stringify(data),{status:200,headers:{'Content-Type':'application/json'}});
test('account playlists require OAuth, use mine, and preserve pagination',async()=>{
 const page=await listAccountCollection('test-token','playlists','','next',async(url,options)=>{
   const u=new URL(url);
   assert.equal(u.pathname,'/youtube/v3/playlists');
   assert.equal(u.searchParams.get('mine'),'true');
   assert.equal(u.searchParams.get('pageToken'),'next');
   assert.equal(options.headers.Authorization,'Bearer test-token');
   assert.equal(u.searchParams.has('key'),false);
   return response({items:[{id:'PLabcdefgh1234',snippet:{title:'Private list'}}],nextPageToken:'next2'});
 });
 assert.equal(page.items[0].playlistId,'PLabcdefgh1234');
 assert.equal(page.nextPageToken,'next2');
});
test('liked videos use authenticated myRating and uploads use the owned channel',async()=>{
 const urls=[];
 const fetch=async(url,options)=>{
   const u=new URL(url);urls.push(u);
   assert.equal(options.headers.Authorization,'Bearer test-token');
   if(u.pathname.endsWith('/channels'))return response({items:[{contentDetails:{relatedPlaylists:{uploads:'UUabcdefghijklmnopqrstuv'}}}]});
   return response({items:[{id:'abcDEF123_-',contentDetails:{videoId:'abcDEF123_-'},snippet:{title:'Example'}}]});
 };
 const liked=await listAccountCollection('test-token','liked','','',fetch);
 assert.equal(urls[0].searchParams.get('myRating'),'like');
 assert.equal(liked.items[0].id,'abcDEF123_-');
 await listAccountCollection('test-token','uploads','','',fetch);
 assert.equal(urls[1].searchParams.get('mine'),'true');
 assert.equal(urls[2].searchParams.get('playlistId'),'UUabcdefghijklmnopqrstuv');
});
test('rejects invalid collection and playlist identifiers before network calls',async()=>{
 const fetch=()=>{throw new Error('unexpected network')};
 await assert.rejects(listAccountCollection('token','history','','',fetch),e=>e.code==='INVALID_SEARCH');
 await assert.rejects(listAccountCollection('token','playlist-items','../bad','',fetch),e=>e.code==='INVALID_PLAYLIST');
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { listVideoComments, listCommentReplies, publishCommentReply } from '../src/youtube-api.js';

const video = 'abcdefghijk', parent = 'Ugx_parent.1';
const json = data => new Response(JSON.stringify(data),{status:200});
test('public threads return top level IDs, plain text, reply counts and pagination',async()=>{
 const page=await listVideoComments('key',video,'NEXT',async(raw,options)=>{
  const u=new URL(raw);
  assert.equal(u.pathname,'/youtube/v3/commentThreads');
  assert.equal(u.searchParams.get('videoId'),video);
  assert.equal(u.searchParams.get('pageToken'),'NEXT');
  assert.equal(u.searchParams.get('textFormat'),'plainText');
  assert.equal(options.headers.Authorization,undefined);
  return json({nextPageToken:'MORE',items:[
    {id:'thread',snippet:{videoId:video,isPublic:true,totalReplyCount:7,topLevelComment:{id:parent,snippet:{textDisplay:'<literal>',authorDisplayName:'Author',publishedAt:'2026-12-01'}}}},
    {snippet:{videoId:'12345678901',topLevelComment:{id:'other'}}}
  ]});
 });
 assert.deepEqual(page,{items:[{id:parent,author:'Author',text:'<literal>',publishedAt:'2026-12-01',replyCount:7}],nextPageToken:'MORE'});
});
test('replies are paged by top-level comment ID, not thread ID',async()=>{
 const page=await listCommentReplies('key',parent,'NEXT',async raw=>{
  const u=new URL(raw);assert.equal(u.searchParams.get('parentId'),parent);
  assert.equal(u.searchParams.get('textFormat'),'plainText');
  return json({items:[{id:'reply',snippet:{parentId:parent,textDisplay:'answer'}},{id:'wrong',snippet:{parentId:'elsewhere'}}]});
 });
 assert.equal(page.items.length,1);assert.equal(page.items[0].text,'answer');
});
test('reply verifies the target video and posts exactly once with existing OAuth',async()=>{
 const calls=[];
 const result=await publishCommentReply('token',video,parent,'  hello  ',async(raw,options)=>{
  calls.push({url:new URL(raw),options});
  assert.equal(options.headers.Authorization,'Bearer token');
  if(options.method==='GET')return json({items:[{id:parent,snippet:{videoId:video}}]});
  assert.deepEqual(JSON.parse(options.body),{snippet:{parentId:parent,textOriginal:'hello'}});
  return json({id:'reply',snippet:{parentId:parent}});
 });
 assert.deepEqual(result,{commented:true});assert.equal(calls.length,2);
});
test('reply rejects mismatched, nested and empty targets without a write',async()=>{
 for(const snippet of [{videoId:'12345678901'},{videoId:video,parentId:'other'},{}]){
  await assert.rejects(publishCommentReply('token',video,parent,'hi',async(_,options)=>{
   assert.equal(options.method,'GET');return json({items:[{id:parent,snippet}]});
  }),{code:'INVALID_COMMENT'});
 }
 await assert.rejects(publishCommentReply('token',video,parent,' ',async()=>{throw Error('unexpected network')}),{code:'INVALID_COMMENT'});
});

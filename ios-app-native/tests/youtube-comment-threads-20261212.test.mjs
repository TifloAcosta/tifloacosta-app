import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');
test('public comment reads send no credential and replies use the authorized route',()=>{
 const a=read('NativeYouTubeAccount.swift');
 assert.match(a,/queryItems: query, bearer: ""/);
 assert.match(a,/call\("comment-reply", method: "POST"/);
 assert.match(a,/sessionGeneration == generation/);
});
test('comment screen loads explicitly, paginates without duplicate IDs, and confirms public writes',()=>{
 const p=read('NativeYouTubePlayer.swift');
 assert.match(p,/Button\(nativeCommentCopy\(0\)\) \{ commentsVideo = currentVideo \}/);
 assert.match(p,/account\.commentPage\(videoID: video\.id, parentID: parent\?\.id/);
 assert.match(p,/known\.insert\(\$0\.id\)\.inserted/);
 assert.match(p,/refreshRequired = true/);
 assert.match(p,/\.confirmationDialog\(nativeCommentCopy\(8\)/);
 assert.match(p,/\.onChange\(of: account\.sessionGeneration\)/);
});

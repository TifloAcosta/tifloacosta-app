import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');

test('private account collections never reuse the public search or persist results across account changes',()=>{
 const account=read('NativeYouTubeAccount.swift'), screen=read('NativeScreens.swift');
 assert.match(account,/try await call\("account-collection", queryItems: query\)/);
 assert.match(account,/guard authenticated, sessionGeneration == generation else \{ throw CancellationError\(\) \}/);
 assert.match(screen,/\.onChange\(of:account.sessionGeneration\)\{_,_ in\s*request\?\.cancel\(\);request=nil;items=\[\]/);
 assert.match(screen,/let kinds = \["playlists","liked","uploads"\]/);
 assert.match(screen,/NativeYouTubeAccountCollectionScreen\(kind:"playlist-items",title:playlist.title,playlistID:playlist.id\)/);
 assert.match(screen,/if let url=externalURL \{Link\(nativeAccountCollectionCopy\(8\),destination:url\)\}/);
});

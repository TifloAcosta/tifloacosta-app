import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');

test('private account collections never reuse the public search or persist results across account changes',()=>{
 const account=read('NativeYouTubeAccount.swift'), screen=read('NativeScreens.swift');
 assert.match(account,/try await call\("account-collection", queryItems: query\)/);
 assert.match(account,/guard authenticated, sessionGeneration == generation else \{ throw CancellationError\(\) \}/);
 assert.match(screen,/\.onChange\(of:account.sessionGeneration\)\{_,_ in\s*requestID=UUID\(\);request\?\.cancel\(\);request=nil;items=\[\]/);
 assert.match(screen,/let kinds = \["playlists","liked","uploads"\]/);
 assert.match(screen,/NativeYouTubeAccountCollectionScreen\(kind:"playlist-items",title:playlist.title,playlistID:playlist.id\)/);
 assert.match(screen,/if let url=externalURL \{Link\(nativeAccountCollectionCopy\(8\),destination:url\)\}/);
});

test('cancelled collection requests cannot mutate a new request and playback keeps the loaded video queue',()=>{
 const screen=read('NativeScreens.swift').split('private struct NativeYouTubeAccountCollectionScreen: View {')[1];
 assert.ok(screen);
 assert.match(screen,/let currentRequest=UUID\(\)\s*requestID=currentRequest/);
 assert.match(screen,/defer \{if account.sessionGeneration==generation && requestID==currentRequest \{busy=false;request=nil\}\}/);
 assert.match(screen,/guard !Task.isCancelled,account.sessionGeneration==generation,requestID==currentRequest else\{return\}/);
 assert.match(screen,/if !Task.isCancelled,account.sessionGeneration==generation,requestID==currentRequest \{failed=true\}/);
 assert.match(screen,/\.onDisappear\{\s*if busy \{ items=\[\];token="";loaded=false;refreshRequired=true;mutationNotice=nativePlaylistEditCopy\(8\) \}\s*requestID=UUID\(\);request\?\.cancel\(\);request=nil;busy=false\s*\}/);
 assert.match(screen,/NativeYouTubePlayerScreen\(video:video, playlist:items\.compactMap \{ NativeYouTubeVideo\(result:\$0\) \}, playlistStartIndex:playingIndex\)/);
});

test('private playlist playback starts at the selected occurrence even when video ids repeat',()=>{
 const screen=read('NativeScreens.swift').split('private struct NativeYouTubeAccountCollectionScreen: View {')[1];
 assert.match(screen,/ForEach\(Array\(items\.enumerated\(\)\),id: \\\.offset\)\{index,item in/);
 assert.match(screen,/playingIndex=items\.prefix\(index\)\.compactMap \{ NativeYouTubeVideo\(result:\$0\) \}\.count\s*playing=video/);
 assert.match(screen,/playing=nil;playingIndex=nil/);
});

test('native playlist editing confirms remote changes and requires a fresh read before another write',()=>{
 const account=read('NativeYouTubeAccount.swift'), screen=read('NativeScreens.swift');
 assert.match(account,/try await call\("account-playlist", method: "POST", body: body\)/);
 assert.match(account,/body\["itemId"\] = itemID/);
 assert.match(screen,/guard account.authenticated,!busy,!refreshRequired else\{return\}/);
 assert.match(screen,/\.alert\(edit\.map\{nativePlaylistEditCopy\(\$0.label\)\}/);
 assert.match(screen,/items=\[\];token="";loaded=false;failed=false;busy=false;request=nil;refreshRequired=true/);
 assert.match(screen,/itemID=item.playlistItemId/);
 for(const op of ['create','rename','delete','add','remove'])assert.ok(screen.includes('operation:"'+op+'"'));
});

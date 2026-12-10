import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=n=>readFileSync(new URL('../Sources/'+n,import.meta.url),'utf8');
test('search and playlist never revisit a successfully consumed page token',()=>{
 for(const n of ['NativeYouTubePlayer.swift','NativeYouTubePlaylist.swift']){
  const s=read(n);
  assert.match(s,/consumedPageTokens.removeAll\(\)/);
  assert.match(s,/consumedPageTokens.insert\(requestedPageToken\)/);
  assert.match(s,/consumedPageTokens.contains\(page.nextPageToken\)/);
  assert.match(s,/try Task.checkCancellation\(\)\s+(?:let )?page = try JSONDecoder/);
 }
});
test('closed and externally paused iframe cannot resume or advance from delayed messages',()=>{
 const s=read('NativeYouTubePlayer.swift');
 assert.match(s,/func report\(_ data: \[String: Any\]\) \{\s+guard webView != nil/);
 assert.match(s,/playing = state == 1 && !externallyPaused/);
 assert.match(s,/hasPlayed && error == nil && !externallyPaused/);
 assert.match(s,/func stop\(\) \{\s+externallyPaused = true\s+playing = false/);
});

test('public upload cache is bounded and rate limits honor the server before another network call',()=>{
 const s=read('NativeYouTubePlayer.swift');
 assert.match(s,/currentRecentUploads && currentQuery.isEmpty/);
 assert.match(s,/timeIntervalSince\(cached.date\) < 300/);
 assert.match(s,/uploadCache.count >= 128/);
 assert.match(s,/value\(forHTTPHeaderField: "Retry-After"\)/);
 assert.match(s,/max\(delay, seconds\)/);
 assert.match(s,/if Date\(\) < Self.blockedUntil[\s\S]*?throw SearchError.message[\s\S]*?fetchWithOneTransientRetry\(request\)/);
 assert.match(s,/try Task.checkCancellation\(\)\s+\/\/ Deduplicate/);
});
test('native mute reflects iframe state and external handoff pauses before release',()=>{
 const s=read('NativeYouTubePlayer.swift');
 assert.match(s,/tifloPlayer.isMuted\(\)/);
 assert.match(s,/func toggleMute\(\)[\s\S]*?tifloPlayer.unMute\(\)[\s\S]*?tifloPlayer.mute\(\)/);
 assert.match(s,/func handOffToExternalPlayer\(\) \{\s+pauseForOtherAudio\(\)\s+NativeRemotePlaybackOwner.release\(\.youtube\)/);
 assert.match(s,/engine.handOffToExternalPlayer\(\)\s+openURL\(currentVideo.url\)/);
});

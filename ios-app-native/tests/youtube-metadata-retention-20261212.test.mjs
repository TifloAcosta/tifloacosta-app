import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');
test('cached YouTube descriptions expire independently of local user choices',()=>{
 const s=read('NativeYouTubePersonalLibrary.swift');
 assert.match(s,/age >= 0 && age < 30 \* 24 \* 60 \* 60/);
 assert.match(s,/item\.metadataFetchedAt = nil/);
 assert.match(s,/item\.description = ""/);
 assert.match(s,/item\.title = "https:\/\/youtu\.be\/" \+ item\.id/);
 assert.match(s,/videos\[index\]\.metadataFetchedAt = Date\(\)/);
 assert.match(s,/followedChannels\[index\]\.metadataFetchedAt = Date\(\)/);
 assert.match(s,/var sanitized = strippedVideo\(entry\)/);
 assert.match(read('NativeBackupPersonalData.swift'),/youtubeChannels: youtube\.backupChannels/);
});

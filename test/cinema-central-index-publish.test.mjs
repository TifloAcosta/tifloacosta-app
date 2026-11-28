import assert from 'node:assert/strict';
import test from 'node:test';
import {gunzipSync} from 'node:zlib';
import worker from '../cinema-index-worker/index.mjs';
import {publishPair} from '../scripts/cinema-central-index-publish.mjs';

test('publishes gzip as a pair and retains the active version after a failed update', async () => {
  const storage = new Map();
  const request = new Request('https://tifloacosta.com/multicines-indice/audesc-es.json');
  const env = {CINEMA_INDEX:{get(key, type) {
    const value = storage.get(key);
    if (!value) return null;
    return type === 'json' ? JSON.parse(value) : new Response(value).body;
  }}};
  let edition = 1;
  const now = Date.now();
  const options = {
    now,
    read: sourceID => Buffer.from(JSON.stringify({
      schema:1, sourceID, complete:true, generatedAt:new Date(now).toISOString(),
      hits:[{edition}]
    })),
    get: key => JSON.parse(storage.get(key) ?? 'null'),
    put: (key, value) => storage.set(key, value),
    remove: key => storage.delete(key)
  };
  assert.equal((await worker.fetch(request, env)).status, 503);
  await publishPair(options);
  const current = storage.get('active-pair');
  edition = 2;
  await assert.rejects(publishPair({...options, put(key, value) {
    if (key.endsWith('/audesc-latino')) throw Error('simulated failure');
    storage.set(key, value);
  }}), /simulated failure/);
  assert.equal(storage.get('active-pair'), current);
  await publishPair(options);
  const pair = JSON.parse(storage.get('active-pair'));
  storage.delete(pair.current + '/audesc-latino');
  const response = await worker.fetch(request, env);
  assert.equal(response.headers.get('Content-Encoding'), 'gzip');
  const fallback = JSON.parse(gunzipSync(Buffer.from(await response.arrayBuffer())));
  assert.equal(fallback.hits[0].edition, 1);
});

import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { gzipSync } from 'node:zlib';

const sources = ['audesc-es', 'audesc-latino'];
const hour = 3600000;

export async function publishPair({read, get, put, remove, now = Date.now()}) {
  const payload = await Promise.all(sources.map(async source => {
    const json = await read(source);
    if (json.length > 64 * 1024 * 1024) throw Error('Index exceeds iOS capacity');
    const index = JSON.parse(json);
    const date = Date.parse(index.generatedAt);
    if (index.schema !== 1 || index.sourceID !== source || index.complete !== true ||
        !(date <= now && now - date < hour) || !Array.isArray(index.hits) || !index.hits.length) {
      throw Error('Invalid or stale catalogue');
    }
    const compressed = gzipSync(json);
    if (compressed.length > 25 * 1024 * 1024) throw Error('Compressed index exceeds KV capacity');
    return compressed;
  }));
  const digest = createHash('sha256');
  for (const value of payload) digest.update(value);
  const version = digest.digest('hex').slice(0,32);
  const active = await get('active-pair');
  if (active?.current === version) return payload.map(value => value.length);
  // The workflow must serialize publishers and use a fresh staging directory per run.
  for (const [index, source] of sources.entries()) {
    await put(version + '/' + source, payload[index]);
  }
  await put('active-pair', JSON.stringify({current:version, previous:active?.current}));
  if (/^[a-f0-9]{32}$/.test(active?.previous ?? '') && active.previous !== version) {
    await Promise.allSettled(sources.map(source => remove(active.previous + '/' + source)));
  }
  return payload.map(value => value.length);
}

async function main() {
  const {CLOUDFLARE_ACCOUNT_ID:account, TIFLO_CINEMA_KV_NAMESPACE:namespace,
    TIFLO_CINEMA_KV_TOKEN:token, TIFLO_CINEMA_INDEX_OUTPUT:output} = process.env;
  if (!/^[a-f0-9]{32}$/.test(account ?? '') || !/^[a-f0-9]{32}$/.test(namespace ?? '') ||
      !token || !output) throw Error('Missing dedicated publication configuration');
  const request = (key, method, body) => fetch(
    'https://api.cloudflare.com/client/v4/accounts/' + account +
    '/storage/kv/namespaces/' + namespace + '/values/' + encodeURIComponent(key), {
      method, headers:{Authorization:'Bearer ' + token}, body,
      redirect:'error', signal:AbortSignal.timeout(30000)
    });
  const get = async key => {
    const response = await request(key, 'GET');
    if (response.status === 404) return null;
    if (!response.ok) throw Error('KV pointer unavailable');
    return response.json();
  };
  const put = async (key, body) => {
    const response = await request(key, 'PUT', body);
    if (!response.ok || (await response.json()).success !== true) throw Error('KV publication refused');
  };
  const remove = async key => {
    const response = await request(key, 'DELETE');
    if (!response.ok) throw Error('KV cleanup refused');
  };
  const bytes = await publishPair({read:source=>readFile(resolve(output, source + '.json')), get, put, remove});
  console.log(JSON.stringify({compressedBytes:bytes}));
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  main().catch(() => { console.error('Catalogue pair publication failed'); process.exitCode = 1; });
}

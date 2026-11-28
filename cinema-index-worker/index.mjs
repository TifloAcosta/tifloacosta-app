const route = /^\/multicines-indice\/(audesc-es|audesc-latino)\.json$/;
const versionID = /^[a-f0-9]{32}$/;

export function createWorker(cache = () => globalThis.caches?.default) {
return {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const source = route.exec(url.pathname)?.[1];
    if (!source) return new Response(null, {status:404});
    if (request.method !== 'GET') return new Response(null, {status:405, headers:{Allow:'GET'}});
    // A small bounded edge cache avoids repeated KV reads for the same public index.
    // Only canonical catalogue routes, no user-specific headers or query parameters.
    const cacheKey = new Request(url.origin + url.pathname, {method:'GET'});
    let edge;
    if (ctx?.waitUntil) {
      try {
        edge = cache();
        const cached = await edge?.match(cacheKey);
        if (cached?.status === 200 && versionID.test(cached.headers.get('X-Cinema-Index-Version') ?? '') &&
            cached.headers.get('X-Cinema-Index-Fallback') === 'no' &&
            cached.headers.get('Content-Encoding') === 'gzip') return cached;
      } catch {
        // Cache errors must not block a healthy catalogue.
      }
    }
    try {
      const pair = await env.CINEMA_INDEX.get('active-pair', 'json');
      for (const version of [pair?.current, pair?.previous]) {
        if (!versionID.test(version ?? '')) continue;
        const [spain, latino] = await Promise.all([
          env.CINEMA_INDEX.get(version + '/audesc-es', 'stream'),
          env.CINEMA_INDEX.get(version + '/audesc-latino', 'stream')
        ]);
        const selected = source === 'audesc-es' ? spain : latino;
        const other = source === 'audesc-es' ? latino : spain;
        if (spain && latino) {
          await other.cancel();
          const fallback = version !== pair?.current;
          const response = new Response(selected, {
            encodeBody: 'manual',
            headers: {
              'Content-Type':'application/json; charset=utf-8',
              'Content-Encoding':'gzip',
              'Cache-Control':fallback ? 'no-store' : 'public, max-age=60',
              'X-Content-Type-Options':'nosniff',
              'X-Cinema-Index-Version':version,
              'X-Cinema-Index-Fallback':fallback ? 'yes' : 'no'
            }
          });
          // Never persist fallback responses or errors. Keep the existing compressed stream.
          if (edge && !fallback) {
            try {
              ctx.waitUntil(Promise.resolve(edge.put(cacheKey, response.clone())).catch(() => {}));
            } catch {
              // Best effort only.
            }
          }
          return response;
        }
        await Promise.all([spain?.cancel(), latino?.cancel()]);
      }
    } catch {
      // iOS can search its stored index and query Drive directly while KV recovers.
    }
    return new Response(null, {status:503, headers:{'Cache-Control':'no-store','Retry-After':'60'}});
  }
};
}

export default createWorker();

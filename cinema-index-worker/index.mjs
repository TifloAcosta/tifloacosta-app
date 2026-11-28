const route = /^\/multicines-indice\/(audesc-es|audesc-latino)\.json$/;
const versionID = /^[a-f0-9]{32}$/;

export default {
  async fetch(request, env) {
    const source = route.exec(new URL(request.url).pathname)?.[1];
    if (!source) return new Response(null, {status:404});
    if (request.method !== 'GET') return new Response(null, {status:405, headers:{Allow:'GET'}});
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
          return new Response(selected, {
            encodeBody: 'manual',
            headers: {
              'Content-Type':'application/json; charset=utf-8',
              'Content-Encoding':'gzip',
              'Cache-Control':'public, max-age=60',
              'X-Content-Type-Options':'nosniff'
            }
          });
        }
        await Promise.all([spain?.cancel(), latino?.cancel()]);
      }
    } catch {
      // iOS can search its stored index and query Drive directly while KV recovers.
    }
    return new Response(null, {status:503, headers:{'Cache-Control':'no-store','Retry-After':'60'}});
  }
};

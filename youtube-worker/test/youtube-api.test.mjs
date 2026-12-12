import assert from 'node:assert/strict';
import test from 'node:test';
import {
  resolveChannelId,
  getAccountVideoState,
  subscribe,
  unsubscribe,
  like,
  unlike,
  comment,
  searchVideos,
  listPlaylistVideos
} from '../src/youtube-api.js';

const token = 'access-token';
const videoId = 'abcDEF123_-';

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json' }
  });
}

test('resolveChannelId queries only the TifloAcosta handle', async () => {
  let seen;
  const channelId = await resolveChannelId(token, async (url, options) => {
    seen = { url: String(url), options };
    return jsonResponse({ items: [{ id: 'CHANNEL_ID' }] });
  });
  assert.equal(channelId, 'CHANNEL_ID');
  assert.equal(seen.url, 'https://www.googleapis.com/youtube/v3/channels?part=id&forHandle=%40tifloacosta');
  assert.equal(seen.options.method, 'GET');
  assert.equal(seen.options.headers.Authorization, `Bearer ${token}`);
});

test('getAccountVideoState returns normalized subscription and rating', async () => {
  const calls = [];
  const state = await getAccountVideoState(token, videoId, async (url, options) => {
    calls.push({ url: String(url), options });
    if (String(url).includes('/channels?')) return jsonResponse({ items: [{ id: 'CHANNEL_ID' }] });
    if (String(url).includes('/videos?')) return jsonResponse({ items: [{ snippet: { channelId: 'CHANNEL_ID' } }] });
    if (String(url).includes('/subscriptions?')) return jsonResponse({ items: [{ id: 'sub-1' }] });
    if (String(url).includes('/videos/getRating?')) return jsonResponse({ items: [{ videoId, rating: 'like' }] });
    throw new Error(`unexpected URL ${url}`);
  });
  assert.deepEqual(state, { subscribed: true, rating: 'like' });
  assert.equal(calls[0].url, `https://www.googleapis.com/youtube/v3/videos?part=snippet&id=${videoId}`);
  assert.equal(calls[1].url, 'https://www.googleapis.com/youtube/v3/subscriptions?part=id&mine=true&forChannelId=CHANNEL_ID&maxResults=1');
  assert.equal(calls[2].url, `https://www.googleapis.com/youtube/v3/videos/getRating?id=${videoId}`);
});

test('getAccountVideoState normalizes unknown or absent ratings to none', async () => {
  const state = await getAccountVideoState(token, videoId, async url => {
    if (String(url).includes('/channels?')) return jsonResponse({ items: [{ id: 'CHANNEL_ID' }] });
    if (String(url).includes('/videos?')) return jsonResponse({ items: [{ snippet: { channelId: 'CHANNEL_ID' } }] });
    if (String(url).includes('/subscriptions?')) return jsonResponse({ items: [] });
    return jsonResponse({ items: [{ videoId, rating: 'unspecified-value' }] });
  });
  assert.deepEqual(state, { subscribed: false, rating: 'none' });
});

test('subscribe is idempotent when already subscribed', async () => {
  const calls = [];
  const result = await subscribe(token, async (url, options) => {
    calls.push({ url: String(url), options });
    if (String(url).includes('/channels?')) return jsonResponse({ items: [{ id: 'CHANNEL_ID' }] });
    if (String(url).includes('/subscriptions?')) return jsonResponse({ items: [{ id: 'sub-1' }] });
    throw new Error('insert must not be called');
  });
  assert.deepEqual(result, { subscribed: true, changed: false });
  assert.equal(calls.length, 2);
});

test('subscribe inserts the TifloAcosta channel when needed', async () => {
  const calls = [];
  const result = await subscribe(token, async (url, options) => {
    calls.push({ url: String(url), options });
    if (String(url).includes('/channels?')) return jsonResponse({ items: [{ id: 'CHANNEL_ID' }] });
    if (options.method === 'GET') return jsonResponse({ items: [] });
    return jsonResponse({ id: 'new-subscription' });
  });
  assert.deepEqual(result, { subscribed: true, changed: true });
  const insert = calls.at(-1);
  assert.equal(insert.url, 'https://www.googleapis.com/youtube/v3/subscriptions?part=snippet');
  assert.equal(insert.options.method, 'POST');
  assert.deepEqual(JSON.parse(insert.options.body), {
    snippet: { resourceId: { kind: 'youtube#channel', channelId: 'CHANNEL_ID' } }
  });
});

test('like rates only the requested valid video as like', async () => {
  let seen;
  const result = await like(token, videoId, async (url, options) => {
    seen = { url: String(url), options };
    return new Response(null, { status: 204 });
  });
  assert.deepEqual(result, { rating: 'like' });
  assert.equal(seen.url, `https://www.googleapis.com/youtube/v3/videos/rate?id=${videoId}&rating=like`);
  assert.equal(seen.options.method, 'POST');
});

test('comment resolves the selected video channel and includes channelId in a top-level comment', async () => {
  const calls = [];
  const result = await comment(token, videoId, 'Texto del comentario', async (url, options) => {
    calls.push({ url: String(url), options });
    if (String(url).includes('/videos?')) return jsonResponse({ items: [{ snippet: { channelId: 'CHANNEL_ID' } }] });
    return jsonResponse({ id: 'thread-1' });
  });
  assert.deepEqual(result, { commented: true });
  assert.equal(calls[0].url, `https://www.googleapis.com/youtube/v3/videos?part=snippet&id=${videoId}`);
  const insert = calls[1];
  assert.equal(insert.url, 'https://www.googleapis.com/youtube/v3/commentThreads?part=snippet');
  assert.equal(insert.options.method, 'POST');
  assert.deepEqual(JSON.parse(insert.options.body), {
    snippet: {
      channelId: 'CHANNEL_ID',
      videoId,
      topLevelComment: { snippet: { textOriginal: 'Texto del comentario' } }
    }
  });
});

test('comment preserves safe YouTube rejection reasons for diagnosis', async () => {
  let calls = 0;
  await assert.rejects(
    () => comment(token, videoId, 'hello', async url => {
      calls += 1;
      if (String(url).includes('/videos?')) return jsonResponse({ items: [{ snippet: { channelId: 'CHANNEL_ID' } }] });
      return jsonResponse({
        error: { message: 'private Google body', errors: [{ reason: 'ineligibleAccount' }] }
      }, 403);
    }),
    error => error?.code === 'INELIGIBLE_ACCOUNT' && error?.status === 403 && !String(error).includes('private Google body')
  );
  assert.equal(calls, 2);
});

test('invalid video IDs are rejected before any request', async () => {
  let called = false;
  const fetchImpl = async () => { called = true; return jsonResponse({}); };
  await assert.rejects(() => like(token, 'not valid', fetchImpl), error => error?.code === 'INVALID_VIDEO_ID');
  await assert.rejects(() => comment(token, 'short', 'hello', fetchImpl), error => error?.code === 'INVALID_VIDEO_ID');
  assert.equal(called, false);
});

test('YouTube errors are normalized without exposing response bodies', async () => {
  await assert.rejects(
    () => comment(token, videoId, 'hello', async url => {
      if (String(url).includes('/videos?')) return jsonResponse({ items: [{ snippet: { channelId: 'CHANNEL_ID' } }] });
      return jsonResponse({
        error: { message: 'private Google body', errors: [{ reason: 'commentsDisabled' }] }
      }, 403);
    }),
    error => error?.code === 'COMMENTS_DISABLED' && error?.status === 403 && !String(error).includes('private Google body')
  );
  await assert.rejects(
    () => like(token, videoId, async () => jsonResponse({ error: { message: 'secret detail' } }, 401)),
    error => error?.code === 'AUTH_REVOKED' && error?.status === 401 && !String(error).includes('secret detail')
  );
});


test('searchVideos returns normalized public video results and durations', async () => {
  const calls = [];
  const result = await searchVideos('api-key', 'VoiceOver iPhone', '', async (url, options) => {
    const target = String(url);
    calls.push({ target, options });
    if (target.includes('/search?')) {
      return jsonResponse({
        nextPageToken: 'NEXT_TOKEN',
        items: [{
          id: { videoId: 'abcDEF123_-' },
          snippet: {
            title: 'Accessible video',
            channelTitle: 'Example channel',
            publishedAt: '2026-10-01T12:00:00Z',
            description: 'Description',
            thumbnails: { medium: { url: 'https://img.example/video.jpg' } }
          }
        }]
      });
    }
    if (target.includes('/videos?')) {
      return jsonResponse({
        items: [{ id: 'abcDEF123_-', contentDetails: { duration: 'PT1H2M3S' } }]
      });
    }
    throw new Error(`unexpected URL ${target}`);
  });

  assert.deepEqual(result, {
    items: [{
      kind: 'video',
      id: 'abcDEF123_-',
      title: 'Accessible video',
      channelTitle: 'Example channel',
      publishedAt: '2026-10-01T12:00:00Z',
      description: 'Description',
      thumbnail: 'https://img.example/video.jpg',
      durationSeconds: 3723
    }],
    nextPageToken: 'NEXT_TOKEN'
  });
  assert.equal(calls.length, 2);
  assert.match(calls[0].target, /type=video/);
  assert.match(calls[0].target, /maxResults=10/);
  assert.match(calls[0].target, /safeSearch=moderate/);
  assert.match(calls[0].target, /key=api-key/);
  assert.equal(calls[0].options.headers.Accept, 'application/json');
});

test('searchVideos validates the query before calling YouTube', async () => {
  let called = false;
  await assert.rejects(
    () => searchVideos('api-key', ' ', '', async () => { called = true; return jsonResponse({}); }),
    error => error?.code === 'INVALID_SEARCH' && error?.status === 400
  );
  assert.equal(called, false);
});


test('Native subscriber actions target the actual channel of each selected video', async () => {
  const calls = [];
  const fetchImpl = async (url, options) => {
    const target = String(url);
    calls.push({ target, method: options.method || 'GET', body: options.body });
    if (target.includes('/videos?')) return jsonResponse({ items: [{ snippet: { channelId: 'UC_OTHER_CHANNEL' } }] });
    if (target.includes('/subscriptions?') && options.method === 'GET') return jsonResponse({ items: [] });
    if (target.includes('/subscriptions?') && options.method === 'POST') return jsonResponse({ id: 'created' });
    throw new Error('unexpected request ' + target);
  };
  const result = await subscribe(token, videoId, fetchImpl);
  assert.deepEqual(result, { subscribed: true, changed: true });
  assert.equal(JSON.parse(calls.at(-1).body).snippet.resourceId.channelId, 'UC_OTHER_CHANNEL');
  assert.equal(calls.some(call => call.target.includes('/channels?')), false);
});

test('Cancel subscription uses subscription ID and unlike uses rating none', async () => {
  const calls = [];
  const fetchImpl = async (url, options) => {
    const target = String(url);
    calls.push({ target, method: options.method || 'GET' });
    if (target.includes('/videos?')) return jsonResponse({ items: [{ snippet: { channelId: 'UC_VIDEO' } }] });
    if (target.includes('/subscriptions?') && options.method === 'GET') return jsonResponse({ items: [{ id: 'sub-123' }] });
    if (options.method === 'DELETE') return new Response(null, { status: 204 });
    if (target.includes('/videos/rate?')) return new Response(null, { status: 204 });
    throw new Error('unexpected ' + target);
  };
  assert.deepEqual(await unsubscribe(token, videoId, fetchImpl), { subscribed: false, changed: true });
  assert.ok(calls.some(x => x.method === 'DELETE' && x.target.endsWith('/subscriptions?id=sub-123')));
  assert.deepEqual(await unlike(token, videoId, fetchImpl), { rating: 'none' });
  assert.ok(calls.some(x => x.method === 'POST' && x.target.endsWith('rating=none')));
});

test('Missing video or incorrect video ID does not guess channel identity', async () => {
  await assert.rejects(
    () => subscribe(token, videoId, async () => jsonResponse({ items: [] })),
    error => error?.code === 'VIDEO_NOT_FOUND'
  );
  await assert.rejects(
    () => unsubscribe(token, 'bad', async () => { throw new Error('should not fetch'); }),
    error => error?.code === 'INVALID_VIDEO_ID'
  );
});


test('search by channel returns native channel results without asking for video durations', async () => {
  const channelId = 'UC' + 'a'.repeat(22);
  const calls = [];
  const page = await searchVideos('api-key', 'accesibilidad', '', async url => {
    calls.push(String(url));
    return jsonResponse({ items: [{
      id: { channelId },
      snippet: { title: 'Canal accesible', channelTitle: 'Canal accesible', description: 'Canal de prueba' }
    }] });
  }, { filter: 'channel' });
  assert.equal(page.items.length, 1);
  assert.equal(page.items[0].kind, 'channel');
  assert.equal(page.items[0].channelId, channelId);
  assert.equal(calls.length, 1);
  assert.match(calls[0], /type=channel/);
});

test('short videos use the official duration filter, not a fictitious Shorts API', async () => {
  const requests = [];
  const page = await searchVideos('api-key', 'accesibilidad', '', async url => {
    requests.push(String(url));
    return jsonResponse({ items: [] });
  }, { filter: 'short' });
  assert.deepEqual(page.items, []);
  assert.ok(requests[0].includes('videoDuration=short'));
});

test('authenticated subscription list returns channel IDs, titles and pagination only', async () => {
  const channelId = 'UC' + 'b'.repeat(22);
  const { listMySubscriptions } = await import('../src/youtube-api.js');
  let request;
  const page = await listMySubscriptions('auth-token', 'NEXT_TOKEN', async (url, options) => {
    request = { url: String(url), options };
    return jsonResponse({
      nextPageToken: 'MORE',
      items: [{ snippet: { resourceId: { channelId }, title: 'Mi canal', description: 'Descripción' } }]
    });
  });
  assert.deepEqual(page, {
    items: [{ id: channelId, title: 'Mi canal', description: 'Descripción' }],
    nextPageToken: 'MORE'
  });
  assert.match(request.url, /mine=true/);
  assert.match(request.url, /pageToken=NEXT_TOKEN/);
  assert.equal(request.options.headers.Authorization, 'Bearer auth-token');
});

test('channel videos browse does not require entering a search phrase', async () => {
  const channelId = 'UC' + 'c'.repeat(22);
  let firstURL = '';
  await searchVideos('api-key', '', '', async url => {
    firstURL ||= String(url);
    return jsonResponse({ items: [] });
  }, { channelId });
  assert.match(firstURL, /channelId=UC/);
  assert.match(firstURL, /order=date/);
  assert.doesNotMatch(firstURL, /q=/);
});

test('channel search preserves the search phrase while blank channel browsing remains unfiltered', async () => {
  const channelId = 'UC' + 'c'.repeat(22);
  let searchURL = '';
  await searchVideos('api-key', '  braille accesible  ', '', async url => {
    searchURL ||= String(url);
    return jsonResponse({ items: [] });
  }, { channelId });
  const params = new URL(searchURL).searchParams;
  assert.equal(params.get('channelId'), channelId);
  assert.equal(params.get('q'), 'braille accesible');
  assert.equal(params.get('type'), 'video');
  assert.equal(params.get('order'), 'date');
});


test('playlist search and the All filter include real YouTube playlists', async () => {
  const id = 'PL' + 'a'.repeat(32);
  for (const filter of ['playlist', 'all']) {
    const requests = [];
    const page = await searchVideos('key', 'accesibilidad', '', async url => {
      requests.push(String(url));
      return jsonResponse({ items: [{
        id: { playlistId: id },
        snippet: { title: 'Audiodescripción', channelTitle: 'Ejemplo',
          description: 'Vídeos descritos' }
      }], nextPageToken: 'MORE' });
    }, { filter });
    assert.equal(page.items.length, 1);
    assert.deepEqual(page.items[0].kind, 'playlist');
    assert.equal(page.items[0].playlistId, id);
    assert.equal(page.nextPageToken, 'MORE');
    assert.match(new URL(requests[0]).searchParams.get('type'),
      filter === 'all' ? /playlist/ : /^playlist$/);
    assert.equal(requests.length, 1, 'search playlists needs no video-duration requests');
  }
});

test('playlist items retain source order and handle pagination and private videos', async () => {
  const id = 'PL' + 'b'.repeat(32);
  const calls = [];
  const page = await listPlaylistVideos('key', id, 'NEXT_PAGE', async url => {
    const target = String(url);
    calls.push(target);
    if (target.includes('/playlistItems?')) {
      return jsonResponse({
        nextPageToken: 'MORE',
        items: [
          { snippet: { title: 'Primera', position: 0, videoOwnerChannelTitle: 'Canal A',
              resourceId: { videoId: 'abcdefghijk' } }, contentDetails: { videoId: 'abcdefghijk' } },
          { snippet: { title: 'Private video', position: 1,
              resourceId: { videoId: '12345678901' } }, contentDetails: { videoId: '12345678901' } },
          { snippet: { title: 'Segunda', position: 2, videoOwnerChannelTitle: 'Canal B',
              resourceId: { videoId: 'ABCDEFGHIJK' } }, contentDetails: { videoId: 'ABCDEFGHIJK' } }
        ]
      });
    }
    if (target.includes('/videos?')) {
      assert.equal(new URL(target).searchParams.get('id'), 'abcdefghijk,ABCDEFGHIJK');
      return jsonResponse({ items: [
        { id: 'abcdefghijk', contentDetails: { duration: 'PT1M' } },
        { id: 'ABCDEFGHIJK', contentDetails: { duration: 'PT2M' } }
      ] });
    }
    throw new Error('Unexpected service call: ' + target);
  });
  assert.equal(new URL(calls[0]).searchParams.get('pageToken'), 'NEXT_PAGE');
  assert.equal(new URL(calls[0]).searchParams.get('playlistId'), id);
  assert.deepEqual(page.items.map(item => [item.id, item.position, item.durationSeconds]),
    [['abcdefghijk', 0, 60], ['ABCDEFGHIJK', 2, 120]]);
  assert.equal(page.nextPageToken, 'MORE');
});

test('invalid playlists and missing credentials fail before any API call', async () => {
  await assert.rejects(
    () => listPlaylistVideos('key', '../private', '', async () => { throw Error('not called'); }),
    error => error?.code === 'INVALID_PLAYLIST'
  );
  await assert.rejects(
    () => listPlaylistVideos('', 'PL' + 'z'.repeat(32), '', async () => { throw Error('not called'); }),
    error => error?.code === 'SEARCH_UNAVAILABLE'
  );
});


test('subscription updates use official uploads playlist, not expensive search.list', async () => {
  const channelId = 'UC' + 'x'.repeat(22);
  const playlistId = 'UU' + 'x'.repeat(22);
  const videoId = 'abcDEF123_-';
  const calls = [];
  const page = await searchVideos('key', '', 'NEXT', async raw => {
    const url = new URL(raw);
    calls.push(url.pathname);
    if (url.pathname.endsWith('/channels')) {
      assert.equal(url.searchParams.get('id'), channelId);
      assert.equal(url.searchParams.get('part'), 'contentDetails');
      return jsonResponse({ items: [{ contentDetails: { relatedPlaylists: { uploads: playlistId } } }] });
    }
    if (url.pathname.endsWith('/playlistItems')) {
      assert.equal(url.searchParams.get('playlistId'), playlistId);
      assert.equal(url.searchParams.get('pageToken'), 'NEXT');
      return jsonResponse({ items: [
        { contentDetails: { videoId, videoPublishedAt: '2026-11-27T12:00:00Z' },
          snippet: { title: 'Recent video', channelTitle: 'Channel', publishedAt: '2026-11-28T12:00:00Z', position: 0 } },
        { contentDetails: { videoId: 'private1234' }, snippet: { title: 'Private video', position: 1 } }
      ], nextPageToken: 'AFTER' });
    }
    if (url.pathname.endsWith('/videos')) {
      assert.equal(url.searchParams.get('id'), videoId);
      return jsonResponse({ items: [{ id: videoId, contentDetails: { duration: 'PT2M' } }] });
    }
    throw new Error('Unexpected request: ' + url.pathname);
  }, { channelId, recentUploads: true });
  assert.equal(calls.length, 3);
  assert.ok(calls.every(path => !path.endsWith('/search')));
  assert.equal(page.items.length, 1);
  assert.equal(page.items[0].id, videoId);
  assert.equal(page.items[0].publishedAt, '2026-11-27T12:00:00Z');
  assert.equal(page.items[0].durationSeconds, 120);
  assert.equal(page.nextPageToken, 'AFTER');
});


test('upcoming broadcasts use the official upcoming video filter without changing live search', async () => {
  for (const filter of ['live', 'upcoming']) {
    const calls = [];
    const result = await searchVideos('key', 'accesibilidad', 'NEXT', async raw => {
      calls.push(new URL(raw));
      return jsonResponse({ items: [], nextPageToken: 'MORE' });
    }, { filter });
    assert.equal(calls.length, 1);
    assert.equal(calls[0].searchParams.get('type'), 'video');
    assert.equal(calls[0].searchParams.get('eventType'), filter);
    assert.equal(calls[0].searchParams.get('q'), 'accesibilidad');
    assert.equal(calls[0].searchParams.get('pageToken'), 'NEXT');
    assert.equal(calls[0].searchParams.has('videoDuration'), false);
    assert.equal(result.nextPageToken, 'MORE');
  }
});

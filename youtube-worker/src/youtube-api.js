const API_ROOT = 'https://www.googleapis.com/youtube/v3/';
const VIDEO_ID_RE = /^[A-Za-z0-9_-]{11}$/;
const PLAYLIST_ID_RE = /^[A-Za-z0-9_-]{10,150}$/;

function typedError(code, status = 400) {
  const error = new Error(code);
  error.code = code;
  error.status = status;
  return error;
}

function validVideoId(videoId) {
  const value = String(videoId || '').trim();
  if (!VIDEO_ID_RE.test(value)) throw typedError('INVALID_VIDEO_ID', 400);
  return value;
}

function safeYouTubeReason(reason, status) {
  if (reason === 'commentsDisabled') return 'COMMENTS_DISABLED';
  if (reason === 'videoNotFound') return 'VIDEO_NOT_FOUND';
  if (reason === 'channelNotFound') return 'CHANNEL_NOT_FOUND';
  if (reason === 'ineligibleAccount') return 'INELIGIBLE_ACCOUNT';
  if (reason === 'forbidden') return 'YOUTUBE_FORBIDDEN';
  if (reason === 'insufficientPermissions') return 'INSUFFICIENT_PERMISSIONS';
  if (reason === 'commentTextTooLong') return 'COMMENT_TOO_LONG';
  if (reason === 'channelOrVideoIdMissing' || reason === 'invalidCommentThreadMetadata') return 'INVALID_COMMENT_METADATA';
  if (reason === 'processingFailure') return 'PROCESSING_FAILURE';
  if (reason === 'quotaExceeded' || reason === 'dailyLimitExceeded') return 'QUOTA_EXCEEDED';
  if (reason === 'rateLimitExceeded') return 'RATE_LIMITED';
  if (status === 401 || reason === 'authError' || reason === 'invalidCredentials') return 'AUTH_REVOKED';
  if (status === 404) return 'VIDEO_NOT_FOUND';
  return 'YOUTUBE_ERROR';
}

async function youtubeError(response) {
  let reason = '';
  try {
    const data = await response.json();
    reason = String(data?.error?.errors?.[0]?.reason || '');
  } catch {}
  return typedError(safeYouTubeReason(reason, response.status), response.status);
}

async function youtubeFetch(path, { accessToken, method = 'GET', body, fetchImpl = fetch } = {}) {
  const response = await fetchImpl(`${API_ROOT}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${accessToken}`,
      ...(body ? { 'Content-Type': 'application/json' } : {})
    },
    body: body ? JSON.stringify(body) : undefined
  });
  if (!response.ok) throw await youtubeError(response);
  if (response.status === 204) return null;
  return response.json();
}

function query(resource, entries) {
  const params = new URLSearchParams();
  for (const [key, value] of entries) params.append(key, value);
  return `${resource}?${params.toString()}`;
}

async function subscriptionRecord(accessToken, channelId, fetchImpl) {
  const data = await youtubeFetch(query('subscriptions', [
    ['part', 'id'],
    ['mine', 'true'],
    ['forChannelId', channelId],
    ['maxResults', '1']
  ]), { accessToken, fetchImpl });
  return Array.isArray(data?.items) ? data.items[0] || null : null;
}

async function subscriptionState(accessToken, channelId, fetchImpl) {
  return Boolean(await subscriptionRecord(accessToken, channelId, fetchImpl));
}

function normalizeRating(value) {
  return value === 'like' || value === 'dislike' ? value : 'none';
}

export async function resolveChannelId(accessToken, fetchImpl = fetch) {
  const data = await youtubeFetch(query('channels', [
    ['part', 'id'],
    ['forHandle', '@tifloacosta']
  ]), { accessToken, fetchImpl });
  const channelId = String(data?.items?.[0]?.id || '').trim();
  if (!channelId) throw typedError('YOUTUBE_ERROR', 502);
  return channelId;
}

// Resolver el canal propietario de cada vídeo; buscar en todo YouTube no
// debe suscribir automáticamente a TifloAcosta.
async function videoChannelId(accessToken, videoId, fetchImpl) {
  const id = validVideoId(videoId);
  const details = await youtubeFetch(query('videos', [
    ['part', 'snippet'],
    ['id', id]
  ]), { accessToken, fetchImpl });
  const channelId = String(details?.items?.[0]?.snippet?.channelId || '').trim();
  if (!channelId) throw typedError('VIDEO_NOT_FOUND', 404);
  return channelId;
}

async function targetChannelId(accessToken, videoId, fetchImpl) {
  return videoId ? videoChannelId(accessToken, videoId, fetchImpl)
    : resolveChannelId(accessToken, fetchImpl);
}

export async function getAccountVideoState(accessToken, videoId, fetchImpl = fetch) {
  const id = validVideoId(videoId);
  const channelId = await targetChannelId(accessToken, id, fetchImpl);
  const subscribed = await subscriptionState(accessToken, channelId, fetchImpl);
  const ratingData = await youtubeFetch(query('videos/getRating', [['id', id]]), {
    accessToken, fetchImpl
  });
  return { subscribed, rating: normalizeRating(ratingData?.items?.[0]?.rating) };
}

// Compatibilidad: la antigua web invoca subscribe(token, fetchImpl) y
// suscribe a TifloAcosta. iOS indica explícitamente el vídeo seleccionado.
export async function subscribe(accessToken, videoIdOrFetchImpl = '', fetchImpl = fetch) {
  const legacy = typeof videoIdOrFetchImpl === 'function';
  const videoId = legacy ? '' : videoIdOrFetchImpl;
  const client = legacy ? videoIdOrFetchImpl : fetchImpl;
  const channelId = await targetChannelId(accessToken, videoId, client);
  if (await subscriptionState(accessToken, channelId, client)) {
    return { subscribed: true, changed: false };
  }
  await youtubeFetch(query('subscriptions', [['part', 'snippet']]), {
    accessToken, method: 'POST', body: {
      snippet: { resourceId: { kind: 'youtube#channel', channelId } }
    }, fetchImpl: client
  });
  return { subscribed: true, changed: true };
}

export async function unsubscribe(accessToken, videoId, fetchImpl = fetch) {
  const channelId = await targetChannelId(accessToken, videoId, fetchImpl);
  const record = await subscriptionRecord(accessToken, channelId, fetchImpl);
  if (!record) return { subscribed: false, changed: false };
  const subscriptionId = String(record.id || '').trim();
  if (!subscriptionId) throw typedError('YOUTUBE_ERROR', 502);
  await youtubeFetch(query('subscriptions', [['id', subscriptionId]]), {
    accessToken, method: 'DELETE', fetchImpl
  });
  return { subscribed: false, changed: true };
}

export async function like(accessToken, videoId, fetchImpl = fetch) {
  return rate(accessToken, videoId, 'like', fetchImpl);
}

export async function unlike(accessToken, videoId, fetchImpl = fetch) {
  return rate(accessToken, videoId, 'none', fetchImpl);
}

async function rate(accessToken, videoId, rating, fetchImpl) {
  const id = validVideoId(videoId);
  await youtubeFetch(query('videos/rate', [['id', id], ['rating', rating]]), {
    accessToken, method: 'POST', fetchImpl
  });
  return { rating };
}

export async function comment(accessToken, videoId, text, fetchImpl = fetch) {
  const id = validVideoId(videoId);
  const cleanText = String(text || '').trim();
  if (!cleanText) throw typedError('INVALID_COMMENT', 400);
  if (cleanText.length > 10000) throw typedError('COMMENT_TOO_LONG', 400);
  const channelId = await targetChannelId(accessToken, id, fetchImpl);
  await youtubeFetch(query('commentThreads', [['part', 'snippet']]), {
    accessToken, method: 'POST', body: {
      snippet: {
        channelId, videoId: id,
        topLevelComment: { snippet: { textOriginal: cleanText } }
      }
    }, fetchImpl
  });
  return { commented: true };
}


function parseIsoDuration(value) {
  const match = String(value || '').match(/^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$/);
  if (!match) return 0;
  const days = Number(match[1] || 0);
  const hours = Number(match[2] || 0);
  const minutes = Number(match[3] || 0);
  const seconds = Number(match[4] || 0);
  return days * 86400 + hours * 3600 + minutes * 60 + seconds;
}

function validSearchTerm(value) {
  const queryText = String(value || '').trim().replace(/\s+/g, ' ');
  if (queryText.length < 2 || queryText.length > 100) throw typedError('INVALID_SEARCH', 400);
  return queryText;
}

function validPageToken(value) {
  const token = String(value || '').trim();
  if (!token) return '';
  if (token.length > 256 || !/^[A-Za-z0-9_-]+$/.test(token)) throw typedError('INVALID_SEARCH', 400);
  return token;
}

async function youtubeKeyFetch(path, apiKey, fetchImpl = fetch) {
  const key = String(apiKey || '').trim();
  if (!key) throw typedError('SEARCH_UNAVAILABLE', 503);
  const separator = path.includes('?') ? '&' : '?';
  const response = await fetchImpl(`${API_ROOT}${path}${separator}key=${encodeURIComponent(key)}`, {
    method: 'GET',
    headers: { Accept: 'application/json' }
  });
  if (!response.ok) throw await youtubeError(response);
  return response.json();
}

// Public comment data is returned only on explicit requests, as plain text.
const COMMENT_ID_RE = /^[A-Za-z0-9_.-]{1,256}$/;
function validCommentId(value) {
  const id = typeof value === 'string' ? value.trim() : '';
  if (!COMMENT_ID_RE.test(id)) throw typedError('INVALID_COMMENT', 400);
  return id;
}
function publicComment(item, replyCount = 0) {
  const id = String(item?.id || '');
  if (!COMMENT_ID_RE.test(id)) return null;
  const snippet = item?.snippet || {};
  return {
    id,
    author: String(snippet.authorDisplayName || '').slice(0, 256),
    text: String(snippet.textDisplay || '').slice(0, 10000),
    publishedAt: String(snippet.publishedAt || ''),
    replyCount: Math.max(0, Math.min(2147483647, Number(replyCount) || 0))
  };
}
export async function listVideoComments(apiKey, videoId, pageToken = '', fetchImpl = fetch) {
  const id = validVideoId(videoId);
  const token = validPageToken(pageToken);
  const entries = [['part','snippet'],['videoId',id],['maxResults','10'],['textFormat','plainText'],['order','time']];
  if (token) entries.push(['pageToken',token]);
  const data = await youtubeKeyFetch(query('commentThreads',entries),apiKey,fetchImpl);
  return {items:(Array.isArray(data?.items)?data.items:[]).slice(0,10).flatMap(thread=>{
    if (thread?.snippet?.videoId !== id || thread?.snippet?.isPublic === false) return [];
    const item = publicComment(thread.snippet.topLevelComment,thread.snippet.totalReplyCount);
    return item ? [item] : [];
  }),nextPageToken:String(data?.nextPageToken || '')};
}
export async function listCommentReplies(apiKey, parentId, pageToken = '', fetchImpl = fetch) {
  const id = validCommentId(parentId);
  const token = validPageToken(pageToken);
  const entries = [['part','snippet'],['parentId',id],['maxResults','10'],['textFormat','plainText']];
  if (token) entries.push(['pageToken',token]);
  const data = await youtubeKeyFetch(query('comments',entries),apiKey,fetchImpl);
  return {items:(Array.isArray(data?.items)?data.items:[]).slice(0,10).flatMap(reply=>{
    if(reply?.snippet?.parentId !== id) return [];
    const item = publicComment(reply);
    return item ? [item] : [];
  }),nextPageToken:String(data?.nextPageToken || '')};
}
export async function publishCommentReply(accessToken, videoId, parentId, text, fetchImpl = fetch) {
  const video = validVideoId(videoId);
  const parent = validCommentId(parentId);
  const cleaned = typeof text === 'string' ? text.trim() : '';
  if (!cleaned) throw typedError('INVALID_COMMENT',400);
  if (cleaned.length > 10000) throw typedError('COMMENT_TOO_LONG',400);
  // Recheck target with Google, not just the client-supplied video identifier.
  const data = await youtubeFetch(query('comments',[['part','snippet'],['id',parent],['textFormat','plainText']]),{accessToken,fetchImpl});
  const found = (Array.isArray(data?.items)?data.items:[]).find(item=>item?.id===parent);
  if (!found || found.snippet?.parentId || found.snippet?.videoId !== video) throw typedError('INVALID_COMMENT',400);
  const created = await youtubeFetch(query('comments',[['part','snippet']]),{
    accessToken,method:'POST',body:{snippet:{parentId:parent,textOriginal:cleaned}},fetchImpl
  });
  if (!created?.id || created.snippet?.parentId !== parent) throw typedError('YOUTUBE_ERROR',502);
  return {commented:true};
}

export async function listMySubscriptions(accessToken, pageToken = '', fetchImpl = fetch) {
  const token = validPageToken(pageToken);
  const entries = [
    ['part', 'snippet'],
    ['mine', 'true'],
    ['maxResults', '10'],
    ['order', 'alphabetical']
  ];
  if (token) entries.push(['pageToken', token]);
  const data = await youtubeFetch(query('subscriptions', entries), { accessToken, fetchImpl });
  return {
    items: (Array.isArray(data?.items) ? data.items : []).flatMap(item => {
      const id = String(item?.snippet?.resourceId?.channelId || '').trim();
      if (!/^UC[A-Za-z0-9_-]{22}$/.test(id)) return [];
      return [{
        id,
        title: String(item?.snippet?.title || ''),
        description: String(item?.snippet?.description || '')
      }];
    }),
    nextPageToken: String(data?.nextPageToken || '')
  };
}

// El filtro "short" aplica el filtro oficial de duración (<4 minutos),
// que NO equivale a la categoría Shorts de la aplicación de YouTube.
export async function listVideoCategories(apiKey, regionCode, language, fetchImpl = fetch) {
  const region = String(regionCode || '').toUpperCase();
  const hl = String(language || 'en');
  if (!/^[A-Z]{2}$/.test(region) || !['es','en','fr','de','it','pt'].includes(hl)) throw typedError('INVALID_SEARCH',400);
  const data = await youtubeKeyFetch(query('videoCategories',[
    ['part','snippet'],['regionCode',region],['hl',hl]
  ]),apiKey,fetchImpl);
  return {items:(Array.isArray(data?.items)?data.items:[]).slice(0,100).flatMap(item=>{
    const id = String(item?.id || '');
    const title = String(item?.snippet?.title || '').trim().slice(0,256);
    return /^[1-9][0-9]{0,3}$/.test(id) && title && item.snippet.assignable === true ? [{id,title}] : [];
  })};
}

// Categories are fetched from Google's official regional catalogue. An explicit
// category filter preserves its region across pagination, including blank queries.
export async function searchVideos(apiKey, searchTerm, pageToken = '', fetchImpl = fetch, options = {}) {
  const channelId = String(options.channelId || '').trim();
  if (channelId && !/^UC[A-Za-z0-9_-]{22}$/.test(channelId)) {
    throw typedError('INVALID_CHANNEL', 400);
  }
  const allowed = new Set(['video', 'all', 'channel', 'playlist', 'short', 'live', 'captions', 'upcoming']);
  const filter = String(options.filter || 'video');
  const category = /^category:([1-9][0-9]{0,3}):([A-Z]{2})$/.exec(filter);
  if (!allowed.has(filter) && !category || category && channelId) throw typedError('INVALID_SEARCH', 400);
  // Browsing a channel accepts an empty query; searching within it must
  // preserve the user's words instead of silently discarding them.
  const normalizedTerm = String(searchTerm || '').trim();
  const q = (channelId || category) && !normalizedTerm ? '' : validSearchTerm(searchTerm);
  const token = validPageToken(pageToken);
  // A channel's official uploads playlist costs far less quota than search.list.
  // Keep normal channel browsing and query/filter semantics unchanged.
  if (options.recentUploads && channelId && !q && filter === 'video') {
    const data = await youtubeKeyFetch(query('channels', [
      ['part', 'contentDetails'], ['id', channelId]
    ]), apiKey, fetchImpl);
    const uploads = String(data?.items?.[0]?.contentDetails?.relatedPlaylists?.uploads || '');
    if (!PLAYLIST_ID_RE.test(uploads)) throw typedError('CHANNEL_NOT_FOUND', 404);
    return listPlaylistVideos(apiKey, uploads, token, fetchImpl);
  }
  const entries = [
    ['part', 'snippet'],
    ['type', channelId ? 'video' : filter === 'all' ? 'video,channel,playlist' : filter === 'channel' ? 'channel' : filter === 'playlist' ? 'playlist' : 'video'],
    ['maxResults', '10'],
    ['safeSearch', 'moderate']
  ];
  if (q) entries.push(['q', q]);
  if (category) entries.push(['videoCategoryId',category[1]],['regionCode',category[2]]);
  if (channelId) {
    entries.push(['channelId', channelId], ['order', 'date']);
  }
  if (filter === 'short') entries.push(['videoDuration', 'short']);
  if (filter === 'live' || filter === 'upcoming') entries.push(['eventType', filter]);
  if (filter === 'captions') entries.push(['videoCaption', 'closedCaption']);
  if (token) entries.push(['pageToken', token]);

  const searchData = await youtubeKeyFetch(query('search', entries), apiKey, fetchImpl);
  const searchItems = Array.isArray(searchData?.items) ? searchData.items : [];
  const ids = searchItems
    .map(item => String(item?.id?.videoId || '').trim())
    .filter(id => VIDEO_ID_RE.test(id));

  let durations = new Map();
  if (ids.length) {
    const details = await youtubeKeyFetch(query('videos', [
      ['part', 'contentDetails'],
      ['id', ids.join(',')]
    ]), apiKey, fetchImpl);
    durations = new Map((Array.isArray(details?.items) ? details.items : []).map(item => [
      String(item?.id || ''),
      parseIsoDuration(item?.contentDetails?.duration)
    ]));
  }

  return {
    items: searchItems.flatMap(item => {
      const snippet = item?.snippet || {};
      const id = String(item?.id?.videoId || '').trim();
      const result = {
        title: String(snippet.title || ''),
        channelTitle: String(snippet.channelTitle || ''),
        publishedAt: String(snippet.publishedAt || ''),
        description: String(snippet.description || ''),
        thumbnail: String(snippet?.thumbnails?.medium?.url || snippet?.thumbnails?.default?.url || '')
      };
      if (VIDEO_ID_RE.test(id)) {
        return [{ ...result, kind: 'video', id, durationSeconds: durations.get(id) || 0 }];
      }
      const playlistId = String(item?.id?.playlistId || '').trim();
      if (PLAYLIST_ID_RE.test(playlistId)) {
        return [{ ...result, kind: 'playlist', playlistId }];
      }
      const channel = String(item?.id?.channelId || '').trim();
      return /^UC[A-Za-z0-9_-]{22}$/.test(channel)
        ? [{ ...result, kind: 'channel', channelId: channel }]
        : [];
    }),
    nextPageToken: String(searchData?.nextPageToken || '')
  };
}


/// Public playlist pages preserve YouTube's original sequence. Inaccessible
/// entries are skipped, never renamed or re-ordered as if they were playable.
/// The original YouTube embedded player remains the only playback mechanism.
export async function listPlaylistVideos(apiKey, playlistId, pageToken = '', fetchImpl = fetch) {
  const id = String(playlistId || '').trim();
  if (!PLAYLIST_ID_RE.test(id)) throw typedError('INVALID_PLAYLIST', 400);
  const token = validPageToken(pageToken);
  const entries = [
    ['part', 'snippet,contentDetails'],
    ['playlistId', id],
    ['maxResults', '20']
  ];
  if (token) entries.push(['pageToken', token]);
  const data = await youtubeKeyFetch(query('playlistItems', entries), apiKey, fetchImpl);
  const originals = Array.isArray(data?.items) ? data.items : [];
  const ordered = originals.flatMap(item => {
    const videoID = String(item?.contentDetails?.videoId ||
      item?.snippet?.resourceId?.videoId || '').trim();
    const snippet = item?.snippet || {};
    if (!VIDEO_ID_RE.test(videoID) ||
        ['Private video', 'Deleted video'].includes(String(snippet.title || ''))) {
      return [];
    }
    return [{
      id: videoID,
      kind: 'video',
      title: String(snippet.title || ''),
      channelTitle: String(snippet.videoOwnerChannelTitle || snippet.channelTitle || ''),
      description: String(snippet.description || ''),
      publishedAt: String(item?.contentDetails?.videoPublishedAt || snippet.publishedAt || ''),
      position: Number.isInteger(snippet.position) && snippet.position >= 0
        ? snippet.position : null,
      durationSeconds: 0
    }];
  });
  const ids = [...new Set(ordered.map(item => item.id))];
  let durations = new Map();
  if (ids.length) {
    const details = await youtubeKeyFetch(query('videos', [
      ['part', 'contentDetails'],
      ['id', ids.join(',')]
    ]), apiKey, fetchImpl);
    durations = new Map((Array.isArray(details?.items) ? details.items : []).map(item => [
      String(item?.id || ''), parseIsoDuration(item?.contentDetails?.duration)
    ]));
  }
  return {
    items: ordered.map(item => ({ ...item, durationSeconds: durations.get(item.id) || 0 })),
    nextPageToken: String(data?.nextPageToken || '')
  };
}

/** Retrieve the creator's complete public description, not search snippets.
 *  One videos.list request; no OAuth credentials or stream URLs. */
export async function getPublicChannelDetails(apiKey, channelId, fetchImpl = fetch) {
  const id = String(channelId || '').trim();
  if (!/^UC[A-Za-z0-9_-]{22}$/.test(id)) throw typedError('INVALID_CHANNEL',400);
  const data = await youtubeKeyFetch(query('channels',[['part','snippet'],['id',id]]),apiKey,fetchImpl);
  const item = (Array.isArray(data?.items)?data.items:[]).find(row=>row?.id===id);
  if (!item) throw typedError('CHANNEL_NOT_FOUND',404);
  return {id,title:String(item.snippet?.title||''),description:String(item.snippet?.description||'')};
}
export async function getPublicVideoDetails(apiKey, videoId, fetchImpl = fetch) {
  const id = validVideoId(videoId);
  const data = await youtubeKeyFetch(query('videos', [
    ['part', 'snippet,contentDetails'],
    ['id', id]
  ]), apiKey, fetchImpl);
  const item = (Array.isArray(data?.items) ? data.items : [])
    .find(value => String(value?.id || '') === id);
  if (!item) throw typedError('VIDEO_NOT_FOUND', 404);
  const snippet = item.snippet || {};
  const channelId = String(snippet.channelId || '');
  return {
    id,
    kind: 'video',
    title: String(snippet.title || ''),
    channelTitle: String(snippet.channelTitle || ''),
    channelId: /^UC[A-Za-z0-9_-]{22}$/.test(channelId) ? channelId : null,
    description: String(snippet.description || ''),
    publishedAt: String(snippet.publishedAt || ''),
    durationSeconds: parseIsoDuration(item?.contentDetails?.duration)
  };
}


/// Read-only, on-demand account collections. Never use an API key to access
/// a private list, and never cache account results on the worker.
export async function listAccountCollection(accessToken, kind, playlistId = '', pageToken = '', fetchImpl = fetch) {
  const token = validPageToken(pageToken);
  const supported = new Set(['playlists','liked','uploads','playlist-items']);
  if (!supported.has(kind)) throw typedError('INVALID_SEARCH',400);
  const params = [['part','snippet'],['maxResults','20']];
  let resource;
  if (kind === 'playlists') {
    resource = 'playlists';
    params.push(['mine','true']);
  } else if (kind === 'liked') {
    resource = 'videos';
    params.push(['myRating','like']);
  } else {
    let listId = String(playlistId || '').trim();
    if (kind === 'uploads') {
      const account = await youtubeFetch(query('channels',[['part','contentDetails'],['mine','true'],['maxResults','1']]), {accessToken,fetchImpl});
      listId = String(account?.items?.[0]?.contentDetails?.relatedPlaylists?.uploads || '');
      if (!listId) return {items:[],nextPageToken:''};
    }
    if (!PLAYLIST_ID_RE.test(listId)) throw typedError('INVALID_PLAYLIST',400);
    resource = 'playlistItems';
    params[0] = ['part','snippet,contentDetails'];
    params.push(['playlistId',listId]);
  }
  if (token) params.push(['pageToken',token]);
  const data = await youtubeFetch(query(resource,params),{accessToken,fetchImpl});
  const items = (Array.isArray(data?.items) ? data.items : []).slice(0,20).flatMap(item=>{
    const snippet = item?.snippet || {};
    const common = { title:String(snippet.title || '').slice(0,500),
      channelTitle:String(snippet.videoOwnerChannelTitle || snippet.channelTitle || '').slice(0,200),
      description:String(snippet.description || '').slice(0,500),
      publishedAt:String(item?.contentDetails?.videoPublishedAt || snippet.publishedAt || ''),
      durationSeconds:0 };
    if (kind === 'playlists') {
      const id = String(item?.id || '');
      return PLAYLIST_ID_RE.test(id) ? [{...common,kind:'playlist',playlistId:id}] : [];
    }
    const id = String(resource === 'videos' ? item?.id || '' :
      item?.contentDetails?.videoId || snippet.resourceId?.videoId || '');
    // A private video owned by the account may be accessible on YouTube,
    // but embedding is still controlled by the official player.
    if (!VIDEO_ID_RE.test(id) || ['Private video','Deleted video'].includes(common.title)) return [];
    return [{...common,kind:'video',id,position:Number.isInteger(snippet.position)?snippet.position:null,playlistItemId:kind==='playlist-items' && /^[A-Za-z0-9_-]{1,250}$/.test(String(item?.id || '')) ? String(item.id) : null}];
  });
  const next = String(data?.nextPageToken || '');
  return {items,nextPageToken:next===token?'':validPageToken(next)};
}

/** Mutations are explicit, confined to ordinary playlists owned by the active channel.
 * No retries after uncertain writes; clients refresh before another attempt. */
export async function mutateAccountPlaylist(accessToken, input, fetchImpl = fetch) {
  const operation = input?.operation;
  if (!['create','rename','delete','add','remove'].includes(operation)) throw typedError('INVALID_PLAYLIST',400);
  const title = typeof input.title === 'string' ? input.title.trim() : '';
  if (['create','rename'].includes(operation) && (!title || title.length > 150)) throw typedError('INVALID_PLAYLIST',400);
  const opts = {accessToken,fetchImpl};
  if (operation === 'create') {
    // Default to private, never publish a user's playlist implicitly.
    const created = await youtubeFetch(query('playlists',[['part','snippet,status']]),{
      ...opts,method:'POST',body:{snippet:{title},status:{privacyStatus:'private'}}
    });
    const id = String(created?.id || '');
    if (!PLAYLIST_ID_RE.test(id)) throw typedError('YOUTUBE_ERROR',502);
    return {ok:true,playlistId:id};
  }
  const id = typeof input.playlistId === 'string' ? input.playlistId : '';
  if (!PLAYLIST_ID_RE.test(id) || !id.startsWith('PL')) throw typedError('INVALID_PLAYLIST',400);
  const account = await youtubeFetch(query('channels',[['part','id'],['mine','true'],['maxResults','1']]),opts);
  const channel = account?.items?.[0]?.id;
  const lists = await youtubeFetch(query('playlists',[['part','snippet,localizations'],['id',id]]),opts);
  const list = lists?.items?.[0];
  if (!channel || list?.id !== id || list?.snippet?.channelId !== channel) throw typedError('YOUTUBE_FORBIDDEN',403);
  if (operation === 'rename') {
    // A snippet update replaces mutable fields: preserve the existing description.
    const snippet = {title,description:String(list.snippet.description || '')};
    const body = {id,snippet};
    let part = 'snippet';
    if (list.snippet.defaultLanguage) snippet.defaultLanguage=list.snippet.defaultLanguage;
    if (list.localizations && Object.keys(list.localizations).length) {
      if (!snippet.defaultLanguage) throw typedError('YOUTUBE_FORBIDDEN',403);
      body.localizations=list.localizations;
      part += ',localizations';
    }
    await youtubeFetch(query('playlists',[['part',part]]),{...opts,method:'PUT',body});
  } else if (operation === 'delete') {
    await youtubeFetch(query('playlists',[['id',id]]),{...opts,method:'DELETE'});
  } else if (operation === 'add') {
    const videoId=validVideoId(input.videoId);
    await youtubeFetch(query('playlistItems',[['part','snippet']]),{
      ...opts,method:'POST',body:{snippet:{playlistId:id,resourceId:{kind:'youtube#video',videoId}}}
    });
  } else {
    const itemId=typeof input.itemId === 'string' ? input.itemId : '';
    if (!/^[A-Za-z0-9_-]{1,250}$/.test(itemId)) throw typedError('INVALID_PLAYLIST',400);
    const entries=await youtubeFetch(query('playlistItems',[['part','snippet'],['id',itemId]]),opts);
    const item=entries?.items?.[0];
    if(item?.id!==itemId || item?.snippet?.playlistId!==id) throw typedError('YOUTUBE_FORBIDDEN',403);
    await youtubeFetch(query('playlistItems',[['id',itemId]]),{...opts,method:'DELETE'});
  }
  return {ok:true,playlistId:id};
}

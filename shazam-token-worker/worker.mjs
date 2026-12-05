const encoder = new TextEncoder()
const packageName = 'com.tifloacosta.app'
const tokenPath = '/v1/shazam/token'
const lifetime = 300

function base64url(bytes) {
  return btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_')
}

async function signJwt(header, claims, pem, keyAlgorithm, signatureAlgorithm) {
  if (!/^-----BEGIN PRIVATE KEY-----\s+[A-Za-z0-9+/=\s]+-----END PRIVATE KEY-----\s*$/.test(pem ?? '')) {
    throw new Error('Invalid signing configuration')
  }
  const bytes = Uint8Array.from(atob(pem.replace(/-----[^-]+-----|\s/g, '')), c => c.charCodeAt(0))
  const key = await crypto.subtle.importKey('pkcs8', bytes, keyAlgorithm, false, ['sign'])
  const encode = value => base64url(encoder.encode(JSON.stringify(value)))
  const input = encode(header) + '.' + encode(claims)
  const signature = await crypto.subtle.sign(signatureAlgorithm, key, encoder.encode(input))
  return input + '.' + base64url(signature)
}

async function appleToken(env, now) {
  if (!/^[A-Z0-9]{10}$/.test(env.APPLE_TEAM_ID ?? '') || !/^[A-Z0-9]{10}$/.test(env.APPLE_KEY_ID ?? '')) {
    throw new Error('Invalid Apple configuration')
  }
  return signJwt({ alg: 'ES256', kid: env.APPLE_KEY_ID },
    { iss: env.APPLE_TEAM_ID, iat: now, exp: now + lifetime },
    env.APPLE_MEDIA_PRIVATE_KEY, { name: 'ECDSA', namedCurve: 'P-256' }, { name: 'ECDSA', hash: 'SHA-256' })
}

let googleCache
async function googleAccess(env, now) {
  const account = env.GOOGLE_SERVICE_ACCOUNT_EMAIL
  if (!/^[a-z0-9-]+@[a-z0-9.-]+\.iam\.gserviceaccount\.com$/.test(account ?? '')) throw new Error('Invalid Google configuration')
  if (googleCache?.account === account && googleCache.expires > now + 60) return googleCache.token
  const audience = 'https://oauth2.googleapis.com/token'
  const assertion = await signJwt({ alg: 'RS256', typ: 'JWT' }, {
    iss: account, aud: audience, scope: 'https://www.googleapis.com/auth/playintegrity', iat: now, exp: now + 300
  }, env.GOOGLE_SERVICE_ACCOUNT_PRIVATE_KEY, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, 'RSASSA-PKCS1-v1_5')
  const response = await fetch(audience, {
    method: 'POST', redirect: 'manual', signal: AbortSignal.timeout(6000),
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }).toString()
  })
  if (!response.ok) throw new Error('Google authorization failed')
  const { access_token: token, expires_in: expiry } = await response.json()
  if (typeof token !== 'string' || !Number.isFinite(expiry)) throw new Error('Invalid Google response')
  googleCache = { account, token, expires: now + Math.min(expiry, 3600) }
  return token
}

async function verifyIntegrity(input, env, now) {
  const token = await googleAccess(env, now)
  const response = await fetch('https://playintegrity.googleapis.com/v1/' + packageName + ':decodeIntegrityToken', {
    method: 'POST', redirect: 'manual', signal: AbortSignal.timeout(6000),
    headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
    body: JSON.stringify({ integrityToken: input.integrityToken })
  })
  if (!response.ok) return false
  const { tokenPayloadExternal: verdict } = await response.json()
  const hash = base64url(await crypto.subtle.digest('SHA-256', encoder.encode('tifloacosta/shazam/v1:' + input.nonce)))
  return acceptsVerdict(verdict, hash, env.ANDROID_SIGNING_CERT_SHA256, now)
}

export function acceptsVerdict(verdict, hash, pinnedCertificate, now) {
  const details = verdict?.requestDetails
  const time = Number(details?.timestampMillis)
  const app = verdict?.appIntegrity
  const devices = verdict?.deviceIntegrity?.deviceRecognitionVerdict
  return /^[A-Za-z0-9_-]{43}$/.test(pinnedCertificate ?? '') &&
    details?.requestPackageName === packageName && details.requestHash === hash &&
    time >= (now - 120) * 1000 && time <= (now + 10) * 1000 &&
    app?.appRecognitionVerdict === 'PLAY_RECOGNIZED' && app.packageName === packageName &&
    Array.isArray(app.certificateSha256Digest) && app.certificateSha256Digest.includes(pinnedCertificate) &&
    verdict?.accountDetails?.appLicensingVerdict === 'LICENSED' &&
    Array.isArray(devices) && devices.includes('MEETS_DEVICE_INTEGRITY')
}

async function parseRequest(request) {
  if (!request.body || !request.headers.get('content-type')?.startsWith('application/json')) return null
  const reader = request.body.getReader()
  const decoder = new TextDecoder()
  let input = '', size = 0
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      size += value.byteLength
      if (size > 16384) { await reader.cancel(); return null }
      input += decoder.decode(value, { stream: true })
    }
    const value = JSON.parse(input + decoder.decode())
    if (typeof value?.nonce !== 'string' || !/^[A-Za-z0-9_-]{43}$/.test(value.nonce) ||
        typeof value.integrityToken !== 'string' || !/^[A-Za-z0-9_.-]{32,14000}$/.test(value.integrityToken)) return null
    return value
  } catch {
    return null
  } finally {
    reader.releaseLock()
  }
}

function json(body, status = 200, extra = {}) {
  return Response.json(body, { status, headers: { 'cache-control': 'no-store', ...extra } })
}

export function createWorker(verify = verifyIntegrity, clock = Date.now) {
  return { async fetch(request, env) {
    const url = new URL(request.url)
    if (url.pathname !== tokenPath || url.search) return json({ error: 'not_found' }, 404)
    if (request.method !== 'POST') return json({ error: 'method' }, 405, { allow: 'POST' })
    try {
      const ip = request.headers.get('CF-Connecting-IP')
      if (!ip || !env.IP_LIMIT || !env.SERVICE_LIMIT) return json({ error: 'unavailable' }, 503)
      if (!(await env.IP_LIMIT.limit({ key: ip })).success ||
          !(await env.SERVICE_LIMIT.limit({ key: 'shazam' })).success) {
        return json({ error: 'rate_limit' }, 429, { 'retry-after': '60' })
      }
      const input = await parseRequest(request)
      if (!input) return json({ error: 'request' }, 400)
      const now = Math.floor(clock() / 1000)
      if (!await verify(input, env, now)) return json({ error: 'unauthorized' }, 403)
      return json({ token: await appleToken(env, now), expiresAt: now + lifetime })
    } catch {
      return json({ error: 'unavailable' }, 503)
    }
  } }
}

export default createWorker()

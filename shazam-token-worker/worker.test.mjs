import test from 'node:test'
import assert from 'node:assert/strict'
import { acceptsVerdict, createWorker } from './worker.mjs'

const now = 1800000000
const keys = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify'])
const pkcs8 = Buffer.from(await crypto.subtle.exportKey('pkcs8', keys.privateKey)).toString('base64')
const allowed = { limit: async () => ({ success: true }) }
const env = {
  APPLE_TEAM_ID: 'EXAMPLETEA', APPLE_KEY_ID: 'EXAMPLEKEY',
  APPLE_MEDIA_PRIVATE_KEY: '-----BEGIN PRIVATE KEY-----\n' + pkcs8 + '\n-----END PRIVATE KEY-----',
  IP_LIMIT: allowed, SERVICE_LIMIT: allowed
}

function request(body = { nonce: 'a'.repeat(43), integrityToken: 'b'.repeat(32) }) {
  return new Request('https://example.test/v1/shazam/token', {
    method: 'POST', headers: { 'CF-Connecting-IP': '192.0.2.1', 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  })
}

test('authorized response expires in five minutes and is signed with ES256', async () => {
  const worker = createWorker(async () => true, () => now * 1000)
  const response = await worker.fetch(request(), env)
  assert.equal(response.status, 200)
  assert.equal(response.headers.get('Cache-Control'), 'no-store')
  const { token, expiresAt } = await response.json()
  const [header, claims, signature] = token.split('.')
  const decode = value => JSON.parse(Buffer.from(value, 'base64url'))
  assert.deepEqual(decode(header), { alg: 'ES256', kid: env.APPLE_KEY_ID })
  assert.deepEqual(decode(claims), { iss: env.APPLE_TEAM_ID, iat: now, exp: now + 300 })
  assert.equal(expiresAt, now + 300)
  assert.equal(await crypto.subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, keys.publicKey,
    Buffer.from(signature, 'base64url'), Buffer.from(header + '.' + claims)), true)
})

test('unverified or unavailable attestation cannot mint a token', async () => {
  const worker = createWorker(async () => false)
  assert.equal((await worker.fetch(request(), env)).status, 403)
  const unavailable = createWorker(async () => { throw Error('private upstream details') })
  const response = await unavailable.fetch(request(), env)
  assert.equal(response.status, 503)
  assert.deepEqual(await response.json(), { error: 'unavailable' })
})

test('missing limits, malformed and oversized requests fail before attestation', async () => {
  const worker = createWorker(async () => { assert.fail('Unexpected verification') })
  assert.equal((await worker.fetch(request(), { ...env, IP_LIMIT: undefined })).status, 503)
  assert.equal((await worker.fetch(request({ nonce: 'a' }), env)).status, 400)
  assert.equal((await worker.fetch(request({ payload: 'a'.repeat(16500) }), env)).status, 400)
})

test('per-IP and service limits return retry information', async () => {
  const worker = createWorker(async () => { assert.fail('Unexpected verification') })
  for (const binding of ['IP_LIMIT', 'SERVICE_LIMIT']) {
    const response = await worker.fetch(request(), { ...env, [binding]: { limit: async () => ({ success: false }) } })
    assert.equal(response.status, 429)
    assert.equal(response.headers.get('Retry-After'), '60')
  }
})

test('verdict is tied to request, package, signing certificate, device and Play license', () => {
  const cert = 'c'.repeat(43)
  const packageName = 'com.tifloacosta.app'
  const valid = {
    requestDetails: { requestPackageName: packageName, requestHash: 'expected', timestampMillis: now * 1000 },
    appIntegrity: { appRecognitionVerdict: 'PLAY_RECOGNIZED', packageName, certificateSha256Digest: [cert] },
    accountDetails: { appLicensingVerdict: 'LICENSED' },
    deviceIntegrity: { deviceRecognitionVerdict: ['MEETS_DEVICE_INTEGRITY'] }
  }
  assert.equal(acceptsVerdict(valid, 'expected', cert, now), true)
  assert.equal(acceptsVerdict(valid, 'different', cert, now), false)
  assert.equal(acceptsVerdict(valid, 'expected', 'd'.repeat(43), now), false)
  assert.equal(acceptsVerdict(valid, 'expected', cert, now + 121), false)
  assert.equal(acceptsVerdict(valid, 'expected', cert, now - 11), false)
  for (const change of [
    { requestDetails: { ...valid.requestDetails, requestPackageName: 'example.other' } },
    { appIntegrity: { ...valid.appIntegrity, appRecognitionVerdict: 'UNRECOGNIZED_VERSION' } },
    { accountDetails: { appLicensingVerdict: 'UNLICENSED' } },
    { deviceIntegrity: { deviceRecognitionVerdict: ['MEETS_BASIC_INTEGRITY'] } },
    { deviceIntegrity: { deviceRecognitionVerdict: 'MEETS_DEVICE_INTEGRITY' } },
  ]) assert.equal(acceptsVerdict({ ...valid, ...change }, 'expected', cert, now), false)
})

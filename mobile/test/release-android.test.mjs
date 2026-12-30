import test from 'node:test';
import assert from 'node:assert/strict';
import { runRelease } from '../scripts/release-android.mjs';

function baseRequest(overrides = {}) {
  return {
    versionName: '1.3.2',
    track: 'alpha',
    status: 'draft',
    priority: 2,
    notifyUpdate: true,
    notes: { es: 'Cambios.', en: 'Changes.' },
    ...overrides
  };
}

function services({ commitFails = false } = {}) {
  const calls = [];
  return {
    calls,
    play: {
      async createEdit() { calls.push('createEdit'); return { id: 'edit-1' }; },
      async listTracks() { calls.push('listTracks'); return { tracks: [{ releases: [{ versionCodes: ['10'] }] }] }; },
      async listBundles() { calls.push('listBundles'); return { bundles: [{ versionCode: 10 }] }; },
      async uploadBundle() { calls.push('uploadBundle'); return { versionCode: 11 }; },
      async updateTrack() { calls.push('updateTrack'); return {}; },
      async validateEdit() { calls.push('validateEdit'); return {}; },
      async commitEdit() { calls.push('commitEdit'); if (commitFails) throw new Error('commit failed'); return {}; }
    },
    oneSignal: async () => { calls.push('oneSignal'); return {}; }
  };
}

test('draft request with publish=false builds and packages without Google Play access', async () => {
  const buildCalls = [];
  const result = await runRelease({
    request: baseRequest(),
    state: { lastSuccessfulVersionCode: 10 },
    publish: false,
    build: async identity => { buildCalls.push(identity); },
    packageRelease: async identity => ({ artifact: `package-${identity.versionCode}.zip` })
  });
  assert.equal(result.versionCode, 11);
  assert.equal(buildCalls.length, 1);
  assert.equal(result.published, false);
});

test('completed request with publish=true uploads, validates and commits before notification', async () => {
  const svc = services();
  const result = await runRelease({
    request: baseRequest({ status: 'completed' }),
    state: { lastSuccessfulVersionCode: 10 },
    publish: true,
    play: svc.play,
    oneSignal: svc.oneSignal,
    build: async () => {},
    packageRelease: async () => ({ artifact: 'package.zip' }),
    aabPath: 'release.aab'
  });
  assert.equal(result.published, true);
  assert.deepEqual(svc.calls, [
    'createEdit', 'listTracks', 'listBundles', 'uploadBundle', 'updateTrack', 'validateEdit', 'commitEdit', 'oneSignal'
  ]);
});

test('publish=true refuses a draft request', async () => {
  const svc = services();
  await assert.rejects(runRelease({
    request: baseRequest(), state: { lastSuccessfulVersionCode: 10 }, publish: true,
    play: svc.play, oneSignal: svc.oneSignal, build: async () => {}, packageRelease: async () => ({})
  }), /completed/i);
  assert.deepEqual(svc.calls, []);
});

test('Play commit failure prevents update notification', async () => {
  const svc = services({ commitFails: true });
  await assert.rejects(runRelease({
    request: baseRequest({ status: 'completed' }), state: { lastSuccessfulVersionCode: 10 }, publish: true,
    play: svc.play, oneSignal: svc.oneSignal, build: async () => {}, packageRelease: async () => ({}), aabPath: 'release.aab'
  }), /commit failed/);
  assert.equal(svc.calls.includes('oneSignal'), false);
});


test('a failed signed-bundle validation cannot upload or commit a release', async () => {
  const svc = services();
  await assert.rejects(runRelease({
    request: baseRequest({ status: 'completed' }), publish: true, play: svc.play,
    oneSignal: svc.oneSignal, build: async () => { throw new Error('Bundle validation failed'); },
    packageRelease: async () => { throw new Error('Must not package'); }, aabPath: 'release.aab'
  }), /Bundle validation failed/);
  assert.deepEqual(svc.calls, ['createEdit', 'listTracks', 'listBundles']);
});

test('1.8 publication requires reviewed neural runtime inputs before opening a Play edit', async () => {
  const { android18ReleaseInputs } = await import('../scripts/release-android.mjs');
  const required = {
    ORG_GRADLE_PROJECT_tifloShazamAar: '/tmp/approved-shazam.aar',
    ORG_GRADLE_PROJECT_tifloNeuralReleaseCandidateDir: '/tmp/neural18',
    ORG_GRADLE_PROJECT_tifloNeuralAndroid18PublicReviewDir: '/tmp/review'
  };
  for (const key of Object.keys(required)) {
    const env = { ...required }; delete env[key];
    assert.throws(() => android18ReleaseInputs(env), /requires/i);
  }
  assert.throws(() => android18ReleaseInputs({ ...required, ORG_GRADLE_PROJECT_tifloNeuralCandidateDir: '/tmp/debug' }), /diagnostic/i);
  assert.throws(() => android18ReleaseInputs({ ...required, ORG_GRADLE_PROJECT_tifloIndependentTest: 'true' }), /diagnostic/i);
  assert.deepEqual(android18ReleaseInputs(required), { candidate: '/tmp/neural18', review: '/tmp/review' });
});

test('1.8 rejects an unsigned or partially unsigned AAB even when jarsigner exits zero', async () => {
  const { assertVerifiedAndroidBundleSignature } = await import('../scripts/release-android.mjs');
  assert.doesNotThrow(() => assertVerifiedAndroidBundleSignature({ status: 0, stdout: '\njar verified.\n\nWarning: self-signed certificate' }));
  assert.throws(() => assertVerifiedAndroidBundleSignature({ status: 0, stdout: 'jar is unsigned.' }), /signed/);
  assert.throws(() => assertVerifiedAndroidBundleSignature({ status: 0, stdout: 'jar verified.\nThis jar contains unsigned entries.' }), /signed/);
  assert.throws(() => assertVerifiedAndroidBundleSignature({ status: 1, stdout: 'jar verified.' }), /signed/);
});

function internalRequest(overrides = {}) {
  return baseRequest({ versionName: '1.8.0', track: 'internal', status: 'completed', notifyUpdate: false, ...overrides });
}
test('official internal 1.8 candidate uploads exclusively to internal and does not send notifications', async () => {
  const svc = services();
  svc.play.updateTrack = async (_edit, track, release) => {
    svc.calls.push('updateTrack'); assert.equal(track, 'internal'); assert.equal(release.versionCode, 11);
  };
  const result = await runRelease({ request: internalRequest(), ownerInternal: true, publish: true, play: svc.play,
    oneSignal: svc.oneSignal, build: async () => {}, packageRelease: async () => ({}), aabPath: 'release.aab' });
  assert.equal(result.published, true);
  assert.deepEqual(svc.calls, ['createEdit','listTracks','listBundles','uploadBundle','updateTrack','validateEdit','commitEdit']);
});
test('internal 1.8 flag rejects other tracks and notify before creating a Play edit', async () => {
  for (const override of [{ track:'production' },{ track:'alpha' },{ notifyUpdate:true }]) {
    const svc = services();
    await assert.rejects(runRelease({ request: internalRequest(override), ownerInternal:true, publish:true, play:svc.play,
      build:async()=>{}, packageRelease:async()=>({}), aabPath:'release.aab' }), /internal track/);
    assert.deepEqual(svc.calls, []);
  }
});
test('internal retry does not upload an already released 1.8 again', async () => {
  const svc = services();
  svc.play.listTracks = async () => ({ tracks:[{track:'internal', releases:[{name:'1.8.0', versionCodes:['11']}]}] });
  await assert.rejects(runRelease({request:internalRequest(), ownerInternal:true, publish:true, play:svc.play,
    build:async()=>{throw Error('must not build')},packageRelease:async()=>({}),aabPath:'release.aab'}), /already on the internal track/);
  assert.equal(svc.calls.includes('uploadBundle'),false);
});
test('mismatched internal upload code stops before updating track', async () => {
  const svc = services(); svc.play.uploadBundle = async () => ({ versionCode:99 });
  await assert.rejects(runRelease({request:internalRequest(),ownerInternal:true,publish:true,play:svc.play,
    build:async()=>{},packageRelease:async()=>({}),aabPath:'release.aab'}), /does not match/);
  assert.equal(svc.calls.includes('updateTrack'),false);
});

test('foreground-service declaration draft preserves serving internal version and never publishes or notifies', async () => {
  const svc = services();
  const previous = { name:'1.3.8', status:'completed', versionCodes:['10'] };
  svc.play.listTracks = async () => { svc.calls.push('listTracks'); return { tracks:[{track:'internal', releases:[previous]}] }; };
  svc.play.updateTrackReleases = async (_edit, track, releases) => {
    svc.calls.push('updateTrackReleases');
    assert.equal(track,'internal');
    assert.deepEqual(releases[0],previous);
    assert.equal(releases.length,2);
    assert.equal(releases[1].status,'draft');
    assert.deepEqual(releases[1].versionCodes,['11']);
  };
  const out = await runRelease({ request:internalRequest({status:'draft'}), ownerInternal:true, publish:true,
    play:svc.play, oneSignal:svc.oneSignal, build:async()=>{}, packageRelease:async()=>({}),aabPath:'signed.aab' });
  assert.equal(out.published,false);
  assert.equal(out.staged,true);
  assert.deepEqual(svc.calls,['createEdit','listTracks','listBundles','uploadBundle','updateTrackReleases','validateEdit','commitEdit']);
});

test('foreground-service declaration draft does not overwrite unknown or existing drafts', async () => {
  for (const releases of [[], [{name:'other',status:'draft',versionCodes:['10']}], [{name:'1.8.0',status:'draft',versionCodes:['11']}]]) {
    const svc=services();
    svc.play.listTracks=async()=>({tracks:[{track:'internal',releases}]});
    await assert.rejects(runRelease({request:internalRequest({status:'draft'}),ownerInternal:true,publish:true,
      play:svc.play,build:async()=>{throw Error('must not build')},packageRelease:async()=>({}),aabPath:'signed.aab'}),/unexpected track state|already on the internal track/);
    assert.equal(svc.calls.includes('uploadBundle'),false);
  }
});

test('draft still refuses to commit on failed policy validation', async () => {
  const svc=services();
  svc.play.listTracks=async()=>({tracks:[{track:'internal',releases:[{name:'1.3.8',status:'completed',versionCodes:['10']}]}]});
  svc.play.updateTrackReleases=async()=>{};
  svc.play.validateEdit=async()=>{throw Error('Foreground Service permissions must be declared')};
  await assert.rejects(runRelease({request:internalRequest({status:'draft'}),ownerInternal:true,publish:true,
    play:svc.play,build:async()=>{},packageRelease:async()=>({}),aabPath:'signed.aab'}),/Foreground Service/);
  assert.equal(svc.calls.includes('commitEdit'),false);
});

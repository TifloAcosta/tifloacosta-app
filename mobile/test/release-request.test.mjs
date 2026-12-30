import test from 'node:test';
import assert from 'node:assert/strict';
import { parseReleaseRequest, artifactNames, assertAndroid18ProductionScope } from '../scripts/release-request.mjs';

test('accepts a closed-test release request', () => {
  assert.deepEqual(parseReleaseRequest({
    versionName: '1.3.2',
    track: 'alpha',
    status: 'completed',
    priority: 2,
    notifyUpdate: true,
    notes: { es: 'Mejoras de accesibilidad.', en: 'Accessibility improvements.' }
  }), {
    versionName: '1.3.2',
    track: 'alpha',
    status: 'completed',
    priority: 2,
    notifyUpdate: true,
    notes: { es: 'Mejoras de accesibilidad.', en: 'Accessibility improvements.' }
  });
});

test('rejects malformed versions and invalid priorities', () => {
  assert.throws(() => parseReleaseRequest({
    versionName: 'v1',
    track: 'alpha',
    status: 'completed',
    priority: 6,
    notifyUpdate: true,
    notes: { es: 'x', en: 'y' }
  }), /release request/i);
});

test('requires explicit confirmation for production', () => {
  assert.throws(() => parseReleaseRequest({
    versionName: '1.3.2',
    track: 'production',
    status: 'completed',
    priority: 2,
    notifyUpdate: true,
    notes: { es: 'x', en: 'y' }
  }), /production/i);
});

test('keeps unapproved production drafts preparable but not publishable', () => {
  const draft = parseReleaseRequest({
    versionName: '1.3.8', track: 'production', status: 'draft',
    confirmProduction: false, priority: 2, notifyUpdate: false,
    notes: { es: 'Candidata sin publicar.', en: 'Unpublished candidate.' }
  });
  assert.equal(draft.status, 'draft');
  assert.equal(draft.track, 'production');
  assert.throws(() => parseReleaseRequest({
    versionName: '1.3.8', track: 'production', status: 'completed',
    confirmProduction: false, priority: 2, notifyUpdate: false,
    notes: { es: 'x', en: 'y' }
  }), /production/i);
});

test('creates screen-reader-friendly artifact names', () => {
  assert.deepEqual(artifactNames({ versionName: '1.3.2', versionCode: 11 }), {
    aab: 'TifloAcosta-Android-1.3.2-code11.aab',
    apk: 'TifloAcosta-Android-1.3.2-code11-debug.apk',
    zip: 'TifloAcosta-Android-1.3.2-code11.zip'
  });
});

const parityOptions = { publish: true, ref: 'development/android-native-next' };
const completeNotes = { es: 'Cambios.', en: 'Changes.', pt: 'Alterações.', fr: 'Modifications.', it: 'Modifiche.', de: 'Änderungen.' };
function parityRequest(overrides = {}) {
  return { versionName: '1.8.0', track: 'production', status: 'completed', confirmProduction: true,
    priority: 2, notifyUpdate: false, notes: completeNotes, ...overrides };
}

test('preserves all six approved release note languages', () => {
  assert.deepEqual(parseReleaseRequest(parityRequest()).notes, completeNotes);
});

test('parity branch cannot publish old version or incomplete release', () => {
  assert.throws(() => assertAndroid18ProductionScope(parityRequest({ versionName: '1.4.2' }), parityOptions), /1\.8\.0/);
  assert.throws(() => assertAndroid18ProductionScope(parityRequest({ status: 'draft' }), parityOptions), /completed/);
  assert.throws(() => assertAndroid18ProductionScope(parityRequest({ track: 'alpha' }), parityOptions), /production/);
  assert.throws(() => assertAndroid18ProductionScope(parityRequest(), parityOptions), /acceptance/);
  assert.doesNotThrow(() => assertAndroid18ProductionScope(parityRequest(), { ...parityOptions, publish: false }));
  assert.doesNotThrow(() => assertAndroid18ProductionScope(parityRequest(), { ...parityOptions, ref: 'main' }));
});

test('parity review format is required as well as all six notes (synthetic test only)', () => {
  const review = { status: 'accepted', evidenceUrl: 'https://github.com/TifloAcosta/tifloacosta-app/issues/400#issuecomment-1' };
  const reviewed = parityRequest({ androidParityReview: review });
  assert.doesNotThrow(() => assertAndroid18ProductionScope(reviewed, parityOptions));
  assert.throws(() => assertAndroid18ProductionScope({ ...reviewed, notes: { es: 'x', en: 'y' } }, parityOptions), /six/);
  assert.throws(() => assertAndroid18ProductionScope({ ...reviewed, androidParityReview: { ...review, evidenceUrl: 'https://example.com' } }, parityOptions), /acceptance/);
});

test('official Android 1.8 internal candidate is separately restricted and cannot authorize production', async () => {
  const { assertAndroid18InternalScope } = await import('../scripts/release-request.mjs');
  const options = { ...parityOptions, marker: 'internal 1.8.0 - existing-single-tester - authorized 2026-12-30' };
  const reviewed = parityRequest({ track: 'internal', confirmProduction: false,
    android18InternalReview: { status: 'existing-single-tester-verified', testerCount: 1,
      evidenceUrl: 'https://github.com/TifloAcosta/tifloacosta-app/issues/400#issuecomment-1',
      authorizationUrl: 'https://github.com/TifloAcosta/tifloacosta-app/issues/400#issuecomment-2' } });
  assert.doesNotThrow(() => assertAndroid18InternalScope(reviewed, options));
  const draftOptions = { ...options, marker:'internal 1.8.0 - draft only for foreground service declaration - no rollout 2026-12-30' };
  const draft = { ...reviewed, status:'draft' };
  assert.doesNotThrow(() => assertAndroid18InternalScope(draft,draftOptions));
  assert.throws(() => assertAndroid18InternalScope(reviewed,draftOptions),/internal/);
  assert.throws(() => assertAndroid18InternalScope({...draft,track:'production'},draftOptions),/internal/);
  assert.throws(() => assertAndroid18InternalScope({...draft,notifyUpdate:true},draftOptions),/internal/);
  assert.throws(() => assertAndroid18InternalScope({...draft,confirmProduction:true},draftOptions),/internal/);

  assert.throws(() => assertAndroid18ProductionScope(reviewed, parityOptions), /production/);
  for (const overrides of [{ track: 'production' },{ track: 'alpha' },{ confirmProduction: true },
      { notifyUpdate: true },{ status: 'draft' },{ versionName: '1.4.2' }]) {
    assert.throws(() => assertAndroid18InternalScope({ ...reviewed, ...overrides }, options), /internal/);
  }
  assert.throws(() => assertAndroid18InternalScope(reviewed, { ...options, ref: 'main' }), /internal/);
  assert.throws(() => assertAndroid18InternalScope(reviewed, { ...options, marker: 'prepare 1.8' }), /internal/);
  assert.throws(() => assertAndroid18InternalScope(reviewed, { ...options, publish: false }), /internal/);
  assert.throws(() => assertAndroid18InternalScope({ ...reviewed, android18InternalReview: { ...reviewed.android18InternalReview, testerCount: 2 } }, options), /restricted/);
  assert.throws(() => assertAndroid18InternalScope({ ...reviewed, android18InternalReview: { ...reviewed.android18InternalReview, evidenceUrl: 'https://example.com' } }, options), /restricted/);
  assert.throws(() => assertAndroid18InternalScope({ ...reviewed, notes: { es: 'x', en: 'y' } }, options), /six/);
});

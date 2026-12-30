import { readFile } from 'node:fs/promises';

const RELEASE_STATUSES = new Set(['draft', 'completed', 'inProgress', 'halted']);
const RELEASE_TRACKS = new Set(['internal', 'alpha', 'beta', 'production']);

const PLAY_NOTE_LOCALES = {
  es: 'es-ES', en: 'en-US', pt: 'pt-PT', fr: 'fr-FR', it: 'it-IT', de: 'de-DE'
};

export function toPlayReleaseNotes(notes = {}) {
  return Object.entries(PLAY_NOTE_LOCALES)
    .map(([key, language]) => ({ language, text: cleanText(notes?.[key]) }))
    .filter(note => note.text);
}

// This is an explicit release-review gate, not evidence that the features
// have passed. Only record acceptance after the remaining runtime, device
// and upgrade checks have actually been completed and documented in #400.
export function assertAndroid18ProductionScope(request, { publish = false, ref = '' } = {}) {
  if (!publish || ref !== 'development/android-native-next') return;
  if (request?.versionName !== '1.8.0' || request.track !== 'production' ||
      request.status !== 'completed' || request.confirmProduction !== true) {
    fail('Android parity branch may publish only the completed, confirmed 1.8.0 production release');
  }
  if (request.androidParityReview?.status !== 'accepted' ||
      !/^https:\/\/github\.com\/TifloAcosta\/tifloacosta-app\/issues\/400#issuecomment-\d+$/.test(
        request.androidParityReview?.evidenceUrl || '')) {
    fail('Android 1.8 parity acceptance must be documented in issue #400 before publication');
  }
  if (toPlayReleaseNotes(request.notes).length !== Object.keys(PLAY_NOTE_LOCALES).length) {
    fail('Android 1.8 requires release notes in all six supported languages');
  }
}

// A separate explicit internal-channel release is not production acceptance.
// It exists solely to validate the official Play-installed application and upgrade.
export function assertAndroid18InternalScope(request, { publish = false, ref = '', marker = '' } = {}) {
  const expectedMarker = request?.status === 'draft'
    ? 'internal 1.8.0 - draft only for foreground service declaration - no rollout 2026-12-30'
    : 'internal 1.8.0 - existing-single-tester - authorized 2026-12-30';
  const validMarker = marker === expectedMarker;
  if (!publish || ref !== 'development/android-native-next' || !validMarker ||
      request?.versionName !== '1.8.0' || request.track !== 'internal' ||
      !['completed', 'draft'].includes(request.status) || request.confirmProduction !== false ||
      request.notifyUpdate !== false) {
    fail('Android 1.8 internal candidate requires explicit internal-only authorization; no production or notification');
  }
  const review = request.android18InternalReview;
  const evidence = /^https:\/\/github\.com\/TifloAcosta\/tifloacosta-app\/issues\/400#issuecomment-\d+$/;
  if (review?.status !== 'existing-single-tester-verified' || review.testerCount !== 1 ||
      !evidence.test(review.evidenceUrl || '') || !evidence.test(review.authorizationUrl || '')) {
    fail('Android 1.8 internal candidate requires verified existing restricted tester channel and owner authorization');
  }
  if (toPlayReleaseNotes(request.notes).length !== Object.keys(PLAY_NOTE_LOCALES).length) {
    fail('Android 1.8 internal candidate requires release notes in all six supported languages');
  }
}

function cleanText(value, max = 5000) {
  return typeof value === 'string' ? value.trim().slice(0, max) : '';
}

function fail(message) {
  throw new Error(`Invalid release request: ${message}`);
}

export function parseReleaseRequest(value) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) fail('expected an object');

  const versionName = cleanText(value.versionName, 64);
  const track = cleanText(value.track, 32);
  const status = cleanText(value.status, 32);
  const priority = Number(value.priority);
  const notifyUpdate = value.notifyUpdate === true;
  const notes = Object.fromEntries(Object.keys(PLAY_NOTE_LOCALES)
    .map(key => [key, cleanText(value.notes?.[key])])
    .filter(([, value]) => value));

  if (!/^\d+\.\d+\.\d+$/.test(versionName)) fail('versionName must use x.y.z');
  if (!RELEASE_TRACKS.has(track)) fail('unsupported track');
  if (!RELEASE_STATUSES.has(status)) fail('unsupported status');
  if (!Number.isInteger(priority) || priority < 0 || priority > 5) fail('priority must be an integer from 0 to 5');
  if (!notes.es || !notes.en) fail('Spanish and English release notes are required');

  if (track === 'production' && status === 'completed' && value.confirmProduction !== true) {
    throw new Error('Production release requires explicit confirmProduction=true');
  }

  return { versionName, track, status, priority, notifyUpdate, notes };
}

export async function readReleaseRequest(path) {
  const raw = await readFile(path, 'utf8');
  return parseReleaseRequest(JSON.parse(raw));
}

export function artifactNames({ versionName, versionCode } = {}) {
  const version = cleanText(versionName, 64);
  const code = Number(versionCode);
  if (!/^\d+\.\d+\.\d+$/.test(version) || !Number.isInteger(code) || code < 1) {
    fail('valid versionName and positive versionCode are required for artifact names');
  }
  const stem = `TifloAcosta-Android-${version}-code${code}`;
  return {
    aab: `${stem}.aab`,
    apk: `${stem}-debug.apk`,
    zip: `${stem}.zip`
  };
}

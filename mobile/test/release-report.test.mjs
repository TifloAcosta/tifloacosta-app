import test from 'node:test';
import assert from 'node:assert/strict';
import { buildReleaseInfo, buildGithubSummary, buildPlayNotes } from '../scripts/release-report.mjs';

const data = {
  versionName: '1.3.2',
  versionCode: 11,
  track: 'alpha',
  status: 'draft',
  commit: 'abc123',
  checks: { tests: true, signing: true, aab: true, apk: true, oneSignal: true }
};

test('plain-text report is linear and explicit', () => {
  const text = buildReleaseInfo(data);
  assert.match(text, /Versión: 1\.3\.2/);
  assert.match(text, /Código: 11/);
  assert.match(text, /Firma: CORRECTA/);
  assert.doesNotMatch(text, /\|/);
});

test('GitHub summary avoids wide tables', () => {
  const text = buildGithubSummary(data);
  assert.match(text, /## Compilación Android/);
  assert.match(text, /Versión: 1\.3\.2/);
  assert.doesNotMatch(text, /\| ---/);
});

test('Play notes contain Spanish and English blocks', () => {
  const text = buildPlayNotes({ notes: { es: 'Cambios.', en: 'Changes.' } });
  assert.match(text, /<es-ES>\nCambios\.\n<\/es-ES>/);
  assert.match(text, /<en-US>\nChanges\.\n<\/en-US>/);
});


test('Play notes report contains each supplied locale once', () => {
  const text = buildPlayNotes({ notes: { es: 'E', en: 'N', pt: 'P', fr: 'F', it: 'I', de: 'D' } });
  for (const [locale, content] of [['es-ES','E'],['en-US','N'],['pt-PT','P'],['fr-FR','F'],['it-IT','I'],['de-DE','D']]) {
    assert.ok(text.includes('<' + locale + '>\n' + content + '\n</' + locale + '>'));
  }
});

test('protected Play publication reports a verified AAB without claiming a debug APK', () => {
  const report = { ...data, checks: { ...data.checks, apk: null, neural18: true } };
  for (const output of [buildReleaseInfo(report), buildGithubSummary(report)]) {
    assert.match(output, /APK: NO GENERADA/);
    assert.match(output, /Voces neuronales: CORRECTO/);
    assert.doesNotMatch(output, /APK: CORRECTO/);
  }
});

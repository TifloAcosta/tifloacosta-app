import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile } from 'node:fs/promises';
import { parseReleaseRequest } from '../scripts/release-request.mjs';
import { createPlayReleaseClient } from '../scripts/google-play-release.mjs';

test('Google Play release includes localized notes for all six interface languages', async () => {
  const request = JSON.parse(await readFile(new URL('../release/request.json', import.meta.url), 'utf8'));
  const parsed = parseReleaseRequest(request);
  const expected = [];
  for (const [language, locale] of Object.entries({
    es: 'es-ES', en: 'en-US', pt: 'pt-PT', fr: 'fr-FR', it: 'it-IT', de: 'de-DE'
  })) {
    assert.ok(typeof request.notes[language] === 'string' && request.notes[language].trim(),
      `Missing release notes for ${language}`);
    assert.ok(request.notes[language].length <= 500, `Release notes too long for ${language}`);
    expected.push({ language: locale, text: request.notes[language].trim() });
  }
  let body;
  const client = createPlayReleaseClient({ packageName: 'com.tifloacosta.app', accessToken: 'test',
    fetchImpl: async (url, options) => {
      body = JSON.parse(options.body);
      return new Response('{}', { status: 200 });
    }
  });
  await client.updateTrack('test-edit', parsed.track, { ...parsed, versionCode: 1 });
  assert.deepEqual(body.releases[0].releaseNotes, expected);
});

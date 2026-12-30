import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const read = path => readFile(new URL(`../../${path}`, import.meta.url), 'utf8');

test('Android release workflow only publishes from an explicit matching release marker or manual publish input', async () => {
  const workflow = await read('.github/workflows/release-mobile-android.yml');

  assert.match(workflow, /Resolve Android release mode/);
  assert.match(workflow, /mobile\/release\/prepare\.once/);
  assert.match(workflow, /request\.versionName/);
  assert.match(workflow, /request\.track/);
  assert.match(workflow, /publish \$\{request\.versionName\} \$\{request\.track\}/);
  assert.match(workflow, /mode = 'publish'/);
  assert.match(workflow, /mode = 'prepare'/);
  assert.match(workflow, /TIFLO_RELEASE_MODE=\$\{mode\}/);
  assert.match(workflow, /env\.TIFLO_RELEASE_MODE == 'publish'/);
  assert.match(workflow, /env\.TIFLO_RELEASE_MODE != 'publish'/);
});

test('ordinary prepare markers cannot silently publish', async () => {
  const workflow = await read('.github/workflows/release-mobile-android.yml');
  assert.match(workflow, /marker\.startsWith\('prepare '\)/);
  assert.match(workflow, /mode = 'prepare'/);
  assert.match(workflow, /Release marker does not match the requested version and track/);
});


test('manual publish=false always stays in prepare mode even when a publish marker exists', async () => {
  const workflow = await read('.github/workflows/release-mobile-android.yml');
  assert.match(workflow, /GITHUB_EVENT_NAME === 'workflow_dispatch'/);
  assert.match(workflow, /MANUAL_PUBLISH === 'true' \? 'publish' : 'prepare'/);
});

test('protected 1.8 release verifies independent review, prepares four engines and never uploads raw derivatives', async () => {
  const workflow = await read('.github/workflows/release-mobile-android.yml');
  const review = workflow.indexOf('check-android-neural18-public.py --review-only');
  const prepare = workflow.indexOf('Prepare the verified four-engine Android 1.8 public runtime');
  const publish = workflow.indexOf('node scripts/release-android.mjs --publish');
  assert.ok(review > 0 && prepare > review && publish > prepare);
  for (const token of ['tifloNeuralAndroid18PublicReviewDir', 'tifloNeuralReleaseCandidateDir',
    'prepare-release-notices.py', 'prepare-japanese-magpie-notices.py', 'prepare-magpie-runtime.sh',
    'tifloacosta-android-play-report', '"$RUNNER_TEMP/neural18-public"']) assert.ok(workflow.includes(token));
  const script = await read('mobile/scripts/release-android.mjs');
  assert.match(script, /protectedParityRelease \? \['bundleRelease'\] : \['assembleDebug', 'bundleRelease'\]/);
  assert.match(script, /run\('python3', \[neuralChecker, releaseAab,/);
});

test('official internal candidate uses a distinct restricted push trigger and still checks signed reviewed bundle', async () => {
  const internal = await read('.github/workflows/android18-internal-play-release.yml');
  const release = await read('.github/workflows/release-mobile-android.yml');
  assert.match(internal, /branches:\s*\n\s*- development\/android-native-next/);
  assert.match(internal, /mobile\/release\/android18-internal\.once/);
  assert.match(internal, /uses: \.\/\.github\/workflows\/release-mobile-android\.yml/);
  assert.match(internal, /internalCandidate: true/);
  assert.match(release, /assertAndroid18InternalScope\(request, \{ publish: true/);
  assert.match(release, /if \(!internal\) assertAndroid18ProductionScope/);
  assert.match(release, /node scripts\/release-android\.mjs --publish --internal-candidate/);
  assert.match(release, /check-android-neural18-public\.py --review-only/);
});

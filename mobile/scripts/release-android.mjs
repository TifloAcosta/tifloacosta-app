import { readFile, writeFile, copyFile, mkdir } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { parseReleaseRequest, artifactNames, assertAndroid18ProductionScope, assertAndroid18InternalScope, toPlayReleaseNotes } from './release-request.mjs';
import { chooseNextVersionCode, collectVersionCodes, createGoogleAccessToken, createPlayReleaseClient } from './google-play-release.mjs';
import { buildReleaseInfo, buildGithubSummary, buildPlayNotes } from './release-report.mjs';
import { sendUpdateNotification } from './onesignal-release-notification.mjs';

export async function runRelease({
  request,
  state = {},
  publish = false,
  play,
  oneSignal,
  build,
  packageRelease,
  aabPath = '',
  ownerInternal = false
} = {}) {
  if (!request) throw new Error('Release request is required');
  const draftOnly = ownerInternal && request.status === 'draft';
  if (ownerInternal && (!publish || request.versionName !== '1.8.0' || request.track !== 'internal' ||
      !['completed', 'draft'].includes(request.status) || request.notifyUpdate !== false)) {
    throw new Error('Internal 1.8 candidate may only publish to the existing internal track, without notification');
  }
  if (publish && request.status !== 'completed' && !draftOnly) {
    throw new Error('Publishing requires request status completed');
  }
  if (publish && !play) throw new Error('Google Play release client is required for publishing');
  if (typeof build !== 'function' || typeof packageRelease !== 'function') {
    throw new Error('Release build and packaging functions are required');
  }

  let editId = '';
  let playCodes = [];
  let existingInternal = [];
  if (publish) {
    const edit = await play.createEdit();
    editId = String(edit?.id || '').trim();
    if (!editId) throw new Error('Google Play did not return an edit id');

    const [tracksResult, bundlesResult] = await Promise.all([
      play.listTracks(editId),
      play.listBundles(editId)
    ]);
    if (ownerInternal && (tracksResult?.tracks || []).some(track => track.track === 'internal' &&
        (track.releases || []).some(release => release.name === request.versionName))) {
      throw new Error('Android 1.8 is already on the internal track; inspect the existing release instead of uploading again');
    }
    if (draftOnly) {
      existingInternal = (tracksResult?.tracks || []).find(track => track.track === 'internal')?.releases || [];
      if (existingInternal.length !== 1 || existingInternal[0].status !== 'completed' ||
          !Array.isArray(existingInternal[0].versionCodes) || existingInternal[0].versionCodes.length < 1) {
        throw new Error('Draft staging requires the previously serving internal release; stop on unexpected track state');
      }
    }
    playCodes = collectVersionCodes({
      tracks: tracksResult?.tracks || [],
      bundles: bundlesResult?.bundles || []
    });
  }

  const versionCode = chooseNextVersionCode({
    playCodes,
    localCode: Number(state?.lastSuccessfulVersionCode || 0)
  });
  const identity = { versionName: request.versionName, versionCode };

  await build(identity);
  const packaged = await packageRelease(identity);

  if (!publish) {
    return { ...identity, published: false, ...packaged };
  }

  const resolvedAabPath = typeof aabPath === 'function' ? aabPath() : aabPath;
  if (!resolvedAabPath) throw new Error('Signed AAB path is required for publication');

  // Stage labels are deliberately public and contain no tokens or account
  // identifiers. Google Play can return the same generic HTTP 403 for very
  // different missing permissions; identify the rejected operation precisely.
  async function playStep(label, operation) {
    console.log('Google Play publishing stage: ' + label);
    try {
      return await operation();
    } catch (error) {
      throw new Error('Google Play stage ' + label + ' failed: ' +
        String(error?.message || error).slice(0, 380));
    }
  }

  const uploaded = await playStep('upload signed bundle', () => play.uploadBundle(editId, resolvedAabPath));
  if (ownerInternal && Number(uploaded?.versionCode) !== versionCode) {
    throw new Error('Internal Google Play uploaded version code does not match the verified signed candidate');
  }
  if (draftOnly) {
    const draft = { name: request.versionName, status: 'draft', versionCodes: [String(versionCode)],
      inAppUpdatePriority: request.priority, releaseNotes: toPlayReleaseNotes(request.notes) };
    await playStep('stage internal draft preserving current serving release',
      () => play.updateTrackReleases(editId, 'internal', [...existingInternal, draft]));
  } else await playStep('update ' + request.track + ' track', () => play.updateTrack(editId, request.track, {
    versionName: request.versionName,
    versionCode,
    status: request.status,
    priority: request.priority,
    notes: request.notes
  }));
  await playStep('validate edition', () => play.validateEdit(editId));
  await playStep('commit edition', () => play.commitEdit(editId));

  if (request.notifyUpdate) {
    if (typeof oneSignal !== 'function') throw new Error('OneSignal sender is required for update notification');
    await oneSignal({ versionName: request.versionName });
  }

  if (draftOnly) return { ...identity, published: false, staged: true, ...packaged };
  return { ...identity, published: true, ...packaged };
}

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { stdio: 'inherit', ...options });
  if (result.status !== 0) throw new Error(`${command} failed with exit code ${result.status ?? 'unknown'}`);
}

// Production requires the integrated runtime AND independently reviewed inputs.
// This check runs before acquiring Play credentials or creating a Play edit.
export function android18ReleaseInputs(env) {
  const shazam = env.ORG_GRADLE_PROJECT_tifloShazamAar;
  const candidate = env.ORG_GRADLE_PROJECT_tifloNeuralReleaseCandidateDir;
  const review = env.ORG_GRADLE_PROJECT_tifloNeuralAndroid18PublicReviewDir;
  if (![shazam, candidate, review].every(value => typeof value === 'string' && value.trim())) {
    throw new Error('Android 1.8 requires the pinned ShazamKit SDK, all four neural engines and independent public review evidence');
  }
  if (env.ORG_GRADLE_PROJECT_tifloNeuralCandidateDir ||
      env.ORG_GRADLE_PROJECT_tifloIndependentTest === 'true') {
    throw new Error('Android 1.8 must not publish a diagnostic or independent test build');
  }
  return { candidate, review };
}

export function assertVerifiedAndroidBundleSignature(result) {
  if (result?.status !== 0 || !/^\s*jar verified\.\s*$/m.test(result.stdout || '') ||
      /jar is unsigned|unsigned entries/i.test(result.stdout || '')) {
    throw new Error('Android 1.8 requires a genuinely signed, verified AAB');
  }
}

async function cli() {
  const publish = process.argv.includes('--publish');
  const mobileDir = fileURLToPath(new URL('../', import.meta.url));
  const androidDir = `${mobileDir}android`;
  const releaseDir = `${mobileDir}release`;
  const outDir = `${releaseDir}/out`;
  const ownerInternal = process.argv.includes('--internal-candidate');
  const requestFile = ownerInternal ? 'android18-internal-request.json' : 'request.json';
  const rawRequest = JSON.parse(await readFile(`${releaseDir}/${requestFile}`, 'utf8'));
  const protectedParityRelease = publish && process.env.GITHUB_REF_NAME === 'development/android-native-next';
  if (ownerInternal) {
    const marker = (await readFile(`${releaseDir}/android18-internal.once`, 'utf8')).trim();
    assertAndroid18InternalScope(rawRequest, { publish, ref: process.env.GITHUB_REF_NAME, marker });
  } else {
    assertAndroid18ProductionScope(rawRequest, { publish, ref: process.env.GITHUB_REF_NAME });
  }
  const request = parseReleaseRequest(rawRequest);
  const neural = protectedParityRelease ? android18ReleaseInputs(process.env) : null;
  const catalog = fileURLToPath(new URL('../../android-native-prototype/app/src/main/assets/reader-neural-voice-catalog.json', import.meta.url));
  const neuralChecker = fileURLToPath(new URL('../../.github/scripts/check-android-neural18-public.py', import.meta.url));
  if (neural) {
    // Fail before even authenticating against Play if any evidence is absent.
    run('python3', [neuralChecker, '--review-only', neural.review, catalog]);
  }
  const state = JSON.parse(await readFile(`${releaseDir}/state.json`, 'utf8'));

  let play;
  if (publish) {
    const serviceAccountRaw = String(process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON || '').trim();
    if (!serviceAccountRaw) throw new Error('GOOGLE_PLAY_SERVICE_ACCOUNT_JSON is required for publishing');
    const serviceAccount = JSON.parse(serviceAccountRaw);
    const accessToken = await createGoogleAccessToken(serviceAccount);
    play = createPlayReleaseClient({ packageName: 'com.tifloacosta.app', accessToken });
  }

  let releaseAab = '';
  const result = await runRelease({
    request,
    state,
    publish,
    ownerInternal,
    play,
    oneSignal: async ({ versionName }) => {
      const apiKey = String(process.env.ONESIGNAL_REST_API_KEY || '').trim();
      if (!apiKey) throw new Error('ONESIGNAL_REST_API_KEY is required when update notification is enabled');
      return sendUpdateNotification({
        appId: 'ed030723-7f6f-4745-8cd3-6938a9d04377',
        apiKey,
        versionName
      });
    },
    build: async ({ versionName, versionCode }) => {
      const androidBuildEnv = {
        ...process.env,
        TIFLO_ANDROID_VERSION_NAME: versionName,
        TIFLO_ANDROID_VERSION_CODE: String(versionCode)
      };
      // Build the debug APK and signed release AAB in separate Gradle invocations.
      // Packaging both variants together has failed intermittently on CI runners,
      // while the validation workflow builds both sequentially successfully.
      for (const task of protectedParityRelease ? ['bundleRelease'] : ['assembleDebug', 'bundleRelease']) {
        run('./gradlew', ['--no-daemon', task, '--stacktrace'], {
          cwd: androidDir,
          env: androidBuildEnv
        });
      }
      releaseAab = `${androidDir}/app/build/outputs/bundle/release/app-release.aab`;
      if (protectedParityRelease) {
        const signature = spawnSync('jarsigner', ['-J-Duser.language=en', '-J-Duser.country=US',
          '-verify', releaseAab], { encoding: 'utf8' });
        assertVerifiedAndroidBundleSignature(signature);
      } else {
        run('jarsigner', ['-verify', releaseAab]);
      }
      if (protectedParityRelease) {
        const validationScript = fileURLToPath(new URL('../../.github/scripts/check-android-parity-bundle.py', import.meta.url));
        // Inspect the exact signed release AAB, not a previous debug bundle,
        // before any upload to Play. Find only the release merged manifest.
        run('bash', ['-c', [
          'set -euo pipefail',
          'root="$1/app/build"',
          'mapfile -t manifests < <(find "$root/intermediates/merged_manifests/release" -type f -name AndroidManifest.xml)',
          'test "${#manifests[@]}" = 1',
          'python3 "$2" --aab "$root/outputs/bundle/release/app-release.aab" --manifest "${manifests[0]}" --mapping "$root/outputs/mapping/release/mapping.txt"'
        ].join('\n'), '--', androidDir, validationScript]);
        run('python3', [neuralChecker, releaseAab,
          `${androidDir}/app/build/outputs/mapping/release/mapping.txt`, neural.candidate, neural.review, catalog]);
      }
      // Fail closed if legal notices or native arm64 phonon runtime were lost
      // between the standalone reader and the real Play AAB.
      const listed = spawnSync('unzip', ['-Z1', releaseAab], { encoding: 'utf8' });
      if (listed.status !== 0) throw new Error('Cannot inspect signed Android release bundle');
      const entries = new Set(listed.stdout.split(/\r?\n/));
      for (const required of [
        'base/assets/THIRD_PARTY_NOTICES.txt',
        'base/assets/LICENSE-LGPL-3.0.txt',
        'base/assets/LICENSE-GPL-3.0.txt',
        'base/lib/arm64-v8a/libptts_ffi.so'
      ]) {
        if (!entries.has(required)) throw new Error('Play release bundle is missing ' + required);
      }
      run('bash', ['-lc', "merged=$(find app/build/intermediates/merged_manifests -type f -name AndroidManifest.xml -print -quit); test -n \"$merged\" && grep -Fq 'android.permission.POST_NOTIFICATIONS' \"$merged\" && grep -Fq 'com.onesignal' \"$merged\""], { cwd: androidDir });
    },
    packageRelease: async ({ versionName, versionCode }) => {
      await mkdir(outDir, { recursive: true });
      const names = artifactNames({ versionName, versionCode });
      const aabSource = `${androidDir}/app/build/outputs/bundle/release/app-release.aab`;
      const apkSource = `${androidDir}/app/build/outputs/apk/debug/app-debug.apk`;
      const aabTarget = `${outDir}/${names.aab}`;
      const apkTarget = `${outDir}/${names.apk}`;
      if (!protectedParityRelease) {
        await copyFile(aabSource, aabTarget);
        await copyFile(apkSource, apkTarget);
      }

      const checks = { tests: true, signing: true, aab: true,
        apk: protectedParityRelease ? null : true, oneSignal: true,
        ...(protectedParityRelease ? { neural18: true } : {}) };
      const reportData = {
        versionName,
        versionCode,
        track: request.track,
        status: request.status,
        commit: process.env.GITHUB_SHA || '',
        checks,
        artifact: protectedParityRelease ? '' : names.zip
      };
      await writeFile(`${outDir}/INFORMACION-COMPILACION.txt`, buildReleaseInfo(reportData), 'utf8');
      await writeFile(`${outDir}/notas-google-play.txt`, buildPlayNotes(request), 'utf8');
      if (process.env.GITHUB_STEP_SUMMARY) {
        await writeFile(process.env.GITHUB_STEP_SUMMARY, `${buildGithubSummary(reportData)}\n`, { flag: 'a' });
      }
      if (protectedParityRelease) {
        const sha256 = createHash('sha256').update(await readFile(aabSource)).digest('hex');
        await writeFile(`${outDir}/INFORMACION-COMPILACION.txt`, `Signed AAB SHA-256: ${sha256}\n`, { flag: 'a' });
        return { artifact: `${outDir}/INFORMACION-COMPILACION.txt`, sha256 };
      }
      run('zip', ['-j', `${outDir}/${names.zip}`, aabTarget, apkTarget, `${outDir}/INFORMACION-COMPILACION.txt`, `${outDir}/notas-google-play.txt`]);
      return { artifact: `${outDir}/${names.zip}` };
    },
    aabPath: () => releaseAab
  });

  if (result.staged) {
    await writeFile(`${outDir}/PLAY-DRAFT.txt`, `Internal draft only: ${result.versionName} code ${result.versionCode}; published=false; SHA-256=${result.sha256}\n`, 'utf8');
  }
  if (result.published) {
    await writeFile(`${releaseDir}/state.next.json`, JSON.stringify({
      lastSuccessfulVersionCode: result.versionCode,
      lastSuccessfulVersionName: result.versionName
    }, null, 2) + '\n', 'utf8');
  }
  console.log(`Android release prepared: ${result.versionName} code ${result.versionCode}; published=${result.published}; staged=${result.staged === true}`);
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  cli().catch(error => {
    console.error(error?.message || String(error));
    process.exitCode = 1;
  });
}

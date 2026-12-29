import { readFile, writeFile, copyFile, mkdir } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { parseReleaseRequest, artifactNames, assertAndroid18ProductionScope } from './release-request.mjs';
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
  aabPath = ''
} = {}) {
  if (!request) throw new Error('Release request is required');
  if (publish && request.status !== 'completed') {
    throw new Error('Publishing requires request status completed');
  }
  if (publish && !play) throw new Error('Google Play release client is required for publishing');
  if (typeof build !== 'function' || typeof packageRelease !== 'function') {
    throw new Error('Release build and packaging functions are required');
  }

  let editId = '';
  let playCodes = [];
  if (publish) {
    const edit = await play.createEdit();
    editId = String(edit?.id || '').trim();
    if (!editId) throw new Error('Google Play did not return an edit id');

    const [tracksResult, bundlesResult] = await Promise.all([
      play.listTracks(editId),
      play.listBundles(editId)
    ]);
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

  await playStep('upload signed bundle', () => play.uploadBundle(editId, resolvedAabPath));
  await playStep('update ' + request.track + ' track', () => play.updateTrack(editId, request.track, {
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

  return { ...identity, published: true, ...packaged };
}

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { stdio: 'inherit', ...options });
  if (result.status !== 0) throw new Error(`${command} failed with exit code ${result.status ?? 'unknown'}`);
}

async function cli() {
  const publish = process.argv.includes('--publish');
  const mobileDir = fileURLToPath(new URL('../', import.meta.url));
  const androidDir = `${mobileDir}android`;
  const releaseDir = `${mobileDir}release`;
  const outDir = `${releaseDir}/out`;
  const rawRequest = JSON.parse(await readFile(`${releaseDir}/request.json`, 'utf8'));
  const protectedParityRelease = publish && process.env.GITHUB_REF_NAME === 'development/android-native-next';
  assertAndroid18ProductionScope(rawRequest, { publish, ref: process.env.GITHUB_REF_NAME });
  const request = parseReleaseRequest(rawRequest);
  if (protectedParityRelease && !process.env.ORG_GRADLE_PROJECT_tifloShazamAar) {
    throw new Error('Android 1.8 requires the recovered, pinned ShazamKit SDK');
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
      for (const task of ['assembleDebug', 'bundleRelease']) {
        run('./gradlew', ['--no-daemon', task, '--stacktrace'], {
          cwd: androidDir,
          env: androidBuildEnv
        });
      }
      releaseAab = `${androidDir}/app/build/outputs/bundle/release/app-release.aab`;
      run('jarsigner', ['-verify', releaseAab]);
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
      await copyFile(aabSource, aabTarget);
      await copyFile(apkSource, apkTarget);

      const checks = { tests: true, signing: true, aab: true, apk: true, oneSignal: true };
      const reportData = {
        versionName,
        versionCode,
        track: request.track,
        status: request.status,
        commit: process.env.GITHUB_SHA || '',
        checks,
        artifact: names.zip
      };
      await writeFile(`${outDir}/INFORMACION-COMPILACION.txt`, buildReleaseInfo(reportData), 'utf8');
      await writeFile(`${outDir}/notas-google-play.txt`, buildPlayNotes(request), 'utf8');
      if (process.env.GITHUB_STEP_SUMMARY) {
        await writeFile(process.env.GITHUB_STEP_SUMMARY, `${buildGithubSummary(reportData)}\n`, { flag: 'a' });
      }
      run('zip', ['-j', `${outDir}/${names.zip}`, aabTarget, apkTarget, `${outDir}/INFORMACION-COMPILACION.txt`, `${outDir}/notas-google-play.txt`]);
      return { artifact: `${outDir}/${names.zip}` };
    },
    aabPath: () => releaseAab
  });

  if (publish) {
    await writeFile(`${releaseDir}/state.next.json`, JSON.stringify({
      lastSuccessfulVersionCode: result.versionCode,
      lastSuccessfulVersionName: result.versionName
    }, null, 2) + '\n', 'utf8');
  }
  console.log(`Android release prepared: ${result.versionName} code ${result.versionCode}; published=${result.published}`);
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  cli().catch(error => {
    console.error(error?.message || String(error));
    process.exitCode = 1;
  });
}

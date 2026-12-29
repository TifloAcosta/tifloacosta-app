import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read = p => readFileSync(new URL('../' + p, import.meta.url), 'utf8');
test('independent opt-in changes debug identity only and excludes production-bound inputs', () => {
    const gradle = read('mobile/android/app/build.gradle');
    assert.match(gradle, /applicationId "com\.tifloacosta\.app"/);
    assert.match(gradle, /gradleProperty\('tifloIndependentTest'\)\.orElse\('false'\)/);
    assert.match(gradle, /debug\s*\{\s*if \(independentTest\) \{\s*applicationIdSuffix "\.pruebas"/);
    assert.match(gradle, /Independent test builds must not contain production-bound credentials or the private SDK/);
    assert.match(gradle, /sourceSets\.debug\.manifest\.srcFile 'src\/independentTest\/AndroidManifest\.xml'/);
    assert.match(gradle, /if \(variant\.buildType != 'debug'\) variant\.enable = false/);
    assert.match(gradle, /if \(!independentTest\) \{\s*try/);
});
test('independent overlay keeps native launcher and share formats but removes production OAuth and push', () => {
    const manifest = read('mobile/android/app/src/independentTest/AndroidManifest.xml');
    const original = read('android-native-prototype/library/src/main/AndroidManifest.xml');
    const mimeTypes = str => [...str.matchAll(/android:mimeType="([^"]+)"/g)].map(m=>m[1]).sort();
    assert.deepEqual(mimeTypes(manifest), mimeTypes(original));
    assert.match(manifest, /android:label="TifloAcosta Pruebas" android:allowBackup="false"/);
    assert.match(manifest, /android:name="com\.tifloacosta\.nativeprototype\.NativePrototypeActivity"[\s\S]*?tools:node="replace"/);
    assert.match(manifest, /android\.intent\.category\.LAUNCHER/);
    assert.doesNotMatch(manifest, /youtube-auth|android\.intent\.action\.VIEW/);
    assert.match(manifest, /NativePushConsentReceiver" tools:node="remove"/);
    const app = read('mobile/android/app/src/main/java/com/tifloacosta/app/TifloAcostaApplication.java');
    assert.match(app, /"com\.tifloacosta\.app\.pruebas"\.equals\(getPackageName\(\)\)\) return;/);
    const home = read('android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/NativePrototypeActivity.kt');
    assert.match(home, /if \(packageName == "com\.tifloacosta\.app\.pruebas"\)/);
    assert.match(home, /"com\.tifloacosta\.app\.pruebas"\) "TifloAcosta Pruebas"/);
});
test('dedicated workflow builds without secrets and verifies actual APK before upload', () => {
    const job=read('.github/workflows/android-native-next-verify.yml').split('  independent-pixel:')[1];
    assert.ok(job);
    assert.doesNotMatch(job, /secrets\./);
    assert.match(job, /-PtifloIndependentTest=true :app:assembleDebug/);
    assert.match(job, /apksigner" verify/);
    assert.ok(job.indexOf('verify-independent-pixel-apk.py') < job.indexOf('actions/upload-artifact'));
});

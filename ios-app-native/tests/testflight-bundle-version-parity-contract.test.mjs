import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const workflow = readFileSync(new URL('../../.github/workflows/ios-native-testflight-upload.yml', import.meta.url), 'utf8');
const verifier = readFileSync(new URL('../scripts/verify-testflight-ipa.py', import.meta.url), 'utf8');

test('the signed archive sets one build number across app and share extension', () => {
  assert.match(workflow, /CURRENT_PROJECT_VERSION="\$IOS_BUILD_VERSION" archive/);
  assert.match(workflow, /TIFLO_IOS_MARKETING_VERSION: "1\.7\.2"/);
  assert.match(workflow, /Confirmar rama única de la beta interna/);
  assert.ok(workflow.includes('refs/heads/development/next-public-1.6-500200-20261121'));
  assert.match(workflow, /MARKETING_VERSION="\$TIFLO_IOS_MARKETING_VERSION"/);
});

test('IPA verification names the actual mismatched bundle when versions disagree', () => {
  assert.match(verifier, /CFBundleVersion/);
  assert.match(verifier, /identifier.*actual_version/s);
});


test('1.7 public distribution injects and verifies Drive without requiring AcoustID', () => {
  const publicWorkflow = readFileSync(new URL('../../.github/workflows/ios-native-appstore-upload.yml', import.meta.url), 'utf8');
  assert.ok(publicWorkflow.includes('secrets.TIFLO_CINEMA_PUBLIC_DRIVE_API_KEY'));
  assert.ok(publicWorkflow.includes('configure-cinema-drive-key.py --require'));
  assert.ok(verifier.includes("app_info.get('TifloCinemaPublicDriveAPIKey'"));
  assert.ok(verifier.includes('actual_drive != expected_drive'));
  assert.ok(!verifier.includes('actual_client != expected_client'));
  assert.ok(!publicWorkflow.includes('TIFLO_ACOUSTID_CLIENT'));
});


test('signature diagnosis cannot upload, assign beta groups, or issue new certificates', () => {
  assert.match(workflow, /default: none/);
  assert.ok(workflow.includes("inputs.verify_build == '' && (inputs.mode == 'sign-only' || inputs.mode == 'upload')"));
  for (const step of ['Impedir beta incompleta según registro de actualización', 'Subir compilación nativa a Apple TestFlight', 'Confirmar beta disponible para probadores internos con Apple']) {
    assert.ok(workflow.includes(step + "\n        if: ${{ inputs.mode == 'upload' }}"));
  }
  assert.ok(workflow.includes("inputs.mode == 'upload' && env.NEW_P12 == 'true'"));
  assert.ok(workflow.includes("inputs.mode == 'sign-only' && '1' || '0'"));
  assert.equal((workflow.match(/if \[ "\$TIFLO_SIGNING_PREFLIGHT" != "1" \]; then/g) || []).length, 2);
  const signing = readFileSync(new URL('../scripts/ensure-signing.mjs', import.meta.url), 'utf8');
  const profiles = readFileSync(new URL('../scripts/create-appstore-profiles.mjs', import.meta.url), 'utf8');
  assert.ok(signing.indexOf("process.env.TIFLO_SIGNING_PREFLIGHT === '1'") < signing.indexOf("const keyPath="));
  assert.ok(profiles.includes("Diagnóstico sin cambios de capacidades"));
  assert.ok(workflow.includes('no se ha enviado ni se publicará como artefacto'));
});


test('experimental neural signing is explicit, isolated and cannot upload', () => {
    const prepare = readFileSync(new URL('../NeuralRuntimeCandidate/prepare-project.py', import.meta.url), 'utf8');
    assert.match(workflow, /neural_signing_diagnostic:[\s\S]*?type: boolean[\s\S]*?default: false/);
    assert.ok(workflow.includes('if [ "$TIFLO_NEURAL_SIGNING_DIAGNOSTIC" = "1" ] && [ "$TIFLO_SIGNING_PREFLIGHT" != "1" ]'));
    assert.ok(workflow.indexOf('Impedir distribución del motor experimental') < workflow.indexOf('Recuperar certificado Apple Distribution existente'));
    assert.ok(workflow.includes('--internal-signing-validation'));
    assert.ok(workflow.includes('project-neural-signing-validation.yml'));
    assert.ok(workflow.includes('xcodegen generate --spec project.yml'));
    assert.ok(prepare.includes('os.environ.get("TIFLO_SIGNING_PREFLIGHT")!="1"'));
    assert.ok(prepare.includes('source.count("CODE_SIGNING_ALLOWED: YES")!=2'));
    assert.ok(prepare.includes('source.count("CODE_SIGNING_ALLOWED: NO")!=2'));
    assert.ok(verifier.includes('if len(notices) != 21'));
    assert.ok(verifier.includes('z.read(root + \'/\' + notice.name) != notice.read_bytes()'));
    assert.ok(verifier.includes("os.environ.get('TIFLO_SIGNING_PREFLIGHT') != '1'"));
    const publicWorkflow = readFileSync(new URL('../../.github/workflows/ios-native-appstore-upload.yml', import.meta.url), 'utf8');
    assert.doesNotMatch(publicWorkflow, /internal-signing-validation|TIFLO_NEURAL_SIGNING_DIAGNOSTIC/);
});

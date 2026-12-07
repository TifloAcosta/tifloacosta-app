import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, mkdtempSync, writeFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { execFileSync } from 'node:child_process';
const original = readFileSync(new URL('../project.yml', import.meta.url), 'utf8');
const generator = new URL('../scripts/generate-phonon-diagnostic.py', import.meta.url);
const workflow = readFileSync(new URL('../../.github/workflows/ios-next-beta-validation.yml', import.meta.url), 'utf8');
test('Phonon diagnostic preserves iOS 17 public project and uses pinned SDK', () => {
    const dir = mkdtempSync(join(tmpdir(), 'phonon-spec-'));
    try {
        const source = join(dir, 'project.yml');
        const output = join(dir, 'diagnostic.yml');
        writeFileSync(source, original);
        execFileSync('python3', [generator.pathname, '--source', source, '--output', output]);
        const generated = readFileSync(output, 'utf8');
        assert.equal(readFileSync(source, 'utf8'), original);
        assert.match(original, /IPHONEOS_DEPLOYMENT_TARGET: "17.0"/);
        assert.doesNotMatch(original, /gradium-ai\/xn-ptts/);
        assert.match(generated, /IPHONEOS_DEPLOYMENT_TARGET: "18.0"/);
        assert.equal((generated.match(/deploymentTarget: "18.0"/g)||[]).length, 2);
        assert.match(generated, /exactVersion: 0.4.0/);
        assert.match(generated, /product: ptts/);
        assert.match(generated, /PRODUCT_BUNDLE_IDENTIFIER: com.tifloacosta.diagnostic.phonon\n/);
        assert.equal((generated.match(/CODE_SIGNING_ALLOWED: NO/g)||[]).length, 2);
        assert.throws(() => execFileSync('python3', [generator.pathname, '--source', source, '--output', source], {stdio:'pipe'}));
        assert.throws(() => execFileSync('python3', [generator.pathname, '--source', source, '--output', output], {stdio:'pipe'}));
        assert.equal(readFileSync(source, 'utf8'), original);
    } finally { rmSync(dir, {recursive:true,force:true}); }
    assert.match(workflow, /#if !canImport\(PhononTTS\)/);
    assert.match(workflow, /TifloAcostaPhononDiagnostic.xcodeproj/);
});

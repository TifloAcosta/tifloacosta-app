import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const source = readFileSync(new URL('../Sources/NativeNews.swift', import.meta.url), 'utf8');

test('both news sharing entry points use a single nonempty presentation payload', () => {
    assert.equal((source.match(/@State private var textSharePayload: NativeNewsTextSharePayload\?/g)||[]).length,2);
    assert.equal((source.match(/guard let payload = NativeNewsTextSharePayload\(text: NativeNewsMetadata.shareableText\(item\)\) else/g)||[]).length,2);
    assert.equal((source.match(/textSharePayload = payload/g)||[]).length,2);
    assert.equal((source.match(/\.sheet\(item: \$textSharePayload\) \{ payload in\s+NativeNewsTextShareSheet\(text: payload.text\)/g)||[]).length,2);
    assert.doesNotMatch(source,/sharedArticleText|showingTextShare/);
    const payload = source.split('private struct NativeNewsTextSharePayload: Identifiable')[1].split('private struct NativeNewsTextShareSheet')[0];
    assert.match(payload,/let id = UUID\(\)/);
    assert.match(payload,/let text: String/);
    assert.match(payload,/guard !text.trimmingCharacters\(in: \.whitespacesAndNewlines\).isEmpty else \{ return nil \}/);
});

test('share controller receives the full plain text and original source when available', () => {
    const body = source.split('static func shareableText(')[1].split('static func accessibilitySummary')[0];
    assert.match(body,/let body = articleText\(item\)/);
    assert.match(body,/return body \+ "\\n\\n" \+ url.absoluteString/);
    const controller = source.split('private struct NativeNewsTextShareSheet')[1];
    assert.match(controller,/UIActivityViewController\(activityItems: \[text\], applicationActivities: nil\)/);
});

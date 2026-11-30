import test from 'node:test';
import assert from 'node:assert/strict';
import { prepareReader, hasReturnControls } from '../scripts/prepare-resource-readers.mjs';

test('restored HTML gets two accessible return controls and keeps original content and links', () => {
  const original = '<html lang="es"><body><h1>Curso</h1><p>Texto</p><a href="https://example.org/">Enlace</a></body></html>';
  const item = { lang: 'es', title: 'Curso', restoredFromArchive: true };
  const prepared = prepareReader(original, item);
  assert.ok(hasReturnControls(prepared, 'es'));
  assert.ok(prepared.includes('<h1>Curso</h1><p>Texto</p><a href="https://example.org/">Enlace</a>'));
  assert.equal(prepareReader(prepared, item), prepared);
});

test('English restored reader with no main heading gets its escaped catalog title', () => {
  const item = { lang: 'en', title: 'A & B', restoredFromArchive: true };
  const prepared = prepareReader('<html lang="en"><body><p>Original.</p></body></html>', item);
  assert.ok(hasReturnControls(prepared, 'en'));
  assert.ok(prepared.includes('<h1>A &amp; B</h1>'));
  assert.ok(prepared.includes('<p>Original.</p>'));
});

test('invalid HTML and non-restored missing controls fail instead of hiding the regression', () => {
  assert.throws(() => prepareReader('<p>Invalid</p>', { lang: 'es', title: 'Bad', restoredFromArchive: true }));
  assert.throws(() => prepareReader('<html><body><h1>Existing</h1></body></html>', { lang: 'es', title: 'Existing' }));
});

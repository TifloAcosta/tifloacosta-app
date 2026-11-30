import { readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { parseResources } from './stamp-resource-news.mjs';
import { addReturnControl } from './migrate-readers.mjs';

const home = 'https://tifloacosta.com/';
const root = new URL('../', import.meta.url);

export function hasReturnControls(html, lang) {
  const heading = html.search(/<h1\b/i);
  const first = html.indexOf('href="' + home + '"');
  const last = html.lastIndexOf('href="' + home + '"');
  const label = lang === 'es'
    ? html.includes('Volver a la pantalla principal de TifloAcosta App')
    : /Back to (?:the )?TifloAcosta App (?:home|main) screen|Back to TifloAcosta App/.test(html);
  return heading >= 0 && first >= 0 && first < heading && last > heading && last > first && label;
}

function escapeHTML(text) {
  return String(text).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

export function prepareReader(html, item) {
  if (!['es', 'en'].includes(item.lang)) throw new Error('Unsupported resource language');
  if (hasReturnControls(html, item.lang)) return html;
  if (!item.restoredFromArchive) throw new Error('Non-restored reader needs manual review: ' + item.title);
  if (!/<body\b[^>]*>/i.test(html) || !/<\/body\s*>/i.test(html)) {
    throw new Error('Invalid reader body: ' + item.title);
  }
  let result = html;
  if (!/<h1\b/i.test(result)) {
    if (!String(item.title || '').trim()) throw new Error('Reader lacks a title');
    result = result.replace(/<body\b[^>]*>/i, tag => tag + '\n<h1>' + escapeHTML(item.title) + '</h1>\n');
  }
  result = addReturnControl(result, item.lang);
  if (!hasReturnControls(result, item.lang)) {
    throw new Error('Reader return controls need manual review: ' + item.title);
  }
  return result;
}

export async function preparePublishedReaders() {
  const resources = parseResources(await readFile(new URL('data.js', root), 'utf8'));
  const unique = new Map();
  for (const item of resources) {
    if (!item.openUrl?.startsWith(home)) throw new Error('Unexpected resource URL: ' + item.title);
    const relative = item.openUrl.slice(home.length).split('?')[0];
    if (!/^docs\/(?:es|en)\/[A-Za-z0-9._/-]+\.html$/i.test(relative) ||
        relative.split('/').some(part => part === '..' || part === '.')) {
      throw new Error('Unexpected reader path: ' + relative);
    }
    const previous = unique.get(relative);
    if (!previous || (!previous.restoredFromArchive && item.restoredFromArchive)) unique.set(relative, item);
  }
  const staged = [];
  for (const [relative, item] of unique) {
    const file = new URL(relative, root);
    const original = await readFile(file, 'utf8');
    const html = prepareReader(original, item);
    if (html !== original) staged.push({ file, html });
  }
  // Validate the entire set before changing any generated reader.
  for (const { file, html } of staged) await writeFile(file, html, 'utf8');
  console.log('Readers checked: ' + unique.size + '; restored navigation: ' + staged.length);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  preparePublishedReaders().catch(error => {
    console.error(error.message);
    process.exitCode = 1;
  });
}

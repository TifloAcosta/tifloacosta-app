// Local operator diagnostic only. Never run in GitHub Actions or publish the report.
import { readFile, realpath, writeFile } from 'node:fs/promises';
import { basename, dirname, isAbsolute, join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildIndex, makeListPage } from './cinema-central-index.mjs';

async function main() {
  if(process.env.CI || process.env.GITHUB_ACTIONS) throw Error('Local execution only');
  if(process.env.TIFLO_CINEMA_INDEX_AUTHORIZED!=='yes') throw Error('Approval required');
  const requested=process.argv[2];
  const configPath=process.env.TIFLO_CINEMA_INDEX_CONFIG;
  const key=process.env.TIFLO_CINEMA_SERVER_DRIVE_KEY;
  if(!requested || !isAbsolute(requested) || !configPath || !key || !/^AIza[A-Za-z0-9_-]{20,}$/.test(key))
    throw Error('Missing local configuration');
  const repository=await realpath(fileURLToPath(new URL('../',import.meta.url)));
  const parent=await realpath(dirname(requested));
  const relativeParent=relative(repository,parent);
  if(!relativeParent || (relativeParent!=='..' && !relativeParent.startsWith('..'+sep) && !isAbsolute(relativeParent)))
    throw Error('Report must be outside repository');
  const output=join(parent,basename(requested));
  const sourceID='audesc-latino';
  const config=JSON.parse(await readFile(configPath,'utf8'));
  const unresolved=[];
  let report=null;
  try {
    await buildIndex({sourceID,root:config[sourceID],listPage:await makeListPage(key),
      onShortcutReport:r=>{report=r},onUnresolvedShortcut:r=>unresolved.push(r)});
  } catch(error) {
    if(error?.message!=='Unresolved shortcut; publisher scope must be confirmed' || !report) throw error;
  }
  if(!report || unresolved.length!==report.outsideOrMissing+report.invalid) throw Error('Incomplete diagnostic');
  await writeFile(output,JSON.stringify({sourceID,generatedAt:new Date().toISOString(),report,unresolved},null,2),
    {flag:'wx',mode:0o600});
  console.log('Private report saved; unresolved shortcuts: '+unresolved.length);
}
main().catch(()=>{console.error('Private diagnostic failed; no report is published.');process.exitCode=1;});

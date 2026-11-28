// Read-only, opt-in central catalogue generator. Never uploads or downloads media.
// Use a dedicated server credential only after publisher approval.
import { readFile, writeFile, rename, mkdir } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { dirname, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const allowedSources = new Set(['audesc-es', 'audesc-latino']);
const idOK = id => typeof id === 'string' && /^[A-Za-z0-9_-]{10,200}$/.test(id);
const folderMime = 'application/vnd.google-apps.folder';
const shortcutMime = 'application/vnd.google-apps.shortcut';
// Explicit owner decision 28-11-2026: only the identified redundant root shortcut.
// Hash the public shortcut identifier rather than recording its raw ID or target.
const excludedLatinoShortcut = '335bf5292bec20701bbdbe4bafc9397ac5252e285f795bf9fdd88ad1baa535e7';
// Exact parent and shortcut identity, plus verified binding to the target.
// null means the owner explicitly excluded the shortcut on 28 November.
const latinoRootID='1QLdGMKfZBKo7KtCyXGQM4UJUoL7P8id0';
const approvedLatinoShortcuts=[["1DEmHUN-xBHxhTlfyYVFGvPW9SThjpSiZ","17GZZao6FwH587yIJyUWO5exe0Z73RdEr","folder","888a17cc67457a75ad26b719be1b3cffca7a88c71ed612a91541d0b32ad00632"],["174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1VbQc07vPHPZQuy7wzzlK5lUnXOZFCXyX","folder","3f0a11412c85b289bac1236347a6a7d28fee5c3fedda2e643e8a0704f870041c"],["174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1ys-vyz4idwHMElbpeADiwyJPRXqz3egN","folder","204fa37a6fc55315814cddabf79ea126beee37b16a210736613cb7f172d13995"],["1Pbrolzpg7zcRNWXkA8NXerouwC_QUoPX","12LUl5iP7lcgZUJnutlZ46wen31-8eu9Z","folder",null],["1Of68gI_DTRW_qnZk2ANEbu5xtV4FlU8Q","1_O-8s6awur8s3-QdjAmFGQiTA5B89oTS","folder","807db62bacbebd8930044218b9a8279a895ab8078a4d6cb0f55444f397daa329"],["1jy2k1_LbEXbyikNpe_lRzABhOj4nqbUP","1EYiOXwRPZSTPNKf0Qj2fKvDTavH_x6Lx","folder","7cdb2974b9c67b92b5bc6db487861a1f911136a6effc3f61c91f877c56c260e0"],["12TREBBwe_dcVorRwunT3eVF-drbRhS9I","1rOyDk16PdH92fz5NpM0jcEIgF3qPfr0c","file",null],["12TREBBwe_dcVorRwunT3eVF-drbRhS9I","1LbxhSjxuxxLRTYr0t3GTcBJ2w9Ns3sjP","file",null],["1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1Fws7_AkPIxLlYVn759ncwTRZFl9o39RR","file","1ee5bddd75d4a8fcb0782ab1db3b9111d97894bac9840d1091d5adf301012fd1"],["1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1hDRCaBccXcm1sHjb7GeySjRo5w4ANK92","file","e79ec320cac57af7eb4a4ce65b8a99af3b904117e7500a7f25dc051e39b10041"],["1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1AzxSTd8iyL7RWcbG_1Qr7IKo9waq3c15","folder","cb45e00cf5dda0334dac947c6265d54a4c9a3b344fbd5fe2ef5086182c396f3b"],["1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1Iy0gyvt5tHGdcKhZHJ45e5NAgRSFunW7","folder","e0ca48ce59d80073e18b1445ad3ebb857c21b340691973c4af6a16e3deb9cbba"]];
export function scopedShortcutPolicy(sourceID, root, folder, entry) {
  if(sourceID!=='audesc-latino' || root?.id!==latinoRootID || entry?.mimeType!==shortcutMime) return null;
  const row=approvedLatinoShortcuts.find(([parent,id])=>parent===folder.id && id===entry.id);
  if(!row)return null;
  const detail=entry.shortcutDetails;
  if(!detail || (detail.targetMimeType===folderMime)!==(row[2]==='folder')) throw Error('Approved shortcut type changed');
  if(row[3]===null)return {excluded:true};
  if(!idOK(detail.targetId) || createHash('sha256').update(entry.id+'\n'+detail.targetId).digest('hex')!==row[3]) throw Error('Approved shortcut destination changed');
  return {excluded:false};
}
export function isExcludedShortcut(sourceID, root, folder, entry) {
  if(scopedShortcutPolicy(sourceID,root,folder,entry)?.excluded)return true;
  return sourceID === 'audesc-latino' && folder.id === root.id &&
    entry.mimeType === shortcutMime && entry.shortcutDetails?.targetMimeType === folderMime &&
    idOK(entry.id) && createHash('sha256').update(entry.id).digest('hex') === excludedLatinoShortcut;
}
const media = /\.(mp3|m4a|m4b|aac|wav|aif|aiff|caf|flac|mp4|m4v|mov)$/i;
const clean = item => ({
  id: item.id, name: item.name, isFolder: item.mimeType === folderMime,
  ...(Number.isSafeInteger(Number(item.size)) && item.size != null ? {size:Number(item.size)} : {})
});

export async function buildIndex({sourceID, root, listPage, now = () => new Date(), onShortcutReport = () => {}, onUnresolvedShortcut = null, resolveApprovedShortcut = null}) {
  if (!allowedSources.has(sourceID) || !idOK(root?.id) || root.mimeType !== folderMime) throw Error('Invalid approved root');
  const pending = [{path:[root], token:null}];
  const folders = new Set([root.id]), pages = new Set(), hits = new Map();
  const physical = new Map([[root.id, root.mimeType]]), shortcuts = [];
  let excluded = 0, resolved = 0;
  for (let offset=0; offset<pending.length; offset++) {
    const {path, token} = pending[offset];
    const folder = path.at(-1);
    const cursor = JSON.stringify([folder.id, token]);
    if (pages.has(cursor)) throw Error('Repeated cursor; incomplete catalogue');
    pages.add(cursor);
    const page = await listPage(folder, path, token);
    if (!Array.isArray(page?.files) || page.incompleteSearch) throw Error('Incomplete catalogue');
    for (const rawEntry of page.files) {
      let entry=rawEntry;
      if (!idOK(entry?.id) || typeof entry.name !== 'string' || !entry.name || entry.name.length >= 500) throw Error('Invalid catalogue entry');
      if (isExcludedShortcut(sourceID, root, folder, entry)) { excluded++; continue; }
      if(entry.mimeType===shortcutMime && resolveApprovedShortcut && scopedShortcutPolicy(sourceID,root,folder,entry)?.excluded===false){
        const target=await resolveApprovedShortcut(entry,path);
        if(!target || target.id!==entry.shortcutDetails.targetId || target.mimeType!==entry.shortcutDetails.targetMimeType ||
           target.trashed===true || typeof target.name!=='string' || !target.name || target.name.length>=500 ||
           (target.mimeType!==folderMime && (!media.test(target.name) || target.capabilities?.canDownload!==true))) throw Error('Approved shortcut target unavailable');
        entry={...target,name:target.mimeType===folderMime?entry.name:target.name};
        resolved++;
      }
      if (entry.mimeType === shortcutMime) {
        shortcuts.push({detail:entry.shortcutDetails ?? {},
          ...(onUnresolvedShortcut ? {location:[...path.map(item=>item.name),entry.name]} : {})});
        continue;
      }
      physical.set(entry.id, entry.mimeType);
      if (entry.mimeType === folderMime) {
        if (!folders.has(entry.id)) {
          folders.add(entry.id);
          pending.push({path:[...path,entry],token:null});
        }
      } else if (media.test(entry.name)) {
        hits.set(entry.id,{sourceID,entry:clean(entry),path:path.map(clean)});
      }
    }
    if (page.nextPageToken != null) {
      if (typeof page.nextPageToken !== 'string' || !page.nextPageToken || page.nextPageToken.length >= 2048) throw Error('Invalid cursor');
      pending.push({path,token:page.nextPageToken});
    }
    if (offset >= 255) {
      pending.splice(0,offset+1);
      offset = -1;
    }
  }
  // Resolve only targets independently reached through the physical authorized tree.
  // This deliberately never follows a shortcut outside the tree, even if publicly readable.
  // Internal shortcuts are redundant references; preserve the real path and deduplicate by ID.
  const report={total:shortcuts.length+excluded+resolved,excluded,resolved,internal:0,outsideOrMissing:0,invalid:0,unresolvedFolders:0};
  for(const {detail,location} of shortcuts) {
    const valid=idOK(detail.targetId) && typeof detail.targetMimeType==='string';
    if(valid && physical.get(detail.targetId)===detail.targetMimeType) {report.internal++; continue;}
    if(!valid) report.invalid++;
    else {
      report.outsideOrMissing++;
      if(detail.targetMimeType===folderMime) report.unresolvedFolders++;
    }
    // Private caller only: path to the shortcut itself, never the target ID,
    // a resource key or a request to an outside target.
    if(onUnresolvedShortcut) onUnresolvedShortcut({
      location, targetKind:detail.targetMimeType===folderMime?'folder':valid?'file-or-other':'unknown',
      reason:valid?'outside-or-missing':'invalid-metadata'
    });
  }
  onShortcutReport(report);
  if(report.outsideOrMissing || report.invalid) throw Error('Unresolved shortcut; publisher scope must be confirmed');
  return {schema:1,sourceID,rootID:root.id,generatedAt:now().toISOString(),complete:true,hits:[...hits.values()]};
}

export async function makeListPage(key, { onRequest = () => {} } = {}) {
  return async (folder,path,token) => {
    const url = new URL('https://www.googleapis.com/drive/v3/files');
    url.searchParams.set('q', "'"+folder.id+"' in parents and trashed = false");
    url.searchParams.set('fields','nextPageToken,incompleteSearch,files(id,name,mimeType,size,resourceKey,shortcutDetails(targetId,targetMimeType,targetResourceKey))');
    url.searchParams.set('pageSize','500');
    url.searchParams.set('supportsAllDrives','true');
    url.searchParams.set('includeItemsFromAllDrives','true');
    if (token) url.searchParams.set('pageToken',token);
    const keys = path.filter(x=>idOK(x.resourceKey)).map(x=>x.id+'/'+x.resourceKey).join(',');
    const headers = {'X-Goog-Api-Key':key,...(keys?{'X-Goog-Drive-Resource-Keys':keys}:{})};
    for (let attempt=0;attempt<3;attempt++) {
      let response;
      try {
        onRequest();
        response = await fetch(url,{headers,redirect:'error',signal:AbortSignal.timeout(45000)});
      } catch {
        if(attempt===2) throw Error('Catalogue connection failed');
      }
      if(response?.ok) return await response.json();
      if(response && response.status!==429 && response.status<500) throw Error('Catalogue access refused: '+response.status);
      if(attempt<2) await new Promise(r=>setTimeout(r,1000*2**attempt));
    }
    throw Error('Catalogue temporarily unavailable');
  };
}

export function makeApprovedShortcutResolver(key, {onRequest=()=>{}}={}) {
  async function metadata(id,fields,resources){
    const url=new URL('https://www.googleapis.com/drive/v3/files/'+id);
    url.searchParams.set('fields',fields);
    url.searchParams.set('supportsAllDrives','true');
    const keys=resources.filter(x=>idOK(x.resourceKey)).map(x=>x.id+'/'+x.resourceKey).join(',');
    const headers={'X-Goog-Api-Key':key,...(keys?{'X-Goog-Drive-Resource-Keys':keys}:{})};
    for(let attempt=0;attempt<3;attempt++){
      let response;
      try{onRequest();response=await fetch(url,{headers,redirect:'error',signal:AbortSignal.timeout(45000)});}catch{}
      if(response?.ok)return await response.json();
      if(response && response.status!==429 && response.status<500)throw Error('Approved shortcut target unavailable');
      if(attempt<2)await new Promise(r=>setTimeout(r,1000*2**attempt));
    }
    throw Error('Approved shortcut target unavailable');
  }
  return async(entry,path)=>{
    const listed=entry.shortcutDetails;
    const alias=await metadata(entry.id,'id,mimeType,parents,trashed,shortcutDetails(targetId,targetMimeType,targetResourceKey)',[...path,entry]);
    const d=alias.shortcutDetails;
    if(alias.id!==entry.id || alias.mimeType!==shortcutMime || alias.trashed===true ||
       (Array.isArray(alias.parents) && alias.parents.length && !alias.parents.includes(path.at(-1).id)) ||
       d?.targetId!==listed.targetId || d?.targetMimeType!==listed.targetMimeType)throw Error('Approved shortcut destination changed');
    const targetKey=d.targetResourceKey??listed.targetResourceKey;
    const meta=await metadata(d.targetId,'id,name,mimeType,trashed,size,resourceKey,capabilities(canDownload,canListChildren)',[...path,{id:d.targetId,resourceKey:targetKey}]);
    return {...meta,resourceKey:meta.resourceKey??targetKey};
  };
}

async function main() {
  // Explicit configuration must be supplied outside this repository.
  if(process.env.TIFLO_CINEMA_INDEX_AUTHORIZED !== 'yes') throw Error('Publisher central-index approval required');
  const key=process.env.TIFLO_CINEMA_SERVER_DRIVE_KEY;
  if(!key || !process.env.TIFLO_CINEMA_INDEX_CONFIG || !process.env.TIFLO_CINEMA_INDEX_OUTPUT) throw Error('Dedicated server key and approved configuration required');
  const config=JSON.parse(await readFile(process.env.TIFLO_CINEMA_INDEX_CONFIG,'utf8'));
  const output=resolve(process.env.TIFLO_CINEMA_INDEX_OUTPUT);
  // One snapshot per variant, no network publishing. A failed traversal never replaces a good file.
  const listPage=await makeListPage(key);
  for(const sourceID of allowedSources) {
    const root=config[sourceID];
    const snapshot=await buildIndex({sourceID,root,listPage,resolveApprovedShortcut:makeApprovedShortcutResolver(key)});
    const destination=resolve(output,sourceID+'.json');
    await mkdir(dirname(destination),{recursive:true,mode:0o700});
    const temporary=destination+'.tmp';
    await writeFile(temporary,JSON.stringify(snapshot),{mode:0o600});
    await rename(temporary,destination);
    console.log(sourceID+': '+snapshot.hits.length+' metadata records, complete');
  }
}
if(process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  main().catch(error=>{console.error(error.message);process.exitCode=1;});
}

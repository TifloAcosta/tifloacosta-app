// One-off metadata-only probe, no publication or media download.
// Explicit owner approval on 28 November: exactly the twelve verified shortcuts.
import {createHash} from 'node:crypto';
import {readFile} from 'node:fs/promises';
import {buildIndex,makeListPage,isExcludedShortcut} from './cinema-central-index.mjs';
const approved=[["1DEmHUN-xBHxhTlfyYVFGvPW9SThjpSiZ","17GZZao6FwH587yIJyUWO5exe0Z73RdEr","folder"],["174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1VbQc07vPHPZQuy7wzzlK5lUnXOZFCXyX","folder"],["174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1ys-vyz4idwHMElbpeADiwyJPRXqz3egN","folder"],["1Pbrolzpg7zcRNWXkA8NXerouwC_QUoPX","12LUl5iP7lcgZUJnutlZ46wen31-8eu9Z","folder"],["1Of68gI_DTRW_qnZk2ANEbu5xtV4FlU8Q","1_O-8s6awur8s3-QdjAmFGQiTA5B89oTS","folder"],["1jy2k1_LbEXbyikNpe_lRzABhOj4nqbUP","1EYiOXwRPZSTPNKf0Qj2fKvDTavH_x6Lx","folder"],["12TREBBwe_dcVorRwunT3eVF-drbRhS9I","1rOyDk16PdH92fz5NpM0jcEIgF3qPfr0c","file"],["12TREBBwe_dcVorRwunT3eVF-drbRhS9I","1LbxhSjxuxxLRTYr0t3GTcBJ2w9Ns3sjP","file"],["1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1Fws7_AkPIxLlYVn759ncwTRZFl9o39RR","file"],["1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1hDRCaBccXcm1sHjb7GeySjRo5w4ANK92","file"],["1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1AzxSTd8iyL7RWcbG_1Qr7IKo9waq3c15","folder"],["1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1Iy0gyvt5tHGdcKhZHJ45e5NAgRSFunW7","folder"]];
const folderMime='application/vnd.google-apps.folder';
const shortcutMime='application/vnd.google-apps.shortcut';
const idOK=x=>typeof x==='string' && /^[A-Za-z0-9_-]{10,200}$/.test(x);
const key=process.env.TIFLO_CINEMA_SERVER_DRIVE_KEY;
const config=JSON.parse(await readFile(process.env.TIFLO_CINEMA_INDEX_CONFIG,'utf8'));
const root=config['audesc-latino'];
if(!key || !idOK(root?.id)) throw Error('Missing configuration');
const candidates=new Map();
const client=await makeListPage(key);
let report=null;
try {
  await buildIndex({sourceID:'audesc-latino',root,onShortcutReport:r=>report=r,listPage:async(folder,path,token)=>{
    const page=await client(folder,path,token);
    for(const entry of page.files) {
      if(entry.mimeType!==shortcutMime || isExcludedShortcut('audesc-latino',root,folder,entry)) continue;
      const slot=approved.findIndex(([parent,id])=>parent===folder.id && id===entry.id);
      if(slot<0 || candidates.has(slot)) throw Error('Unexpected shortcut; stop');
      candidates.set(slot,{entry,path});
    }
    return page;
  }});
} catch(e) {
  if(e.message!=='Unresolved shortcut; publisher scope must be confirmed' || !report) throw Error('Scope verification failed');
}
if(!report || report.outsideOrMissing!==12 || report.invalid!==0 || report.excluded!==1 || candidates.size!==12) throw Error('Approved set changed');
const digest=x=>createHash('sha256').update(x).digest('hex');
let accessible=0,folders=0,files=0;
for(let i=0;i<approved.length;i++){
  const {entry,path}=candidates.get(i),detail=entry.shortcutDetails;
  const kind=approved[i][2];
  let phase='listed-type';
  try{
    if(!idOK(detail?.targetId) || (detail.targetMimeType===folderMime)!==(kind==='folder')) throw Error('Unexpected type');
    // Fetch current shortcut metadata to obtain its resource key, when required.
    const headers={'X-Goog-Api-Key':key};
    const resourceHeaders=[...path,entry].filter(x=>idOK(x.resourceKey)).map(x=>x.id+'/'+x.resourceKey);
    if(resourceHeaders.length)headers['X-Goog-Drive-Resource-Keys']=resourceHeaders.join(',');
    phase='shortcut-request';
    const url=new URL('https://www.googleapis.com/drive/v3/files/'+entry.id);
    url.searchParams.set('fields','id,mimeType,parents,trashed,shortcutDetails(targetId,targetMimeType,targetResourceKey)');
    url.searchParams.set('supportsAllDrives','true');
    const aliasResponse=await fetch(url,{headers,redirect:'error',signal:AbortSignal.timeout(30000)});
    if(!aliasResponse.ok){console.log(JSON.stringify({slot:i+1,kind,status:aliasResponse.status,phase:'shortcut'}));continue;}
    const alias=await aliasResponse.json(),d=alias.shortcutDetails;
    // The full physical listing just established the parent. Google may omit
    // parents for a link-shared item; a contradictory returned parent fails.
    phase='shortcut-identity';
    if(alias.id!==entry.id || alias.trashed===true || alias.mimeType!==shortcutMime) throw Error('Shortcut identity');
    phase='shortcut-parent';
    if(Array.isArray(alias.parents) && alias.parents.length && !alias.parents.includes(approved[i][0])) throw Error('Shortcut parent');
    phase='shortcut-target';
    if(d?.targetId!==detail.targetId || d?.targetMimeType!==detail.targetMimeType) throw Error('Shortcut changed');
    const targetHeaders={...headers};
    const targetKey=d.targetResourceKey??detail.targetResourceKey;
    if(idOK(targetKey)) targetHeaders['X-Goog-Drive-Resource-Keys']=[...resourceHeaders,d.targetId+'/'+targetKey].join(',');
    phase='target-request';
    const dest=new URL('https://www.googleapis.com/drive/v3/files/'+d.targetId);
    dest.searchParams.set('fields','id,name,mimeType,trashed,size,capabilities(canDownload,canListChildren)');
    dest.searchParams.set('supportsAllDrives','true');
    const response=await fetch(dest,{headers:targetHeaders,redirect:'error',signal:AbortSignal.timeout(30000)});
    if(!response.ok){console.log(JSON.stringify({slot:i+1,kind,status:response.status,phase:'target'}));continue;}
    const meta=await response.json();
    phase='target-identity';
    if(meta.id!==d.targetId || meta.trashed===true || meta.mimeType!==d.targetMimeType || meta.mimeType===shortcutMime) throw Error('Target changed');
    let ready=false;
    if(kind==='folder'){
      phase='folder-list';
      const target={...meta,resourceKey:targetKey};
      const page=await client(target,[...path,target],null);
      ready=Array.isArray(page.files)&&!page.incompleteSearch;
      if(ready) folders++;
    } else {
      phase='file-capability';
      ready=meta.capabilities?.canDownload===true && /\.(mp3|m4a|m4b|aac|wav|aif|aiff|caf|flac|mp4|m4v|mov)$/i.test(meta.name);
      if(ready) files++;
    }
    if(ready) accessible++;
    console.log(JSON.stringify({slot:i+1,kind,ready,audio:kind==='file'&&/^audio\//.test(meta.mimeType),phase,downloadCapability:kind==='file'?(meta.capabilities?.canDownload??null):null,binding:digest(entry.id+'\n'+d.targetId)}));
  }catch{console.log(JSON.stringify({slot:i+1,kind,ready:false,phase}));}
}
console.log(JSON.stringify({approved:12,accessible,folders,files,metadataOnly:true,publication:false}));
if(accessible!==12) process.exitCode=1;

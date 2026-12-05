// Read-only bounded live diagnostic. Never output identifiers, keys or media.
import { createHash } from 'node:crypto';
const key=process.env.TIFLO_ANDROID_CINEMA_DRIVE_KEY;
const cert=process.env.TIFLO_CINEMA_PROBE_CERT;
const idOK=s=>typeof s==='string' && /^[A-Za-z0-9_-]{10,200}$/.test(s);
if(!key || !/^[A-Fa-f0-9]{40}$/.test(cert??'')) throw Error('Missing probe configuration');
const headers={'X-Goog-Api-Key':key,'X-Android-Package':'com.tifloacosta.app','X-Android-Cert':cert,'Accept-Encoding':'identity'};
async function get(path,params,extra={}){
 const u=new URL('https://www.googleapis.com/drive/v3/'+path);
 for(const [k,v] of Object.entries(params))u.searchParams.set(k,v);
 return fetch(u,{headers:{...headers,...extra},redirect:'error',signal:AbortSignal.timeout(20000)});
}
async function meta(id){
 if(!idOK(id))throw Error('Invalid ID');
 const r=await get('files/'+id,{fields:'id,mimeType,parents,trashed,size,capabilities(canDownload),shortcutDetails(targetId,targetMimeType)',supportsAllDrives:'true'});
 if(!r.ok)throw Error('Metadata HTTP '+r.status);
 return r.json();
}
async function listed(parent,id){
 let cursor='',seen=new Set();
 for(let i=0;i<200;i++){
  const r=await get('files',{q:"'"+parent+"' in parents and trashed = false",fields:'nextPageToken,incompleteSearch,files(id)',pageSize:'1000',supportsAllDrives:'true',includeItemsFromAllDrives:'true',...(cursor?{pageToken:cursor}:{})});
  if(!r.ok)throw Error('List HTTP '+r.status);
  const p=await r.json();if(p.incompleteSearch)throw Error('Incomplete listing');
  if(p.files?.some(f=>f.id===id))return true;
  cursor=p.nextPageToken;if(!cursor)return false;
  if(seen.has(cursor))throw Error('Repeated cursor');seen.add(cursor);
 }
 return false;
}
const approvedAliases=[["1DEmHUN-xBHxhTlfyYVFGvPW9SThjpSiZ","17GZZao6FwH587yIJyUWO5exe0Z73RdEr","folder","888a17cc67457a75ad26b719be1b3cffca7a88c71ed612a91541d0b32ad00632"],["174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1VbQc07vPHPZQuy7wzzlK5lUnXOZFCXyX","folder","3f0a11412c85b289bac1236347a6a7d28fee5c3fedda2e643e8a0704f870041c"],["174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1ys-vyz4idwHMElbpeADiwyJPRXqz3egN","folder","204fa37a6fc55315814cddabf79ea126beee37b16a210736613cb7f172d13995"],["1Of68gI_DTRW_qnZk2ANEbu5xtV4FlU8Q","1_O-8s6awur8s3-QdjAmFGQiTA5B89oTS","folder","807db62bacbebd8930044218b9a8279a895ab8078a4d6cb0f55444f397daa329"],["1jy2k1_LbEXbyikNpe_lRzABhOj4nqbUP","1EYiOXwRPZSTPNKf0Qj2fKvDTavH_x6Lx","folder","7cdb2974b9c67b92b5bc6db487861a1f911136a6effc3f61c91f877c56c260e0"],["1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1Fws7_AkPIxLlYVn759ncwTRZFl9o39RR","file","1ee5bddd75d4a8fcb0782ab1db3b9111d97894bac9840d1091d5adf301012fd1"],["1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1hDRCaBccXcm1sHjb7GeySjRo5w4ANK92","file","e79ec320cac57af7eb4a4ce65b8a99af3b904117e7500a7f25dc051e39b10041"],["1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1AzxSTd8iyL7RWcbG_1Qr7IKo9waq3c15","folder","cb45e00cf5dda0334dac947c6265d54a4c9a3b344fbd5fe2ef5086182c396f3b"],["1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1Iy0gyvt5tHGdcKhZHJ45e5NAgRSFunW7","folder","e0ca48ce59d80073e18b1445ad3ebb857c21b340691973c4af6a16e3deb9cbba"]];
async function auditAliases(index,root){
 let matched=0, verified=0, absent=0;
 const edges=new Map();
 for(const h of index.hits){
  const chain=[...h.path.map(p=>p.id),h.entry.id];
  for(let i=1;i<chain.length;i++){
   const parent=chain[i-1],target=chain[i],folder=i<chain.length-1;
   if(!approvedAliases.some(a=>a[0]===parent))continue;
   for(const [p,alias,type,binding] of approvedAliases){
    if(p===parent && (type==='folder')===folder && createHash('sha256').update(alias+'\n'+target).digest('hex')===binding){
     edges.set(alias,{parent,target,folder});break;
    }
   }
  }
 }
 console.log('Latino alias audit: published root matches legacy policy: '+(root==='1QLdGMKfZBKo7KtCyXGQM4UJUoL7P8id0'));
 for(const [parent,alias,type,binding] of approvedAliases){
  const edge=edges.get(alias);
  if(!edge){absent++;continue;}
  matched++;
  const a=await meta(alias);
  if(a.id!==alias||a.trashed!==false||a.mimeType!=='application/vnd.google-apps.shortcut'||a.shortcutDetails?.targetId!==edge.target||(a.shortcutDetails.targetMimeType==='application/vnd.google-apps.folder')!==edge.folder)throw Error('Alias binding changed');
  if(!a.parents?.includes(parent)&&!await listed(parent,alias))throw Error('Alias parent unconfirmed');
  const target=await meta(edge.target);
  if(target.id!==edge.target||target.trashed!==false||target.mimeType!==a.shortcutDetails.targetMimeType)throw Error('Alias target unavailable');
  verified++;
 }
 console.log('Latino alias audit: matched '+matched+', verified '+verified+', absent from published paths '+absent);
 if(matched!==verified)throw Error('Alias verification incomplete');
}
async function run(source,root){
 if(!idOK(root))throw Error('Missing trusted root');
 const r=await fetch('https://multicines.tifloacosta.com/multicines-indice/'+source+'.json',{redirect:'error',signal:AbortSignal.timeout(30000)});
 if(!r.ok)throw Error('Index HTTP '+r.status);
 const index=await r.json();
 if(index.sourceID!==source||index.rootID!==root||index.complete!==true)throw Error('Index root mismatch');
 const folderMime='application/vnd.google-apps.folder';
 const rootMeta=await meta(root);if(rootMeta.id!==root||rootMeta.trashed||rootMeta.mimeType!==folderMime)throw Error('Invalid root');
 let successes=0;
 const candidates=index.hits.filter(h=>/\.(mp3|m4a|mp4)$/i.test(h.entry?.name??''));
 for(const h of candidates.slice(0,8)){
  try{
   const chain=[...h.path.map(p=>p.id),h.entry.id];
   if(chain[0]!==root||chain.length>101||!chain.every(idOK)||new Set(chain).size!==chain.length)throw Error('Invalid path');
   let m;
   for(let i=1;i<chain.length;i++){
    m=await meta(chain[i]);if(m.id!==chain[i]||m.trashed!==false)throw Error('Invalid metadata');
    if(i<chain.length-1&&m.mimeType!==folderMime)throw Error('Not folder');
    if(!m.parents?.includes(chain[i-1])){
      const ok=await listed(chain[i-1],chain[i]);
      console.log(source+' edge '+i+': parent metadata absent/mismatch; live listing '+(ok?'confirmed':'not confirmed'));
      if(!ok)throw Error('Membership not confirmed');
    }
   }
   if(!m?.capabilities?.canDownload||!(/^(audio|video)\//.test(m.mimeType)||m.mimeType==='application/octet-stream')||!Number.isSafeInteger(Number(m.size))||Number(m.size)<2)throw Error('Media unavailable');
   for(const offset of [0,Math.min(65536,Number(m.size)-1)]){
    const end=Math.min(offset+1023,Number(m.size)-1);
    const media=await get('files/'+h.entry.id,{alt:'media',supportsAllDrives:'true'},{Range:'bytes='+offset+'-'+end});
    if(media.status!==206||media.headers.get('content-range')!=='bytes '+offset+'-'+end+'/'+m.size){await media.body?.cancel();throw Error('Range rejected HTTP '+media.status);}
    const bytes=await media.arrayBuffer();if(bytes.byteLength!==end-offset+1)throw Error('Range length mismatch');
   }
   console.log(source+': verified membership and two byte ranges');successes++;break;
  }catch(e){console.log(source+': '+(e instanceof Error && /^(Invalid |Not folder|Metadata HTTP |List HTTP |Incomplete listing|Repeated cursor|Membership not confirmed|Media unavailable|Range rejected HTTP |Range length mismatch)/.test(e.message)?e.message:'Request failed'))}
 }
 if(!successes)throw Error(source+': no verified sample');
 if(source==='audesc-latino')await auditAliases(index,root);
}
let failed=false;
for(const [s,r] of [['audesc-es',process.env.TIFLO_ANDROID_CINEMA_ROOT_ES],['audesc-latino',process.env.TIFLO_ANDROID_CINEMA_ROOT_LATINO]]){try{await run(s,r)}catch(e){console.log(s+': probe failed');failed=true}}
if(failed)process.exitCode=1;

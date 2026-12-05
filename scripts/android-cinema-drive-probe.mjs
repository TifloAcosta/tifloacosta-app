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
}
let failed=false;
for(const [s,r] of [['audesc-es',process.env.TIFLO_ANDROID_CINEMA_ROOT_ES],['audesc-latino',process.env.TIFLO_ANDROID_CINEMA_ROOT_LATINO]]){try{await run(s,r)}catch(e){console.log(s+': probe failed');failed=true}}
if(failed)process.exitCode=1;

// Explicit owner-authorized App Review only: no release endpoint.
import crypto from 'node:crypto';
import {pathToFileURL} from 'node:url';
import {collectApplePages} from './native-testflight-preflight.mjs';
import {getAPI} from './native-neural-internal-inventory.mjs';
const VERSION='b0a07c9d-3978-4195-ba9a-dfa55c8c3677';
const BUILD='42da8229-7e3b-404b-a3f2-1837281bb132';
const LOCAL='64f6e198-0162-44c5-8a70-a99095b73a14';
const NEWS='TifloLector incorpora voces neuronales locales descargables, organizadas por motor e idioma, con controles de instalación y opciones de lectura. Se incluyen mejoras de navegación y accesibilidad, ajustes en la reproducción y búsqueda de Multicines, y correcciones de funcionamiento en distintas secciones. La disponibilidad y el rendimiento de las voces dependen de la compatibilidad del dispositivo.';
const NOTE='Version 1.8, build 500206. The local neural voices can be browsed in TifloLector by engine, with optional model downloads, attribution and license notices. Supertonic requires explicit acceptance of its model terms before installation and use. NVIDIA Magpie is available in the catalog; some device-dependent performance and previously installed voice-selection limitations remain. Existing system voices remain available. No account is needed for these local reading features. Release is manual, after review.';
const state=v=>v.attributes?.appVersionState??v.attributes?.appStoreState;
const eligible=new Set(['WAITING_FOR_REVIEW','IN_REVIEW','PENDING_DEVELOPER_RELEASE','ACCEPTED','READY_FOR_REVIEW','WAITING_FOR_EXPORT_COMPLIANCE']);
function confirmManual(v){
 if(v?.id!==VERSION||v.attributes?.versionString!=='1.8'||v.attributes?.platform!=='IOS'||v.attributes?.releaseType!=='MANUAL'||v.attributes?.earliestReleaseDate!=null)throw Error('Manual release not confirmed');
 return v;
}
const one=(xs,msg)=>{if(xs.length!==1)throw Error(msg);return xs[0];};
const data=(type,id)=>({type,id});
export async function submit(get,write){
 const pages=route=>collectApplePages(get,route);
 const app=one((await pages('apps?filter%5BbundleId%5D=com.tifloacosta.app&limit=200')).filter(x=>x.attributes?.bundleId==='com.tifloacosta.app'),'App ambiguous');
 const id=app.id;
 const version=async()=>confirmManual((await get('appStoreVersions/'+VERSION)).data);
 let v=await version();
 const trains=await pages('preReleaseVersions?filter%5Bapp%5D='+id+'&filter%5Bplatform%5D=IOS&limit=200');
 const train=one(trains.filter(t=>t.attributes?.version==='1.8'&&t.attributes?.platform==='IOS'),'Version train ambiguous');
 const build=one((await pages('builds?filter%5BpreReleaseVersion%5D='+train.id+'&limit=200')).filter(b=>b.attributes?.version==='500206'),'Build number ambiguous');
 if(build.id!==BUILD||build.attributes.processingState!=='VALID'||build.attributes.buildAudienceType!=='APP_STORE_ELIGIBLE'||build.attributes.expired!==false||build.attributes.usesNonExemptEncryption!==false)throw Error('Build is not confirmed eligible; no changes');
 const linked=async()=> (await get('appStoreVersions/'+VERSION+'/relationships/build')).data;
 if(eligible.has(state(v))){
   if((await linked())?.id!==BUILD)throw Error('Version not linked to expected build');
   return {version:'1.8',build:'500206',state:state(v),releaseType:'MANUAL',already:true};
 }
 if(state(v)!=='PREPARE_FOR_SUBMISSION')throw Error('Unexpected version state');
 const l=one(await pages('appStoreVersions/'+VERSION+'/appStoreVersionLocalizations?limit=200'),'Unexpected localization count');
 if(l.id!==LOCAL||l.attributes?.locale!=='es-ES'||!l.attributes.description||!l.attributes.supportUrl||!l.attributes.keywords)throw Error('Missing inherited localization metadata');
 const sets=await pages('appStoreVersionLocalizations/'+LOCAL+'/appScreenshotSets?limit=200');
 if(!sets.some(x=>x.attributes?.screenshotDisplayType==='APP_IPHONE_61'))throw Error('Missing inherited screenshots');
 const detail=(await get('appStoreVersions/'+VERSION+'/appStoreReviewDetail')).data;
 const a=detail?.attributes;
 if(!detail?.id||!a||!['contactFirstName','contactLastName','contactPhone','contactEmail'].every(k=>!!a[k])||a.demoAccountRequired!==false)throw Error('Review contact or demo requirements not confirmed');
 const subs=await pages('apps/'+id+'/reviewSubmissions?limit=200');
 if(subs.some(x=>!['COMPLETE','CANCELED'].includes(x.attributes?.state)))throw Error('A different review submission exists; inspect before proceeding');
 const prev=await linked();
 if(prev&&prev.id!==BUILD)throw Error('Unexpected linked build; no overwrite');
 if(l.attributes.whatsNew!==NEWS)await write('PATCH','appStoreVersionLocalizations/'+LOCAL,{data:{...data('appStoreVersionLocalizations',LOCAL),attributes:{whatsNew:NEWS}}});
 const notes=(a.notes||'').includes(NOTE)?a.notes:((a.notes||'')+'\n\n'+NOTE).trim();
 if(notes.length>3990)throw Error('Existing review notes too long; preserve them');
 if(notes!==a.notes)await write('PATCH','appStoreReviewDetails/'+detail.id,{data:{...data('appStoreReviewDetails',detail.id),attributes:{notes}}});
 if(!prev)await write('PATCH','appStoreVersions/'+VERSION+'/relationships/build',{data:data('builds',BUILD)});
 if((await linked())?.id!==BUILD)throw Error('Build relationship readback mismatch');
 v=await version();
 if(state(v)!=='PREPARE_FOR_SUBMISSION'&&state(v)!=='READY_FOR_REVIEW')throw Error('Expected editable version');
 const loc=(await get('appStoreVersionLocalizations/'+LOCAL)).data;
 if(loc.attributes?.whatsNew!==NEWS)throw Error('Release notes readback mismatch');
 const created=(await write('POST','reviewSubmissions',{data:{type:'reviewSubmissions',attributes:{platform:'IOS'},relationships:{app:{data:data('apps',id)}}}})).data;
 if(!created?.id||created.type!=='reviewSubmissions')throw Error('Review submission not created');
 const sid=created.id;
 const item=(await write('POST','reviewSubmissionItems',{data:{type:'reviewSubmissionItems',relationships:{reviewSubmission:{data:data('reviewSubmissions',sid)},appStoreVersion:{data:data('appStoreVersions',VERSION)}}}})).data;
 if(!item?.id||item.type!=='reviewSubmissionItems')throw Error('Review item not created');
 const items=await pages('reviewSubmissions/'+sid+'/items?include=appStoreVersion&limit=200');
 const exact=one(items,'Unexpected number of review items');
 if(exact.id!==item.id||exact.relationships?.appStoreVersion?.data?.id!==VERSION)throw Error('Review item version mismatch');
 await version();
 if((await linked())?.id!==BUILD)throw Error('Build changed before review');
 await write('PATCH','reviewSubmissions/'+sid,{data:{...data('reviewSubmissions',sid),attributes:{submitted:true}}});
 v=await version();
 const submitted=(await get('reviewSubmissions/'+sid)).data;
 return {version:'1.8',build:'500206',versionState:state(v),submissionState:submitted.attributes?.state,submissionID:sid,releaseType:'MANUAL'};
}
function getWriter(env){
 let key=env.API_PRIVATE.trim().replace(/^["']|["']$/g,'').replace(/\\r\\n/g,'\n').replace(/\\n/g,'\n');
 if(!key.includes('-----BEGIN'))key=Buffer.from(key,'base64').toString('utf8');
 const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
 const now=Math.floor(Date.now()/1000);
 const base=enc({alg:'ES256',kid:env.API_ID,typ:'JWT'})+'.'+enc({iss:env.API_ISSUER,iat:now,exp:now+600,aud:'appstoreconnect-v1'});
 const token=base+'.'+crypto.sign('sha256',Buffer.from(base),{key,dsaEncoding:'ieee-p1363'}).toString('base64url');
 return async(method,route,body)=>{
   const allowed=method==='POST'&&['reviewSubmissions','reviewSubmissionItems'].includes(route)||method==='PATCH'&&(route==='appStoreVersions/'+VERSION+'/relationships/build'||route==='appStoreVersionLocalizations/'+LOCAL||/^appStoreReviewDetails\/[a-f0-9-]+$/i.test(route)||/^reviewSubmissions\/[a-f0-9-]+$/i.test(route));
   if(!allowed)throw Error('Forbidden write; no release path');
   const res=await fetch('https://api.appstoreconnect.apple.com/v1/'+route,{method,redirect:'error',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:JSON.stringify(body),signal:AbortSignal.timeout(30000)});
   if(!res.ok){const e=await res.json().catch(()=>({}));throw Error('Apple '+method+' '+route+' HTTP '+res.status+' '+JSON.stringify((e.errors??[]).map(x=>({code:x.code,title:x.title,detail:x.detail}))).slice(0,800));}
   return res.status===204?{}:res.json();
 };
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
 try{
 const e=process.env;
 if(e.GITHUB_REF_NAME!=='development/ios-1.8-public-20261218'||e.GITHUB_RUN_ATTEMPT!=='1'||e.TIFLO_REVIEW_ONLY_MANUAL!=='1')throw Error('Wrong authorization context');
 const r=await submit(getAPI(e),getWriter(e));console.log(JSON.stringify(r,null,2));
 if(!r.already&&!['WAITING_FOR_REVIEW','IN_REVIEW','PENDING_DEVELOPER_RELEASE','ACCEPTED'].includes(r.versionState)&&!['WAITING_FOR_REVIEW','IN_REVIEW','COMPLETE'].includes(r.submissionState))throw Error('Review request sent, status not yet confirmed; inspect before retrying');
 }catch(e){console.error(e.message);process.exitCode=1;}
}

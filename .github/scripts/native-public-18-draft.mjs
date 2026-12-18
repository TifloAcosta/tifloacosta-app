// Create only the explicitly authorized App Store 1.8 draft. Never attach a build,
// submit for review or release. Read back the manual release setting.
import crypto from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { collectApplePages } from './native-testflight-preflight.mjs';
import { getAPI } from './native-neural-internal-inventory.mjs';

export async function prepareDraft(get,create) {
  const apps=await collectApplePages(get,'apps?filter%5BbundleId%5D=com.tifloacosta.app&limit=200');
  const matches=apps.filter(a=>a.attributes?.bundleId==='com.tifloacosta.app');
  if(matches.length!==1||!matches[0].id)throw Error('Application identity unknown');
  const id=matches[0].id;
  const list=()=>collectApplePages(get,'apps/'+encodeURIComponent(id)+'/appStoreVersions?filter%5Bplatform%5D=IOS&limit=200');
  const versions=await list();
  const target=versions.filter(v=>v.attributes?.platform==='IOS'&&v.attributes?.versionString==='1.8');
  if(target.length>1)throw Error('Duplicate 1.8 records');
  const confirm=v=>{
    if(!v?.id||v.attributes?.platform!=='IOS'||v.attributes?.versionString!=='1.8'||v.attributes?.releaseType!=='MANUAL'||v.attributes?.earliestReleaseDate!=null)
      throw Error('Manual release not confirmed; stop');
    if((v.attributes.appStoreState??v.attributes.appVersionState)!=='PREPARE_FOR_SUBMISSION')throw Error('1.8 is not an editable draft; stop');
    return {id:v.id,version:'1.8',state:'PREPARE_FOR_SUBMISSION',releaseType:'MANUAL'};
  };
  if(target.length===1)return {...confirm(target[0]),created:false};
  const prior=versions.filter(v=>v.attributes?.versionString==='1.7.1'&&v.attributes?.platform==='IOS'&&['READY_FOR_SALE','READY_FOR_DISTRIBUTION'].includes(v.attributes.appStoreState??v.attributes.appVersionState));
  if(prior.length!==1)throw Error('Expected live 1.7.1 not confirmed');
  const allowed=new Set(['READY_FOR_SALE','READY_FOR_DISTRIBUTION','REPLACED_WITH_NEW_VERSION','REMOVED_FROM_SALE','DEVELOPER_REMOVED_FROM_SALE']);
  if(versions.some(v=>!allowed.has(v.attributes?.appStoreState??v.attributes?.appVersionState)))throw Error('Another version is unfinished; stop without changes');
  const a=prior[0].attributes;
  if(typeof a.copyright!=='string'||!a.copyright.trim())throw Error('Prior copyright unavailable');
  const attrs={platform:'IOS',versionString:'1.8',copyright:a.copyright,releaseType:'MANUAL'};
  if(typeof a.usesIdfa==='boolean')attrs.usesIdfa=a.usesIdfa;
  const created=await create({data:{type:'appStoreVersions',attributes:attrs,relationships:{app:{data:{type:'apps',id}}}}});
  confirm(created.data);
  const fresh=(await list()).filter(v=>v.attributes?.versionString==='1.8'&&v.attributes?.platform==='IOS');
  if(fresh.length!==1||fresh[0].id!==created.data.id)throw Error('Draft readback not unique');
  return {...confirm(fresh[0]),created:true};
}

function createOnly(env){
  let key=env.API_PRIVATE.trim().replace(/^["']|["']$/g,'').replace(/\\r\\n/g,'\n').replace(/\\n/g,'\n');
  if(!key.includes('-----BEGIN'))key=Buffer.from(key,'base64').toString('utf8');
  const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
  const now=Math.floor(Date.now()/1000);
  const base=enc({alg:'ES256',kid:env.API_ID,typ:'JWT'})+'.'+enc({iss:env.API_ISSUER,iat:now,exp:now+600,aud:'appstoreconnect-v1'});
  const jwt=base+'.'+crypto.sign('sha256',Buffer.from(base),{key,dsaEncoding:'ieee-p1363'}).toString('base64url');
  return async body=>{
    const a=body?.data?.attributes;
    if(body?.data?.type!=='appStoreVersions'||a?.releaseType!=='MANUAL'||a?.versionString!=='1.8'||a?.platform!=='IOS')throw Error('Forbidden request');
    const res=await fetch('https://api.appstoreconnect.apple.com/v1/appStoreVersions',{method:'POST',redirect:'error',headers:{Authorization:'Bearer '+jwt,'Content-Type':'application/json'},body:JSON.stringify(body),signal:AbortSignal.timeout(30000)});
    if(!res.ok){const e=await res.json().catch(()=>({}));throw Error('Apple HTTP '+res.status+' '+JSON.stringify((e.errors??[]).map(x=>({code:x.code,title:x.title,detail:x.detail}))).slice(0,600));}
    return res.json();
  };
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  try{
    const env=process.env;
    if(env.GITHUB_REF_NAME!=='development/ios-1.8-public-20261218'||env.GITHUB_RUN_ATTEMPT!=='1'||env.TIFLO_SAFE_PUBLIC18_MANUAL_RELEASE_ONLY!=='1')throw Error('Wrong authorization context');
    console.log(JSON.stringify(await prepareDraft(getAPI(env),createOnly(env)),null,2));
  }catch(e){console.error(e.message);process.exitCode=1;}
}

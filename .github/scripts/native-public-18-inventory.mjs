// Read-only numbering and manual-release guard for public 1.8.
import {appendFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {getAPI} from './native-neural-internal-inventory.mjs';
import {collectApplePages} from './native-testflight-preflight.mjs';

export async function plan(api,env,now=Date.now()){
  if(env.GITHUB_RUN_ATTEMPT!=='1'||env.TIFLO_SAFE_PUBLIC18_MANUAL_RELEASE_ONLY!=='1'||env.TIFLO_IOS_MARKETING_VERSION!=='1.8')throw Error('Incorrect authorization context');
  const apps=await collectApplePages(api,'apps?filter%5BbundleId%5D=com.tifloacosta.app&limit=200');
  const matches=apps.filter(a=>a.attributes?.bundleId==='com.tifloacosta.app');
  if(matches.length!==1||!matches[0].id)throw Error('App identity ambiguous');
  const id=encodeURIComponent(matches[0].id);
  const versions=await collectApplePages(api,'apps/'+id+'/appStoreVersions?filter%5Bplatform%5D=IOS&limit=200');
  const drafts=versions.filter(v=>v.attributes?.versionString==='1.8'&&v.attributes?.platform==='IOS');
  if(drafts.length!==1||drafts[0].id!=='b0a07c9d-3978-4195-ba9a-dfa55c8c3677'||drafts[0].attributes.releaseType!=='MANUAL'||drafts[0].attributes.earliestReleaseDate!=null||(drafts[0].attributes.appStoreState??drafts[0].attributes.appVersionState)!=='PREPARE_FOR_SUBMISSION')throw Error('Manual 1.8 draft not confirmed');
  const groups=await collectApplePages(api,'betaGroups?filter%5Bapp%5D='+id+'&limit=200');
  if(groups.some(g=>![true,false].includes(g.attributes?.isInternalGroup)||g.attributes?.hasAccessToAllBuilds===true&&(g.attributes?.isInternalGroup!==true||g.attributes?.name!=='Probadores TifloAcosta')))throw Error('Unapproved automatic beta delivery');
  const trains=await collectApplePages(api,'preReleaseVersions?filter%5Bapp%5D='+id+'&filter%5Bplatform%5D=IOS&limit=200');
  const builds=[];
  for(const t of trains){
    if(!t.id||t.attributes?.platform!=='IOS'||typeof t.attributes?.version!=='string')throw Error('Unknown train');
    for(const b of await collectApplePages(api,'builds?filter%5BpreReleaseVersion%5D='+encodeURIComponent(t.id)+'&limit=200'))
      builds.push({version:t.attributes.version,number:b.attributes?.version,state:b.attributes?.processingState,audience:b.attributes?.buildAudienceType});
  }
  if(builds.some(b=>b.version==='1.8'||!['VALID','FAILED','INVALID'].includes(b.state)))throw Error('Existing 1.8 or pending build; inspect manually');
  if(!builds.some(b=>b.version==='1.7.3'&&b.number==='500205'&&b.state==='VALID'&&b.audience==='INTERNAL_ONLY'))throw Error('Accepted internal beta 500205 not confirmed');
  const raw=await collectApplePages(api,'apps/'+id+'/buildUploads?limit=200');
  const uploads=raw.filter(u=>u.attributes?.platform==='IOS'||!u.attributes?.platform).map(u=>({version:u.attributes?.cfBundleShortVersionString,number:u.attributes?.cfBundleVersion,state:typeof u.attributes?.state==='string'?u.attributes.state:u.attributes?.state?.state,created:u.attributes?.createdDate}));
  if(uploads.some(u=>u.version==='1.8'))throw Error('Prior 1.8 delivery exists');
  for(const u of uploads){
    if(['COMPLETE','FAILED'].includes(u.state))continue;
    if(u.state==='AWAITING_UPLOAD'&&typeof u.version==='string'&&Number.isFinite(Date.parse(u.created))&&now-Date.parse(u.created)>86400000)continue;
    // Reconcile only an older duplicate for a known, completed internal beta,
    // with an unambiguous completed upload and a confirmed valid Build entity.
    const completed=uploads.filter(c=>c.version===u.version&&c.number===u.number&&c.state==='COMPLETE');
    if(u.state==='AWAITING_UPLOAD'&&u.version==='1.7.3'&&['500204','500205'].includes(u.number)&&completed.length===1&&builds.some(b=>b.version===u.version&&b.number===u.number&&b.state==='VALID'&&b.audience==='INTERNAL_ONLY')&&Number.isFinite(Date.parse(u.created))&&Date.parse(completed[0].created)>Date.parse(u.created)&&Date.parse(completed[0].created)-Date.parse(u.created)<=60000)continue;
    throw Error('Unresolved Apple upload; stop');
  }
  const numbers=[...builds,...uploads].map(x=>String(x.number));
  if(!numbers.every(x=>/^[1-9][0-9]*$/.test(x)&&Number.isSafeInteger(Number(x))))throw Error('Unknown build number');
  const next=String(Math.max(...numbers.map(Number))+1);
  if(!Number.isSafeInteger(Number(next))||Number(next)<=500205)throw Error('Invalid new build number');
  if(env.TIFLO_IOS_BUILD_NUMBER&&env.TIFLO_IOS_BUILD_NUMBER!==next)throw Error('The live Apple inventory changed');
  return next;
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  try{const n=await plan(getAPI(process.env),process.env);if(!process.env.GITHUB_ENV)throw Error('Missing workflow environment');appendFileSync(process.env.GITHUB_ENV,'TIFLO_IOS_BUILD_NUMBER='+n+'\n');console.log('Public manual-release build number verified: '+n);}
  catch(e){console.error(e.message);process.exitCode=1;}
}

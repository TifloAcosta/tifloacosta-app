// Read-only inventory for the authorized 1.7.3 internal beta; never uploads or assigns builds.
import crypto from 'node:crypto';
import { appendFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import { collectApplePages } from './native-testflight-preflight.mjs';

export function summarizeInventory(groups, builds, uploads=[], now=Date.now()) {
  const target=groups.filter(g=>g.attributes?.name==='Probadores TifloAcosta' &&
    g.attributes?.isInternalGroup===true);
  const blockers=[];
  if(target.length!==1) blockers.push('El grupo interno autorizado no es único.');
  // Apple automatic build delivery applies to internal groups. The
  // external group's optional field can be null/absent; Xcode INTERNAL_ONLY
  // builds are ineligible for external distribution. Unknown group type or
  // an unknown internal automatic-delivery setting still fails closed.
  const risky=groups.filter(g=>g.id!==target[0]?.id &&
    (g.attributes?.isInternalGroup===true ? g.attributes?.hasAccessToAllBuilds!==false :
     g.attributes?.isInternalGroup!==false || g.attributes?.hasAccessToAllBuilds===true));
  if(target.length===1 && risky.length)
    blockers.push('Otro grupo interno tiene acceso automático o no verificable, o su tipo es desconocido.');
  if(!builds.every(b=>/^[1-9][0-9]*$/.test(String(b.number)) &&
      Number.isSafeInteger(Number(b.number)))) blockers.push('Numeración no verificable.');
  const pending=builds.filter(b=>!['VALID','FAILED','INVALID'].includes(b.state));
  if(pending.length) blockers.push('Existen compilaciones sin procesamiento concluido.');
  const existing173=builds.filter(b=>b.version==='1.7.3');
  // Apple's Build Uploads list can contain a delivery not yet represented by
  // a Build resource. Treat unknown or incomplete upload states as blocking.
  const iosUploads=uploads.filter(u=>u.platform==='IOS'||!u.platform);
  // An old reservation that never completed the actual upload is not a
  // currently processing Build; nevertheless its number remains reserved.
  // Never dismiss a recent, undated, future-dated or target-version reservation.
  const historicalAwaiting=iosUploads.filter(u=>u.state==='AWAITING_UPLOAD' &&
      typeof u.version==='string' && u.version!=='1.7.3' &&
      Number.isFinite(Date.parse(u.createdDate)) && now-Date.parse(u.createdDate)>24*60*60*1000);
  // Apple retained a duplicate 500204 reservation 13 seconds before its
  // completed upload. Reconcile only that exact predecessor and an independently
  // confirmed valid INTERNAL_ONLY build. Never ignore a newer/processing upload.
  const prior=existing173.length===1 && existing173[0].number==='500204' &&
    existing173[0].state==='VALID' && existing173[0].audience==='INTERNAL_ONLY';
  const matching=iosUploads.filter(u=>u.platform==='IOS' && u.version==='1.7.3' && u.number==='500204');
  const reservations=matching.filter(u=>u.state==='AWAITING_UPLOAD');
  const completions=matching.filter(u=>u.state==='COMPLETE');
  const reservedAt=Date.parse(reservations[0]?.createdDate);
  const completedAt=Date.parse(completions[0]?.createdDate);
  const reconciled=prior && matching.length===2 && reservations.length===1 && completions.length===1 &&
    Number.isFinite(reservedAt) && Number.isFinite(completedAt) && completedAt<=now &&
    completedAt>reservedAt && completedAt-reservedAt<=60_000 ? reservations : [];
  const oldSet=new Set([...historicalAwaiting,...reconciled]);
  const pendingUploads=iosUploads.filter(u=>!['COMPLETE','FAILED'].includes(u.state)&&!oldSet.has(u));
  const unknownNumbers=iosUploads.filter(u=>!/^[1-9][0-9]*$/.test(String(u.number)) ||
      !Number.isSafeInteger(Number(u.number)));
  if(pendingUploads.length) blockers.push('Existen envíos de iOS aún no concluidos.');
  if(unknownNumbers.length) blockers.push('Numeración de envíos iOS no verificable.');
  const validNumbers=[...builds,...iosUploads].map(x=>Number(x.number)).filter(Number.isSafeInteger);
  return {
    highestBuild:Math.max(0,...builds.map(b=>Number(b.number)).filter(Number.isSafeInteger)),
    highestSubmittedNumber:Math.max(0,...validNumbers),
    targetGroupConfirmed:target.length===1,
    otherAutomaticGroups:groups.filter(g=>g.id!==target[0]?.id &&
      g.attributes?.hasAccessToAllBuilds===true).map(g=>g.attributes?.name),
    groupInventory:groups.map(g=>({name:g.attributes?.name??null,internal:g.attributes?.isInternalGroup??null,
      automatic:g.attributes?.hasAccessToAllBuilds??null})),
    pending,existing173,pendingUploads,
    existing173Uploads:iosUploads.filter(u=>u.version==='1.7.3'),
    historicalAwaitingCount:historicalAwaiting.length,
    reconciledPredecessorReservations:reconciled.length,
    latestHistoricalAwaitingDate:historicalAwaiting.map(u=>u.createdDate).sort().at(-1)??null,
    blockers
  };
}
export async function inspectInventory(api) {
  const apps=await collectApplePages(api,'apps?filter%5BbundleId%5D=com.tifloacosta.app&limit=200');
  const matches=apps.filter(a=>a.attributes?.bundleId==='com.tifloacosta.app');
  if(matches.length!==1 || !matches[0].id) throw Error('Identidad de aplicación no verificable.');
  const appID=encodeURIComponent(matches[0].id);
  const groups=await collectApplePages(api,'betaGroups?filter%5Bapp%5D='+appID+'&limit=200');
  const trains=await collectApplePages(api,'preReleaseVersions?filter%5Bapp%5D='+appID+'&filter%5Bplatform%5D=IOS&limit=200');
  const seen=new Set(), builds=[];
  for(const train of trains){
    if(!train.id || seen.has(train.id) || train.attributes?.platform!=='IOS' ||
       typeof train.attributes?.version!=='string') throw Error('Versión preliminar no verificable.');
    seen.add(train.id);
    for(const build of await collectApplePages(api,'builds?filter%5BpreReleaseVersion%5D='+encodeURIComponent(train.id)+'&limit=200')){
      const attrs=build.attributes??{};
      builds.push({version:train.attributes.version,number:attrs.version??null,
        state:attrs.processingState??null,audience:attrs.buildAudienceType??null});
    }
  }
  const uploaded=await collectApplePages(api,'apps/'+appID+'/buildUploads?limit=200');
  const uploads=uploaded.map(u=>({version:u.attributes?.cfBundleShortVersionString??null,
      number:u.attributes?.cfBundleVersion??null,platform:u.attributes?.platform??null,
      state:typeof u.attributes?.state==='string'?u.attributes.state:u.attributes?.state?.state??null,
      createdDate:u.attributes?.createdDate??null}));
  return summarizeInventory(groups,builds,uploads);
}
// The new dedicated workflow's run counter is unrelated to older builds.
// Derive a fresh number from the complete live Apple inventory instead.
export function planInternalBuild(inventory,env) {
  if(env.GITHUB_RUN_ATTEMPT!=='1')throw Error('No reintentar el mismo envío; consultar Apple primero.');
  if(inventory?.targetGroupConfirmed!==true||inventory.blockers?.length!==0||
     inventory.pending?.length!==0||inventory.pendingUploads?.length!==0||
     !Number.isSafeInteger(inventory.highestSubmittedNumber)||inventory.highestSubmittedNumber<0)
    throw Error('Inventario Apple incompleto o bloqueado.');
  // This authorization covers precisely the successor to the already delivered
  // internal-only 500204, not a first release or a retry of an unexpected upload.
  const previousNumber=500204;
  const previous=inventory.existing173?.[0];
  if(inventory.existing173?.length!==1 || previous.version!=='1.7.3' ||
     previous.number!==String(previousNumber) || previous.state!=='VALID' ||
     previous.audience!=='INTERNAL_ONLY' ||
     inventory.highestSubmittedNumber<previousNumber ||
     !Array.isArray(inventory.existing173Uploads) ||
     inventory.existing173Uploads.some(u=>Number(u.number)>previousNumber))
    throw Error('La beta interna previa 500204 no es única, válida o verificable, o existe otro envío de 1.7.3.');
  const planned=String(Math.max(inventory.highestSubmittedNumber,previousNumber)+1);
  if(!Number.isSafeInteger(Number(planned)))throw Error('Número fuera de rango.');
  if(env.TIFLO_IOS_BUILD_NUMBER!==undefined&&env.TIFLO_IOS_BUILD_NUMBER!==planned)
    throw Error('La compilación preparada ya no coincide con el inventario reciente.');
  return planned;
}
export function getAPI(env){
  for(const key of ['API_ID','API_ISSUER','API_PRIVATE'])
    if(!env[key]) throw Error('Falta configuración protegida: '+key);
  let privateKey=env.API_PRIVATE.trim().replace(/^["']|["']$/g,'').replace(/\\r\\n/g,'\n').replace(/\\n/g,'\n');
  if(!privateKey.includes('-----BEGIN')) privateKey=Buffer.from(privateKey,'base64').toString('utf8');
  if(!privateKey.includes('-----BEGIN PRIVATE KEY-----')) throw Error('Clave Apple inválida');
  const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
  const now=Math.floor(Date.now()/1000);
  const base=enc({alg:'ES256',kid:env.API_ID,typ:'JWT'})+'.'+enc({iss:env.API_ISSUER,iat:now,exp:now+600,aud:'appstoreconnect-v1'});
  const token=base+'.'+crypto.sign('sha256',Buffer.from(base),{key:privateKey,dsaEncoding:'ieee-p1363'}).toString('base64url');
  return async route=>{
    const url=new URL(route,'https://api.appstoreconnect.apple.com/v1/');
    if(url.origin!=='https://api.appstoreconnect.apple.com'||!url.pathname.startsWith('/v1/')||
       url.username||url.password||url.hash) throw Error('Ruta Apple no permitida.');
    const res=await fetch(url,{method:'GET',redirect:'error',headers:{Authorization:'Bearer '+token},signal:AbortSignal.timeout(30000)});
    if(!res.ok) throw Error('Apple API HTTP '+res.status);
    return res.json();
  };
}
if(process.argv[1] && import.meta.url===pathToFileURL(process.argv[1]).href){
  try{
    const result=await inspectInventory(getAPI(process.env));
    const output=JSON.stringify(result,null,2);
    console.log(output);
    if(process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY,'## Inventario TestFlight (solo lectura)\n'+output+'\n');
    if(result.blockers.length) process.exitCode=1;
    if(process.argv[2]==='--plan'){
      if(process.env.TIFLO_IOS_MARKETING_VERSION!=='1.7.3'||!process.env.GITHUB_ENV)
        throw Error('Falta el entorno protegido de la beta 1.7.3.');
      const number=planInternalBuild(result,process.env);
      appendFileSync(process.env.GITHUB_ENV,'TIFLO_IOS_BUILD_NUMBER='+number+'\n');
      console.log('Número interno calculado y verificado: '+number);
    }else if(process.argv.length!==2)throw Error('Modo de inventario no reconocido.');
  }catch(err){console.error(err.message);process.exitCode=1;}
}

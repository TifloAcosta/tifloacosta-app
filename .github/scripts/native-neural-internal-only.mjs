import { collectApplePages } from './native-testflight-preflight.mjs';

// Apple documents BuildAudienceType INTERNAL_ONLY, distinct from APP_STORE_ELIGIBLE.
// Deliberately separate until the authorized 1.7.3 archive upload workflow uses it.
export function assertInternalAudience(build) {
  if (build?.attributes?.buildAudienceType !== 'INTERNAL_ONLY')
    throw Error('Apple no confirma audiencia INTERNAL_ONLY; no vincular ni declarar disponible.');
}
export function assertExclusiveGroup(groups, approvedID) {
  if (!Array.isArray(groups) || !approvedID || groups.some(g => g?.id !== approvedID))
    throw Error('La compilación tiene un grupo no autorizado o no verificable.');
  return groups.length === 1;
}
export function internalOnlyExportOptions({appProfile,extensionProfile,destination}) {
  if (!['export','upload'].includes(destination) || !appProfile || !extensionProfile)
    throw Error('Falta configuración de exportación interna.');
  return {
    method:'app-store-connect',destination,signingStyle:'manual',
    signingCertificate:'Apple Distribution',teamID:'3A8G8A62YZ',
    provisioningProfiles:{'com.tifloacosta.app':appProfile,'com.tifloacosta.app.ShareExtension':extensionProfile},
    testFlightInternalTestingOnly:true,manageAppVersionAndBuildNumber:false
  };
}

// Verify the accepted build using the exact new number and upload start.
// Read-only: automatic delivery is configured on the sole approved internal
// group; pending linkage must be checked again, never assumed or widened.
export async function inspectInternalOnlyBuild(api,{targetBuild,uploadStartedAt}) {
  if(typeof targetBuild!=='string'||!/^[1-9][0-9]*$/.test(targetBuild)||
     !Number.isSafeInteger(Number(targetBuild))||!Number.isFinite(Date.parse(uploadStartedAt)))
    throw Error('Identidad del envío no verificable.');
  const apps=await collectApplePages(api,'apps?filter%5BbundleId%5D=com.tifloacosta.app&limit=200');
  const matches=apps.filter(a=>a.attributes?.bundleId==='com.tifloacosta.app');
  if(matches.length!==1||!matches[0].id)throw Error('Aplicación no verificable.');
  const appID=encodeURIComponent(matches[0].id);
  const groups=await collectApplePages(api,'betaGroups?filter%5Bapp%5D='+appID+'&limit=200');
  const approved=groups.filter(g=>g.attributes?.isInternalGroup===true&&g.attributes?.name==='Probadores TifloAcosta');
  if(approved.length!==1||!approved[0].id)throw Error('Grupo interno no verificable.');
  for(const g of groups){
    if(!g.id||![true,false].includes(g.attributes?.isInternalGroup)||
      g.id!==approved[0].id&&(g.attributes?.isInternalGroup===true&&g.attributes?.hasAccessToAllBuilds!==false||
        g.attributes?.hasAccessToAllBuilds===true))
      throw Error('Otro grupo no verificable o con acceso automático.');
  }
  const trains=await collectApplePages(api,'preReleaseVersions?filter%5Bapp%5D='+appID+'&filter%5Bplatform%5D=IOS&limit=200');
  const target=trains.filter(t=>t.attributes?.version==='1.7.3'&&t.attributes?.platform==='IOS');
  if(target.length>1)throw Error('Versión 1.7.3 ambigua.');
  if(!target.length)return {ready:false,reason:'Versión aún no registrada'};
  if(!target[0].id)throw Error('Versión sin identificador.');
  const builds=await collectApplePages(api,'builds?filter%5BpreReleaseVersion%5D='+encodeURIComponent(target[0].id)+'&limit=200');
  const found=builds.filter(b=>b.attributes?.version===targetBuild);
  if(found.length>1)throw Error('Número 1.7.3 duplicado.');
  if(!found.length)return {ready:false,reason:'Apple todavía no ha registrado la compilación'};
  const build=found[0], attr=build.attributes;
  if(!build.id||!Number.isFinite(Date.parse(attr.uploadedDate))||
      Date.parse(attr.uploadedDate)<Date.parse(uploadStartedAt))
    throw Error('La compilación no corresponde al envío autorizado.');
  if(['FAILED','INVALID'].includes(attr.processingState))throw Error('Apple rechazó el procesamiento.');
  if(attr.processingState!=='VALID')return {ready:false,reason:'Procesamiento pendiente'};
  assertInternalAudience(build);
  const linked=[];
  for(const group of groups){
    const members=await collectApplePages(api,'betaGroups/'+encodeURIComponent(group.id)+'/builds?limit=200');
    if(members.some(b=>b.id===build.id))linked.push(group);
  }
  if(!assertExclusiveGroup(linked,approved[0].id))return {ready:false,reason:'Vinculación interna aún no confirmada'};
  const detail=await api('builds/'+encodeURIComponent(build.id)+'?include=buildBetaDetail');
  if(detail.data?.id!==build.id)throw Error('Detalle de compilación no verificable.');
  assertInternalAudience(detail.data);
  const betaID=detail.data?.relationships?.buildBetaDetail?.data?.id;
  const beta=detail.included?.find(x=>x.type==='buildBetaDetails'&&x.id===betaID);
  const state=beta?.attributes?.internalBuildState;
  if(!['READY_FOR_BETA_TESTING','IN_BETA_TESTING'].includes(state))
    return {ready:false,reason:'Prueba interna todavía no disponible'};
  return {ready:true,version:'1.7.3',build:targetBuild,group:'Probadores TifloAcosta',audience:'INTERNAL_ONLY',internalState:state};
}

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

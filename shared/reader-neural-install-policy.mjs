// Block 4 reference policy only. No network, native installer, or runtime integration.
// approvals MUST be bundled, reviewed application data, never a remote catalog.
// No voice has completed all gates; keep production approvals empty.
export const bundledInstallApprovals = Object.freeze(Object.create(null));
export function installationGate(voiceId, approvals, device, freeBytes) {
  if (typeof voiceId !== "string" || !approvals || !Object.prototype.hasOwnProperty.call(approvals, voiceId)) return {allowed:false, reason:"not-approved"};
  const a=approvals[voiceId];
  if (!a || a.distributionApproved!==true || a.localRuntimeValidated!==true || a.generalReadingApproved!==true || a.licenseApproved!==true || a.offline!==true || a.additionalCost!==false) return {allowed:false,reason:"approval-incomplete"};
  if (!device || !["ios","android"].includes(device.platform) || !Array.isArray(a.platforms) || !a.platforms.includes(device.platform) || device.runtimeCompatible!==true) return {allowed:false,reason:"device-not-validated"};
  if (!Array.isArray(a.artifacts) || !a.artifacts.length) return {allowed:false,reason:"missing-artifacts"};
  const names=new Set();let bytes=0;
  for (const f of a.artifacts) {
    if (!f || typeof f.name!=="string" || !/^[a-zA-Z0-9][a-zA-Z0-9_-]{0,127}\.(onnx|ort|bin|json|txt|npy)$/.test(f.name) || names.has(f.name.toLowerCase()) || !/^[a-f0-9]{64}$/.test(f.sha256||"") || !Number.isSafeInteger(f.bytes) || f.bytes<=0 || f.kind!=="model-data" || f.licenseApproved!==true) return {allowed:false,reason:"invalid-artifact"};
    // Strict lexical checks on a reviewed pin; native transport must also enforce
    // canonical URL parsing, identity and redirect policy before any transfer.
    if(typeof f.url!=="string" || !/^https:\/\/[a-z0-9]+(?:[.-][a-z0-9]+)+\/[A-Za-z0-9_/-]+(?:\.[A-Za-z0-9_-]+)*$/.test(f.url) || f.immutablePin!==true || f.url.includes("//",8)) return {allowed:false,reason:"invalid-source"};
    names.add(f.name.toLowerCase());bytes+=f.bytes;if(!Number.isSafeInteger(bytes))return {allowed:false,reason:"invalid-size"};
  }
  if(!Number.isSafeInteger(freeBytes)||freeBytes<bytes)return {allowed:false,reason:"insufficient-space",requiredBytes:bytes};
  return {allowed:true,requiredBytes:bytes};
}

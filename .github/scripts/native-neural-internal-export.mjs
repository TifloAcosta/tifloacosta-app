// Generate Xcode export options using the existing protected profile names.
import { internalOnlyExportOptions } from './native-neural-internal-only.mjs';
const destination=process.argv[2];
if(process.env.TIFLO_IOS_MARKETING_VERSION!=='1.7.3'||
   process.env.TIFLO_SIGNING_EXISTING_ONLY!=='1')throw Error('Exportación interna 1.7.3 no preparada.');
console.log(JSON.stringify(internalOnlyExportOptions({
  appProfile:process.env.IOS_PROFILE_APP_NAME,
  extensionProfile:process.env.IOS_PROFILE_EXTENSION_NAME,
  destination
})));

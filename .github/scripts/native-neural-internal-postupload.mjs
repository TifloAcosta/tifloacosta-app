// Read-only verification after Xcode's authorized TestFlight Internal Only upload.
import { getAPI } from './native-neural-internal-inventory.mjs';
import { inspectInternalOnlyBuild } from './native-neural-internal-only.mjs';
const number=process.env.TIFLO_IOS_BUILD_NUMBER;
const started=process.env.UPLOAD_STARTED_AT;
if(process.env.TIFLO_IOS_MARKETING_VERSION!=='1.7.3'||!number||!started)
  throw Error('Falta la identidad exacta de la compilación autorizada.');
for(let i=0;i<20;i++){
  const result=await inspectInternalOnlyBuild(getAPI(process.env),{targetBuild:number,uploadStartedAt:started});
  console.log(JSON.stringify(result));
  if(result.ready)process.exit(0);
  if(i<19)await new Promise(r=>setTimeout(r,30000));
}
throw Error('Apple no confirmó disponibilidad; comprobar el envío existente, no repetir la subida.');

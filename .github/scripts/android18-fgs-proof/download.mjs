// Download the already serving official candidate from the authorized Google
// Play Generated APKs API. No Play edit, build or upload is performed.
import { writeFile, mkdir } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { createGoogleAccessToken } from '../../../mobile/scripts/google-play-release.mjs';
const credentials = JSON.parse(process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON || 'null');
if (!credentials) throw Error('Google Play service account missing');
const token = await createGoogleAccessToken(credentials);
const base = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/com.tifloacosta.app/generatedApks/26';
const get = async (url, accept = 'application/json') => {
  const response = await fetch(url,{headers:{Authorization:'Bearer '+token,Accept:accept}});
  if (!response.ok) throw Error('Generated APK request failed: HTTP '+response.status);
  return response;
};
const list = await (await get(base)).json();
const options = (list.generatedApks || []).filter(x=>x.generatedUniversalApk?.downloadId);
if (options.length!==1) throw Error('Expected exactly one Play-signed universal APK for code 26');
const entry = options[0];
const response = await get(base+'/downloads/'+encodeURIComponent(entry.generatedUniversalApk.downloadId)+':download?alt=media','application/octet-stream');
const data = Buffer.from(await response.arrayBuffer());
if(data.length<1024 || data.toString('ascii',0,2)!=='PK') throw Error('Not an APK');
const folder=process.env.RUNNER_TEMP+'/fgs26-package';
await mkdir(folder,{recursive:true});
await writeFile(folder+'/play26.apk',data,{mode:0o600});
console.log('Official Play code 26 APK SHA-256: '+createHash('sha256').update(data).digest('hex'));

import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {parseVersion,createManifest} from './create-update.mjs';
export function verifyRelease(repository,versionText,bytes,manifest){
 const expected=createManifest(repository,parseVersion(versionText),bytes,manifest.notes||'');
 for(const field of ['applicationId','versionCode','versionName','apkUrl','size','sha256']){
  if(manifest[field]!==expected[field])throw new Error('Staged release mismatch: '+field);
 }
 return expected;
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 const repository=process.argv[2];
 const folder='release-assets/current';
 const manifest=JSON.parse(fs.readFileSync(folder+'/update.json','utf8'));
 const info=verifyRelease(repository,fs.readFileSync('version.properties','utf8'),fs.readFileSync(folder+'/kotoba.apk'),manifest);
 const sums=fs.readFileSync(folder+'/SHA256SUMS','utf8').trim();
 if(sums!==info.sha256+'  kotoba.apk')throw new Error('Checksum file mismatch');
 console.log('Verified Kotoba '+info.versionName+' package, repository, version, size and SHA-256.');
}

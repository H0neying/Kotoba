import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {fileURLToPath} from 'node:url';
export function parseVersion(text){
 const values=Object.fromEntries(text.split(/\r?\n/).filter(l=>l.includes('=')).map(l=>{const i=l.indexOf('=');return [l.slice(0,i).trim(),l.slice(i+1).trim()];}));
 if(!/^[1-9]\d*$/.test(values.versionCode)||!/^\d+\.\d+\.\d+$/.test(values.versionName))throw new Error('Invalid version.properties');
 return {versionCode:Number(values.versionCode),versionName:values.versionName};
}
export function createManifest(repository,version,bytes,notes=''){
 if(!/^[A-Za-z0-9][A-Za-z0-9-]{0,38}\/[A-Za-z0-9_.-]{1,100}$/.test(repository))throw new Error('Invalid repository');
 if(bytes.length<1||bytes.length>100*1024*1024)throw new Error('Invalid APK size');
 return {...version,applicationId:'app.kotobapath.offline.debug',apkUrl:`https://github.com/${repository}/releases/download/v${version.versionName}/kotoba.apk`,size:bytes.length,sha256:crypto.createHash('sha256').update(bytes).digest('hex'),notes:notes.slice(0,2000)};
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 const [repository,apkPath,output='dist']=process.argv.slice(2);
 if(!repository||!apkPath)throw new Error('Usage: node scripts/create-update.mjs OWNER/REPO APK [OUTPUT]');
 const version=parseVersion(fs.readFileSync('version.properties','utf8'));
 const bytes=fs.readFileSync(apkPath),notes=fs.readFileSync('release-notes.txt','utf8');
 const manifest=createManifest(repository,version,bytes,notes);
 fs.mkdirSync(output,{recursive:true});fs.writeFileSync(path.join(output,'kotoba.apk'),bytes);
 fs.writeFileSync(path.join(output,'update.json'),JSON.stringify(manifest,null,2)+'\n');
 fs.writeFileSync(path.join(output,'SHA256SUMS'),manifest.sha256+'  kotoba.apk\n');
 console.log(`Prepared v${version.versionName}: ${bytes.length} bytes. Signing keys are not included.`);
}

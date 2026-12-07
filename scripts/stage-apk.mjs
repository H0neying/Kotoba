import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {fileURLToPath} from 'node:url';
export const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
export function splitApk(bytes,partSize=3*1024*1024){
 if(bytes.length<1||bytes.length>256*1024*1024||partSize<1)throw Error('Invalid APK');
 const parts=[];for(let offset=0;offset<bytes.length;offset+=partSize){const data=bytes.subarray(offset,offset+partSize);parts.push({name:'kotoba.apk.part'+String(parts.length).padStart(3,'0'),size:data.length,sha256:sha(data),data});}
 return parts;
}
export function assemble(folder,manifest){
 const spec=JSON.parse(fs.readFileSync(path.join(folder,'parts.json'),'utf8'));
 if(!Array.isArray(spec.parts)||spec.parts.length<1||spec.parts.length>256)throw Error('Invalid APK parts list');
 const buffers=spec.parts.map((part,i)=>{
  if(part.name!=='kotoba.apk.part'+String(i).padStart(3,'0'))throw Error('Unexpected APK part name');
  const data=fs.readFileSync(path.join(folder,part.name));if(data.length!==part.size||sha(data)!==part.sha256)throw Error('APK part checksum mismatch');return data;
 });
 if(buffers.reduce((n,b)=>n+b.length,0)!==manifest.size)throw Error('APK parts size mismatch');
 const apk=Buffer.concat(buffers);if(sha(apk)!==manifest.sha256)throw Error('Assembled APK checksum mismatch');
 fs.writeFileSync(path.join(folder,'kotoba.apk'),apk);return apk;
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 const [mode,folder='release-assets/current']=process.argv.slice(2);
 const manifest=JSON.parse(fs.readFileSync(path.join(folder,'update.json'),'utf8'));
 if(mode==='split'){
  const bytes=fs.readFileSync(path.join(folder,'kotoba.apk'));if(sha(bytes)!==manifest.sha256||bytes.length!==manifest.size)throw Error('APK mismatch');
  const parts=splitApk(bytes);for(const part of parts)fs.writeFileSync(path.join(folder,part.name),part.data);
  fs.writeFileSync(path.join(folder,'parts.json'),JSON.stringify({parts:parts.map(({data,...meta})=>meta)},null,2)+'\n');
  console.log('Staged '+parts.length+' integrity-checked parts. Users download one signed APK.');
 }else if(mode==='assemble'){assemble(folder,manifest);console.log('Verified and assembled the signed APK.');}
 else throw Error('Usage: node scripts/stage-apk.mjs split|assemble [folder]');
}

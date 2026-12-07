// Android packaging approach informed by manig235/ETLAssistant (Apache-2.0).
// Download only pinned official OpenAI artifacts, not another application's executable.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {execFileSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
export const version='rust-v0.170.0';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const pins=[
 {archive:'server.tar.gz',asset:'codex-app-server-aarch64-unknown-linux-musl.tar.gz',
 sha:'d2dd01b0d05aad2ef259fa56f8089fcf4e1f0f917fc310b79808d7d544833cc5',
 raw:'5dae3171196817103e65debf4f0696886dfa6e54fe3be197a191403ca3c0eaf2',file:'codex-app-server-aarch64-unknown-linux-musl',library:'libcodex.so'},
 {archive:'host.tar.gz',asset:'codex-code-mode-host-aarch64-unknown-linux-musl.tar.gz',
 sha:'8ae871c5d494aa5842fff37adbbac9ca586b0c8af40d80d90feb8d1e10f86a59',
 raw:'3c0e282eab51c572b4494f94cf20a7ddbaebcacf82408d36438eaa7f62891042',file:'codex-code-mode-host-aarch64-unknown-linux-musl',library:'libcodex-modehost.so'}
];
export const hash=b=>crypto.createHash('sha256').update(b).digest('hex');
export function patchServer(original){
 if(hash(original)!==pins[0].raw)throw Error('Unrecognized upstream app-server');
 const bytes=Buffer.from(original),from=Buffer.from('codex-code-mode-host'),to=Buffer.from('libcodex-modehost.so');
 if(from.length!==to.length)throw Error('Non size-preserving patch');
 if(bytes.readUInt32LE(0)!==0x464c457f||bytes[4]!==2||bytes[5]!==1||bytes.readUInt16LE(18)!==183)throw Error('Expected arm64 ELF');
 const offsets=[]; for(let at=bytes.indexOf(from);at!==-1;at=bytes.indexOf(from,at+from.length))offsets.push(at);
 if(JSON.stringify(offsets)!=='[177120908,179847030]')throw Error('Helper path offsets changed');
 const base=Number(bytes.readBigUInt64LE(40)),size=bytes.readUInt16LE(58),count=bytes.readUInt16LE(60);
 for(const at of offsets){
   let readOnly=false;
   for(let i=0;i<count;i++){const p=base+i*size,flags=Number(bytes.readBigUInt64LE(p+8)),start=Number(bytes.readBigUInt64LE(p+24)),length=Number(bytes.readBigUInt64LE(p+32));
     if(at>=start&&at+from.length<=start+length&&(flags&2)!==0&&(flags&5)===0)readOnly=true;
   }
   if(!readOnly)throw Error('Helper path is not in read-only non-executable data'); to.copy(bytes,at);
 }
 return bytes;
}
export async function prepare(cache){
 fs.mkdirSync(cache,{recursive:true});const target=path.join(root,'app/src/main/jniLibs/arm64-v8a');fs.mkdirSync(target,{recursive:true});
 const receipt={version,target:'aarch64-unknown-linux-musl',patch:'two size-preserving helper basenames in read-only data',artifacts:[]};
 for(const pin of pins){
   const archive=path.join(cache,pin.archive);
   if(!fs.existsSync(archive)){
     const url=`https://github.com/openai/codex/releases/download/${version}/${pin.asset}`;
     const response=await fetch(url);if(!response.ok)throw Error('Official runtime download failed: '+response.status);
     const bytes=Buffer.from(await response.arrayBuffer());if(hash(bytes)!==pin.sha)throw Error('Archive checksum mismatch');
     fs.writeFileSync(archive,bytes);
   }
   if(hash(fs.readFileSync(archive))!==pin.sha)throw Error('Cached archive checksum mismatch: '+pin.archive);
   execFileSync('tar',['-xzf',archive,'-C',cache]);const original=fs.readFileSync(path.join(cache,pin.file));
   if(hash(original)!==pin.raw)throw Error('Upstream ELF checksum mismatch');
   const bytes=pin.library==='libcodex.so'?patchServer(original):original;
   fs.writeFileSync(path.join(target,pin.library),bytes,{mode:0o755});
   receipt.artifacts.push({asset:pin.asset,archiveSha256:pin.sha,upstreamSha256:pin.raw,packagedSha256:hash(bytes),bytes:bytes.length});
 }
 fs.writeFileSync(path.join(target,'receipt.json'),JSON.stringify(receipt,null,2)+'\n');
 console.log('Verified and prepared official Codex '+version+' for Android arm64.');
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url))await prepare(path.resolve(process.argv[2]||path.join(root,'../.tools/codex-0.170.0')));

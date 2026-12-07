import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {splitApk,assemble,sha} from '../scripts/stage-apk.mjs';
test('Signed APK reassembly verifies order, every part and the final release hash',()=>{
 const folder=fs.mkdtempSync(path.join(os.tmpdir(),'kotoba-apk-parts-'));
 try{
  const bytes=Buffer.from('signed-APK-fixture-unchanged'),parts=splitApk(bytes,7),manifest={size:bytes.length,sha256:sha(bytes)};
  const spec={parts:parts.map(({data,...info})=>info)};
  for(const part of parts)fs.writeFileSync(path.join(folder,part.name),part.data);
  const write=()=>fs.writeFileSync(path.join(folder,'parts.json'),JSON.stringify(spec));write();
  assert.deepEqual(assemble(folder,manifest),bytes);
  fs.writeFileSync(path.join(folder,parts[1].name),'tampered');assert.throws(()=>assemble(folder,manifest));
  fs.writeFileSync(path.join(folder,parts[1].name),parts[1].data);
  assert.throws(()=>assemble(folder,{...manifest,sha256:'0'.repeat(64)}));
  spec.parts[0].name='../outside';write();assert.throws(()=>assemble(folder,manifest));
 }finally{fs.rmSync(folder,{recursive:true,force:true});}
});

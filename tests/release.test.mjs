import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import {parseVersion,createManifest} from '../scripts/create-update.mjs';
import {verifyRelease} from '../scripts/verify-release.mjs';
test('Release metadata uses the existing package, exact APK hash and matching version URL',()=>{
 const bytes=Buffer.from('test-artifact'),version=parseVersion('versionCode=2\nversionName=1.1.0\n');
 const manifest=createManifest('owner/kotoba',version,bytes,'notes');
 assert.equal(manifest.applicationId,'app.kotobapath.offline.debug');assert.equal(manifest.versionCode,2);assert.equal(manifest.size,bytes.length);assert.equal(manifest.sha256,crypto.createHash('sha256').update(bytes).digest('hex'));assert.equal(manifest.apkUrl,'https://github.com/owner/kotoba/releases/download/v1.1.0/kotoba.apk');
 assert.throws(()=>parseVersion('versionCode=0\nversionName=1.1.0'));assert.throws(()=>createManifest('../evil',version,bytes));assert.throws(()=>createManifest('owner/repo',version,Buffer.alloc(0)));
});
test('Publication rejects APK tampering, a different repository and mismatched version metadata',()=>{
 const bytes=Buffer.from('signed-apk-fixture'),versionText='versionCode=3\nversionName=1.1.1\n';
 const manifest=createManifest('H0neying/Kotoba',parseVersion(versionText),bytes);
 assert.equal(verifyRelease('H0neying/Kotoba',versionText,bytes,manifest).versionCode,3);
 assert.throws(()=>verifyRelease('H0neying/Kotoba',versionText,Buffer.from('tampered'),manifest));
 assert.throws(()=>verifyRelease('H0neying/Other',versionText,bytes,manifest));
 assert.throws(()=>verifyRelease('H0neying/Kotoba','versionCode=4\nversionName=1.1.2',bytes,manifest));
});

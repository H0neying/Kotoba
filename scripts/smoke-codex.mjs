// Credential-free smoke check against the pinned official Windows app-server.
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import readline from 'node:readline';
const binary=path.resolve(process.argv[2]||'');
const home=fs.mkdtempSync(path.join(os.tmpdir(),'kotoba-codex-smoke-'));
const workspace=path.join(home,'workspace');fs.mkdirSync(workspace);
// Reuse exactly the shipped config, without Android APIs or any host account files.
const source=fs.readFileSync(new URL('../app/src/main/java/app/kotobapath/offline/CodexRuntime.java',import.meta.url),'utf8');
// Config is also supplied as overrides, so the smoke is independent of Java string evaluation.
const settings={cli_auth_credentials_store:'ephemeral',approval_policy:'never',sandbox_mode:'read-only',web_search:'disabled',
 'features.shell_tool':false,'features.unified_exec':false,'features.apply_patch_freeform':false,'features.view_image':false,
 'features.browser_use':false,'features.computer_use':false,'features.apps':false,'features.connectors':false,'features.plugins':false,
 'features.memories':false,'features.memory_tool':false,'features.multi_agent':false,'features.collab':false,'features.js_repl':false,
 'features.workspace_dependencies':false,'features.skill_search':false,'features.hooks':false,'features.codex_hooks':false};
assert(source.includes('stdio://'));
const args=Object.entries(settings).flatMap(([k,v])=>['-c',k+'='+JSON.stringify(v)]);
const env={SystemRoot:process.env.SystemRoot,TEMP:home,TMP:home,USERPROFILE:home,HOME:home,CODEX_HOME:home,PATH:path.dirname(binary),NO_COLOR:'1'};
const proc=spawn(binary,args,{cwd:workspace,env,stdio:['pipe','pipe','pipe'],windowsHide:true});
const pending=new Map();let seq=0,stderrBytes=0;
proc.stderr.on('data',b=>{stderrBytes+=b.length;}); // Never print process output or OAuth URLs.
readline.createInterface({input:proc.stdout}).on('line',line=>{try{const m=JSON.parse(line);if(m.id&&pending.has(m.id)){pending.get(m.id)(m);pending.delete(m.id);}}catch{}});
const request=async(method,params)=>{
 const id=++seq;let timer;
 try{return await Promise.race([new Promise(resolve=>{pending.set(id,resolve);proc.stdin.write(JSON.stringify({id,method,params})+'\n');}),
 new Promise((_,reject)=>{timer=setTimeout(()=>reject(Error('Timed out: '+method)),45000);})]);}finally{clearTimeout(timer);pending.delete(id);}
};
try{
 const init=await request('initialize',{clientInfo:{name:'kotoba_android',title:'Kotoba',version:'1.4.0'},capabilities:{experimentalApi:true}});
 assert(init.result,'initialize failed');proc.stdin.write('{"method":"initialized"}\n');
 const account=await request('account/read',{refreshToken:false});assert.equal(account.result.account,null);
 const login=await request('account/login/start',{type:'chatgpt'});assert(login.result,'managed login start failed');
 const url=new URL(login.result.authUrl);assert.equal(url.hostname,'auth.openai.com');assert.equal(url.searchParams.get('code_challenge_method'),'S256');assert(url.searchParams.get('state'));
 assert(url.searchParams.get('redirect_uri').includes('/auth/callback'));
 const cancel=await request('account/login/cancel',{loginId:login.result.loginId});assert(cancel.result);
 const thread=await request('thread/start',{cwd:workspace,approvalPolicy:'never',sandbox:'read-only',ephemeral:true,baseInstructions:'Japanese tutor. No tools.',developerInstructions:'Return Japanese only.'});
 assert(thread.result?.thread?.id,'ephemeral thread/start failed');
 console.log('PASS: initialize, empty isolated account, managed PKCE login URL, cancel, ephemeral read-only tutor thread. No user credentials used.');
 console.log('Process diagnostics discarded: '+stderrBytes+' bytes.');
}finally{
 proc.kill();await new Promise(resolve=>{if(proc.exitCode!==null)resolve();else{proc.once('exit',resolve);setTimeout(resolve,3000).unref();}});
 fs.rmSync(home,{recursive:true,force:true,maxRetries:3,retryDelay:250});
}

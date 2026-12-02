import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {NativeStore} from '../app/src/main/assets/native-store.js';
import {freshState,validateState} from '../app/src/main/assets/core.js';
const curriculum=JSON.parse(fs.readFileSync('app/src/main/assets/curriculum.json'));
const kanji=JSON.parse(fs.readFileSync('app/src/main/assets/kanji.json'));
const validate=x=>validateState(x,new Set(curriculum.lessons.map(l=>l.id)),new Set(kanji.characters));
function fixture(){
  let persisted=null,fail=false;
  const bridge={
    loadProgress:()=>JSON.stringify({ok:true,state:persisted}),
    saveProgress:text=>{if(fail)return JSON.stringify({ok:false,error:'Disk full'});persisted=JSON.parse(text);return '{"ok":true}';},
    resetProgress:text=>{persisted=JSON.parse(text);return '{"ok":true}';}
  };
  return {bridge,get:()=>persisted,fail:()=>fail=true};
}
test('Native adapter commits before reporting success and reloads through the bridge',async()=>{
  const f=fixture(),store=new NativeStore({bridge:f.bridge,validate});
  assert.equal(await store.load(),null);
  const state=freshState();state.xp=180;state.kanji={'𠮟':2};store.save(state);
  state.xp=999;assert.equal(f.get().xp,180);
  const next=new NativeStore({bridge:f.bridge,validate});
  assert.equal((await next.load()).xp,180);assert.equal(next.current.kanji['𠮟'],2);
});
test('Native write failures retain the last committed state and remain visible',async()=>{
  const f=fixture(),statuses=[],store=new NativeStore({bridge:f.bridge,validate,onStatus:s=>statuses.push(s)});
  store.save({...freshState(),xp:30});f.fail();
  assert.throws(()=>store.save({...freshState(),xp:60}),/Disk full/);
  assert.equal(f.get().xp,30);assert.equal(store.current.xp,30);assert.equal(statuses.at(-1),'storage-error');
});
test('Missing native storage or corrupt data never silently resets progress',async()=>{
  await assert.rejects(new NativeStore({bridge:null,validate}).load(),/Android/);
  await assert.rejects(new NativeStore({bridge:{loadProgress:()=>'{bad'},validate}).load());
  await assert.rejects(new NativeStore({bridge:{loadProgress:()=>'{"ok":true,"state":{"schema":9}}'},validate}).load());
});
test('Import validation strips unknown fields before writing to native storage',()=>{
  const f=fixture(),store=new NativeStore({bridge:f.bridge,validate});
  store.save({...freshState(),apiKey:'do-not-keep',accountId:'someone-else',kanji:{'日':3,'invalid':3}});
  assert.equal(f.get().apiKey,undefined);assert.equal(f.get().accountId,undefined);assert.deepEqual(f.get().kanji,{'日':3});
});
test('Explicit reset uses native reset and clears the visible snapshot',()=>{
  const f=fixture(),store=new NativeStore({bridge:f.bridge,validate});
  store.save({...freshState(),xp:900});store.reset(freshState());assert.equal(f.get().xp,0);
});

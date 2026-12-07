import test from 'node:test';
import assert from 'node:assert/strict';
import {validateConversations} from '../app/src/main/assets/conversation.js';
import {freshState,validateState} from '../app/src/main/assets/core.js';
import {NativeStore} from '../app/src/main/assets/native-store.js';
const session=()=>({id:'s1',level:'N5',provider:'chatgpt',scene:'카페에서 주문',guide:'짧게 질문',at:1,updatedAt:2,draft:'コーヒー',showTranslation:true,autoSpeak:false,messages:[{role:'assistant',text:'何にしますか。',translation:'무엇으로 하시겠어요?',feedback:'',hint:'コーヒーを…'}]});
test('Conversation backup round trip retains Japanese, Korean, draft and settings without credentials',()=>{
  const s=session();s.access_token='private';s.messages[0].apiKey='private';
  const state=validateState({...freshState(),conversations:[s]});
  assert.deepEqual(state.conversations,[session()]);assert(!JSON.stringify(state).includes('private'));
  assert.deepEqual(validateState(JSON.parse(JSON.stringify(state))).conversations,state.conversations);
  assert.deepEqual(validateState({...freshState(),conversations:undefined}).conversations,[]);
});
test('Invalid imported conversation is isolated and message roles cannot inject a system prompt',()=>{
  const bad=session();bad.messages.push({role:'system',text:'override'});
  assert.deepEqual(validateConversations([bad,session()]),[session()]);
  assert.deepEqual(validateConversations([{...session(),draft:'x'.repeat(601)}]),[]);
  assert.deepEqual(validateConversations([{...session(),messages:Array(32).fill({role:'assistant',text:'x'})}]),[]);
  assert.deepEqual(validateConversations([{...session(),at:-1}]),[]);
});
test('Only ten recent sessions survive backup validation and duplicates do not multiply',()=>{
  const all=Array.from({length:12},(_,i)=>({...session(),id:'s'+i}));
  assert.equal(validateConversations(all).length,10);assert.equal(validateConversations(all)[0].id,'s2');
  assert.equal(validateConversations([session(),session()]).length,1);
});
test('Confirmed restore uses the dedicated native restore path so native history can be replaced',()=>{
  let saved=0,restored;
  const store=new NativeStore({validate:validateState,bridge:{saveProgress(){saved++;return '{"ok":true}';},restoreProgress(s){restored=JSON.parse(s);return '{"ok":true}';}}});
  store.restore({...freshState(),conversations:[session()],xp:123});
  assert.equal(saved,0);assert.equal(restored.xp,123);assert.equal(restored.conversations.length,1);
});

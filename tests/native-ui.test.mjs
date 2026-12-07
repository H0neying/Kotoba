import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
test('All 60 lessons, placement, native save, import confirmation, export and native conversation entry work in a DOM adapter',async()=>{
  const curriculum=JSON.parse(fs.readFileSync('app/src/main/assets/curriculum.json'));
  const kanji=JSON.parse(fs.readFileSync('app/src/main/assets/kanji.json'));
  const elements=new Map(),handlers={},windowHandlers={},calls={};let stored=null;
  const element=s=>{if(!elements.has(s))elements.set(s,{innerHTML:'',textContent:'',style:{},focus(){},append(b){this.child=b;},scrollTop:0,scrollHeight:0,value:'',disabled:false});return elements.get(s);};
  globalThis.document={querySelector:element,createElement:()=>({}),addEventListener:(n,f)=>(handlers[n]??=[]).push(f)};
  globalThis.window={addEventListener:(n,f)=>windowHandlers[n]=f,scrollTo(){},location:{reload(){}}};
  globalThis.KotobaNative={
    loadProgress:()=>JSON.stringify({ok:true,state:stored}),saveProgress:s=>{stored=JSON.parse(s);return '{"ok":true}';},
    resetProgress:s=>{stored=JSON.parse(s);return '{"ok":true}';},
    restoreProgress:s=>{stored=JSON.parse(s);return '{"ok":true}';},
    ready:()=>calls.ready=true,stopSpeaking(){},speak:t=>calls.spoken=t,recognize:()=>calls.recognize=true,
    copyText:t=>calls.copied=t,openLink:u=>calls.link=u,voiceSettings(){},
    exportBackup:s=>calls.exported=JSON.parse(s),importBackup:()=>calls.import=true,
    connectChatGpt:()=>calls.connected=true,chooseChatGptModel:()=>calls.models=true,
    requestAiQuiz:s=>calls.aiRequest=JSON.parse(s),updateSettings:()=>calls.updates=true,
    installJapaneseVoice:()=>calls.voiceInstall=true,openConversation:s=>calls.conversation=s,connectGemini:()=>calls.gemini=true
  };
  Object.defineProperty(globalThis,'localStorage',{configurable:true,get(){throw new Error('Browser storage must not be used');}});
  Object.defineProperty(globalThis,'navigator',{configurable:true,value:{}});
  const previousFetch=globalThis.fetch;
  globalThis.fetch=async url=>{
    assert(['/curriculum.json','/kanji.json'].includes(url),'Unexpected network request: '+url);
    return {ok:true,json:async()=>url==='/curriculum.json'?curriculum:kanji};
  };
  const click=async(action,extra={})=>{for(const fn of handlers.click)await fn({target:{closest:selector=>selector==='[data-action]'?{dataset:{action,...extra}}:null},preventDefault(){}});};
  try{
    await import('../app/src/main/assets/app.js');assert(calls.ready);
    await click('begin');assert.equal(stored.started,true);
    for(const lesson of curriculum.lessons){
      await click('lesson',{id:lesson.id});assert.match(element('#overlay').innerHTML,/한국어와 비교하기/);
      if(lesson.id==='b01'){assert.match(element('#overlay').innerHTML,/<rt>がくせい/);await click('furigana-toggle',{scope:'intro'});assert.doesNotMatch(element('#overlay').innerHTML,/<rt>/);await click('furigana-toggle',{scope:'intro'});}
      await click('game-start');
      for(let step=0;step<10;step++){
        const id=element('#overlay').innerHTML.match(/data-question-id="([a-z0-9]+):(\d+)"/);assert(id,lesson.id+' question '+step);
        const owner=curriculum.lessons.find(l=>l.id===id[1]),q=owner.quiz[Number(id[2])];
        if(/읽기를 고르세요/.test(q.prompt))assert.doesNotMatch(element('#overlay').innerHTML,/<rt>/,'A reading question must not reveal its reading before the answer');
        if(lesson.id==='b01'&&step===0){const before=element('#overlay').innerHTML;assert.match(before,/후리가나 ON/);await click('furigana-toggle',{scope:'quiz'});assert.equal(stored.showFurigana,false);assert.match(element('#overlay').innerHTML,/후리가나 OFF/);assert.doesNotMatch(element('#overlay').innerHTML,/<rt>/);await click('furigana-toggle',{scope:'quiz'});assert.match(element('#overlay').innerHTML,new RegExp('data-question-id="'+id[1]+':'+id[2]+'"'));}
        if(q.type==='order'){
          assert.match(element('#overlay').innerHTML,/textarea id="written-answer" lang="ja"/);assert.doesNotMatch(element('#overlay').innerHTML,/data-action="token"/);
          element('#written-answer').value=owner.example.kana;
          for(const fn of handlers.input||[])fn({target:{id:'written-answer',value:owner.example.kana}});
          if(lesson.id==='b01'){await click('writing-hint');assert.match(element('#overlay').innerHTML,/>がくせいです。<\/textarea>/);await click('furigana-toggle',{scope:'quiz'});assert.match(element('#overlay').innerHTML,/>がくせいです。<\/textarea>/);await click('furigana-toggle',{scope:'quiz'});}
          await click('check-order');
          if(lesson.id==='b01'){await click('furigana-toggle',{scope:'quiz'});assert.match(element('#overlay').innerHTML,/정확합니다/);await click('furigana-toggle',{scope:'quiz'});}
        }
        else await click('answer',{value:q.answer});
        assert.match(element('#overlay').innerHTML,/정확합니다/);await click('game-next');
      }
      await click('finish-lesson-silent');await click('done');
    }
    assert.equal(Object.keys(stored.completed).length,60);assert.equal(stored.xp,1800);
    stored.reviews={'b01:2':{due:0,interval:1,streak:1,lapses:0,last:0}};await windowHandlers['kotoba-progress-reload']({detail:''});await click('review');
    assert.match(element('#overlay').innerHTML,/textarea id="written-answer"/);element('#written-answer').value='がくせいです';
    for(const fn of handlers.input||[])fn({target:{id:'written-answer',value:'がくせいです'}});
    await click('writing-hint');await click('furigana-toggle',{scope:'review'});assert.match(element('#overlay').innerHTML,/>がくせいです<\/textarea>/);
    await click('review-check-written');assert.match(element('#overlay').innerHTML,/정확합니다/);assert.equal(stored.reviews['b01:2'].streak,2);await click('review-next');assert.equal(stored.xp,1802);
    await click('diagnose');for(const q of curriculum.diagnostic)await click('diag-answer',{value:q.answer});assert.equal(stored.level,'N1');
    await click('kanji-detail',{value:'𠮟'});await click('kanji-mark',{value:'𠮟',grade:'2'});assert.equal(stored.kanji['𠮟'],2);
    await click('settings');assert.match(element('#overlay').innerHTML,/이 휴대폰에 자동 저장/);assert.doesNotMatch(element('#overlay').innerHTML,/PWA|서버의 OpenAI/);
    await click('gemini-connect');assert(calls.gemini);
    await click('kanji-study');assert.match(element('#overlay').innerHTML,/한국식 훈\(뜻\) · 음/);assert.match(element('#overlay').innerHTML,/날/);assert.match(element('#overlay').innerHTML,/일/);
    await click('kanji-toggle',{scope:'study',key:'showKoreanMeaning',value:'日'});assert.match(element('#overlay').innerHTML,/뜻 숨김/);assert.equal(stored.showKoreanMeaning,false);await click('kanji-toggle',{scope:'study',key:'showKoreanMeaning',value:'日'});assert.match(element('#overlay').innerHTML,/날/);
    await click('voice-install');assert(calls.voiceInstall);
    await click('export');assert.equal(calls.exported.xp,1802);await click('import');assert(calls.import);
    const backup={...structuredClone(stored),xp:1234};windowHandlers['kotoba-import']({detail:JSON.stringify(backup)});
    assert.equal(stored.xp,1802,'Import must wait for confirmation');assert.match(element('#overlay').innerHTML,/1234/);
    element('#restore-slot').child.onclick();assert.equal(stored.xp,1234);
    windowHandlers['kotoba-import']({detail:'{"schema":500}'});assert.equal(stored.xp,1234);assert.match(element('#toast').textContent,/기존 기록은 유지/);
    await click('practice-mode',{value:'chatgpt'});assert.equal(stored.practiceMode,'chatgpt');
    await click('conversation');assert.equal(calls.conversation,'');
    await click('lesson',{id:curriculum.lessons[0].id});await click('chatgpt-companion');
    const setup=JSON.parse(calls.conversation);assert.equal(setup.level,curriculum.lessons[0].level);assert.equal(setup.scene,curriculum.lessons[0].roleplay.scene);assert.match(setup.guide,/배운 표현/);
    assert.match(element('#overlay').innerHTML,/말하기 연습 완료/);
    stored.conversations=[{id:'native-session',level:'N5',scene:'카페',guide:'짧게',at:1,updatedAt:2,draft:'注文',showTranslation:true,autoSpeak:false,messages:[{role:'assistant',text:'何にしますか。',translation:'무엇으로 하시겠어요?',feedback:'',hint:'コーヒーを…'}]}];
    await windowHandlers['kotoba-progress-reload']({detail:''});await click('export');assert.equal(calls.exported.conversations[0].draft,'注文');
    await click('speak',{value:'こんにちは'});assert.equal(calls.spoken,'こんにちは');
    await click('record');assert(calls.recognize);
    await click('kanji-detail',{value:'国'});assert.match(element('#overlay').innerHTML,/國/);
    await click('kanji-toggle',{value:'国',key:'showKoreanForm',scope:'detail'});assert.equal(stored.showKoreanForm,false);assert.doesNotMatch(element('#overlay').innerHTML,/<strong>한국 한자<\/strong>/);
    await click('kanji-toggle',{value:'国',key:'showKoreanForm',scope:'detail'});assert.equal(stored.showKoreanForm,true);
    await click('lesson',{id:curriculum.lessons[0].id});await click('ai-intro');await click('chatgpt-connect');assert(calls.connected);
    await click('ai-generate',{id:'b01'});assert.equal(calls.aiRequest.id,'b01');assert.equal(calls.aiRequest.access_token,undefined);
    const generated={type:'choice',prompt:'学生です는?',options:['학생입니다','선생님입니다','의사입니다','회사원입니다'],answer:'학생입니다',explanation:'学生는 학생입니다.'};
    windowHandlers['kotoba-ai-quiz']({detail:JSON.stringify({lessonId:'b01',text:JSON.stringify({questions:[generated]})})});
    assert.equal(stored.aiQuizzes.length,1);assert.match(element('#overlay').innerHTML,/学生です는/);
    await click('ai-answer',{value:generated.answer});assert.match(element('#overlay').innerHTML,/정확합니다/);await click('ai-next');assert.equal(stored.aiQuizzes[0].score,100);assert.equal(stored.xp,1236);
    await click('updates');assert(calls.updates);
    await click('reset');assert.equal(stored.xp,1236);await click('reset-confirm');assert.equal(stored.xp,0);
  } finally {globalThis.fetch=previousFetch;delete globalThis.localStorage;}
});

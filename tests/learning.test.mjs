import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {freshState,validateState,correct} from '../app/src/main/assets/core.js';
import {parseAiQuiz,KANJI_VISIBILITY,koreanSearch} from '../app/src/main/assets/learning.js';
const k=JSON.parse(fs.readFileSync('app/src/main/assets/kanji.json'));
const c=JSON.parse(fs.readFileSync('app/src/main/assets/curriculum.json'));
const original=JSON.parse(fs.readFileSync('scripts/data/curriculum-base.json'));
const ids=new Set(c.lessons.map(l=>l.id)),chars=new Set(k.characters);
const question={type:'choice',prompt:'学生です의 뜻은?',options:['학생입니다','선생님입니다','의사입니다','회사원입니다'],answer:'학생입니다',explanation:'学生는 학생, です는 정중한 서술입니다.'};
test('All 2,136 characters have Korean meanings, readings and correspondence forms',()=>{
 assert.equal(k.entries.length,2136);
 for(const e of k.entries){assert(e.korean.forms.length,e.char);assert(e.korean.readings.length,e.char);for(const r of e.korean.readings){assert(r.meaning.trim(),e.char);assert(r.reading.trim(),e.char);}}
 const byChar=new Map(k.entries.map(e=>[e.char,e]));
 assert.deepEqual(byChar.get('国').korean.forms,['國']);assert.deepEqual(byChar.get('学').korean.forms,['學']);assert.deepEqual(byChar.get('読').korean.forms,['讀']);
 assert.deepEqual(byChar.get('弁').korean.forms,['辨','辯','瓣']);assert.deepEqual(byChar.get('𠮟').korean.forms,['叱']);
 assert(k.koreanNotices.includes('Choe Hwanjin'));assert(k.koreanNotices.includes('Apache'));assert(k.koreanNotices.includes('UNICODE LICENSE'));
});
test('Expanded bank has 1,152 questions and keeps all old review IDs pointing at the original questions',()=>{
 assert.equal(c.lessons.reduce((n,l)=>n+l.quiz.length,0),1152);
 for(const old of original.lessons){const updated=c.lessons.find(l=>l.id===old.id);assert.deepEqual(updated.quiz.slice(0,old.quiz.length),old.quiz);assert(updated.quiz.length>=19);for(const q of updated.quiz){if(q.type!=='order')assert.equal(q.options.filter(v=>correct(q,v)).length,1,old.id+': '+q.prompt);}}
});
test('Old backups acquire visible Korean defaults without losing review and kanji progress',()=>{
 const old={schema:1,level:'N5',completed:{},reviews:{'b01:0':{due:5,interval:1}},kanji:{'日':2},sessions:[],xp:60};
 const next=validateState(old,ids,chars);for(const key of KANJI_VISIBILITY)assert.equal(next[key],true);assert.equal(next.xp,60);assert.equal(next.reviews['b01:0'].due,5);assert.equal(next.kanji['日'],2);
});
test('Visibility switches and generated quizzes survive validation and backup roundtrip; credentials are excluded',()=>{
 const input={...freshState(),showKoreanForm:false,showKoreanMeaning:false,showJapaneseOn:false,aiQuizzes:[{lessonId:'b01',at:5,questions:[question],score:80}],access_token:'never-export',refresh_token:'never-export'};
 const output=validateState(JSON.parse(JSON.stringify(input)),ids,chars);assert.equal(output.showKoreanForm,false);assert.equal(output.showKoreanMeaning,false);assert.equal(output.showJapaneseOn,false);assert.equal(output.aiQuizzes[0].score,80);assert.equal(output.access_token,undefined);assert.equal(output.refresh_token,undefined);
});
test('AI output is validated before presentation and malformed questions cannot replace learning records',()=>{
 assert.equal(parseAiQuiz(JSON.stringify({questions:[question]}))[0].answer,question.answer);
 for(const q of [{...question,answer:'not an option'},{...question,options:['a','a','b','c']},{...question,type:'html'}, {...question,explanation:''}])assert.throws(()=>parseAiQuiz(JSON.stringify({questions:[q]})));
 const output=validateState({...freshState(),xp:90,aiQuizzes:[{lessonId:'b01',at:1,questions:[{bad:true}]}]},ids,chars);assert.equal(output.xp,90);assert.deepEqual(output.aiQuizzes,[]);
});
test('Korean meaning, sound and traditional characters are searchable',()=>{
 const day=k.entries.find(e=>e.char==='日'),country=k.entries.find(e=>e.char==='国');
 assert(koreanSearch(day,'날'));assert(koreanSearch(day,'일'));assert(koreanSearch(country,'國'));assert(!koreanSearch(country,'不存在'));
});

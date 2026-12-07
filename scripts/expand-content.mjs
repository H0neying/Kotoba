import fs from 'node:fs';
import {koreanGrammar} from './data/korean-grammar.mjs';
import {readingKana} from './data/reading-kana.mjs';
const root=new URL('../',import.meta.url);
const read=path=>JSON.parse(fs.readFileSync(new URL(path,root),'utf8'));
const write=(path,value)=>fs.writeFileSync(new URL(path,root),JSON.stringify(value,null,2)+'\n');
const curriculum=read('scripts/data/curriculum-base.json');
const bank=curriculum.lessons.flatMap(l=>l.words.map(w=>({...w,level:l.level})));
function options(answer,words,key,seed){
 const pool=[...new Set(words.map(w=>w[key]).filter(x=>x&&x!==answer))];
 if(pool.length<3)throw new Error('Insufficient distractors');
 const result=[answer,...pool.slice(0,3)];
 for(let i=0;i<seed%4;i++)result.push(result.shift());
 return result;
}
for(const [index,lesson] of curriculum.lessons.entries()){
 if(!koreanGrammar[lesson.id])throw new Error('Missing Korean grammar comparison: '+lesson.id);
 lesson.koreanComparison=koreanGrammar[lesson.id];
 if(lesson.reading)lesson.reading.kana=readingKana[lesson.id];
 for(const [n,word] of lesson.words.entries()){
  const peers=bank.filter(w=>w.level===lesson.level&&w.jp!==word.jp&&w.ko!==word.ko&&w.kana!==word.kana);
  const explanation=`${word.jp}（${word.kana}） — ${word.ko}`;
  lesson.quiz.push({type:'choice',prompt:`「${word.jp}」의 뜻을 고르세요.`,options:options(word.ko,peers,'ko',index+n),answer:word.ko,explanation});
  lesson.quiz.push({type:'choice',prompt:`‘${word.ko}’에 해당하는 수업 단어를 고르세요.`,options:options(word.jp,peers,'jp',index+n+1),answer:word.jp,explanation});
  lesson.quiz.push({type:'choice',prompt:`수업에서 배운 「${word.jp}」의 읽기를 고르세요.`,options:options(word.kana,peers,'kana',index+n+2),answer:word.kana,explanation});
  lesson.quiz.push({type:'listen',prompt:'들은 단어의 뜻을 고르세요.',audio:word.kana,options:options(word.ko,peers,'ko',index+n+3),answer:word.ko,explanation});
 }
 const other=curriculum.lessons.filter(l=>l.id!==lesson.id&&l.example.ko!==lesson.example.ko);
 lesson.quiz.push({type:'choice',skill:'reading',text:lesson.example.jp,prompt:'짧은 문장을 읽고 뜻을 고르세요.',options:options(lesson.example.ko,other.map(l=>({ko:l.example.ko})),'ko',index),answer:lesson.example.ko,explanation:lesson.example.jp+' — '+lesson.example.ko});
 const r=lesson.roleplay;
 const replies=other.filter(l=>l.roleplay.target!==r.target&&l.level!==lesson.level).reverse().map(l=>({reply:l.roleplay.target}));
 lesson.quiz.push({type:'choice',skill:'dialogue',text:`A: ${r.first}\nB: ${r.sample}`,prompt:'두 사람의 대화를 읽고 마지막 답변의 목적을 고르세요.',options:options(r.target,replies,'reply',index+1),answer:r.target,explanation:`답변 예: ${r.sample}\n목표: ${r.target}`});
}
curriculum.metadata={...curriculum.metadata,quizCount:curriculum.lessons.reduce((n,l)=>n+l.quiz.length,0),contentVersion:'1.3.0',expansion:'기존 복습 ID를 보존하며 짧은 독해·상황 회화 문제와 한국어 비교 문법을 추가했습니다. 세션은 유형과 배운 수업의 복습을 섞어 10문항으로 구성합니다.'};
write('app/src/main/assets/curriculum.json',curriculum);
const kanji=read('app/src/main/assets/kanji.json'), korean=read('scripts/data/korean-hanja.json');
for(const entry of kanji.entries){if(!korean.entries[entry.char])throw new Error('Missing Korean mapping');entry.korean=korean.entries[entry.char];}
kanji.koreanSources=korean.sources;kanji.koreanNotices=korean.notices;kanji.koreanDescription=korean.description;
write('app/src/main/assets/kanji.json',kanji);
console.log(JSON.stringify({lessons:curriculum.lessons.length,questions:curriculum.metadata.quizCount,kanji:kanji.entries.length,korean:2136}));

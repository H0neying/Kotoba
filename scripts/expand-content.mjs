import fs from 'node:fs';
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
 for(const [n,word] of lesson.words.entries()){
  const peers=bank.filter(w=>w.level===lesson.level&&w.jp!==word.jp&&w.ko!==word.ko&&w.kana!==word.kana);
  const explanation=`${word.jp}（${word.kana}） — ${word.ko}`;
  lesson.quiz.push({type:'choice',prompt:`「${word.jp}」의 뜻을 고르세요.`,options:options(word.ko,peers,'ko',index+n),answer:word.ko,explanation});
  lesson.quiz.push({type:'choice',prompt:`‘${word.ko}’에 해당하는 수업 단어를 고르세요.`,options:options(word.jp,peers,'jp',index+n+1),answer:word.jp,explanation});
  lesson.quiz.push({type:'choice',prompt:`수업에서 배운 「${word.jp}」의 읽기를 고르세요.`,options:options(word.kana,peers,'kana',index+n+2),answer:word.kana,explanation});
  lesson.quiz.push({type:'listen',prompt:'들은 단어의 뜻을 고르세요.',audio:word.kana,options:options(word.ko,peers,'ko',index+n+3),answer:word.ko,explanation});
 }
}
curriculum.metadata={...curriculum.metadata,quizCount:curriculum.lessons.reduce((n,l)=>n+l.quiz.length,0),contentVersion:'1.1.0',expansion:'기존 문제의 순서를 보존하고 수업 어휘 뜻·일본어 대응·읽기·듣기 문제를 추가했습니다.'};
write('app/src/main/assets/curriculum.json',curriculum);
const kanji=read('app/src/main/assets/kanji.json'), korean=read('scripts/data/korean-hanja.json');
for(const entry of kanji.entries){if(!korean.entries[entry.char])throw new Error('Missing Korean mapping');entry.korean=korean.entries[entry.char];}
kanji.koreanSources=korean.sources;kanji.koreanNotices=korean.notices;kanji.koreanDescription=korean.description;
write('app/src/main/assets/kanji.json',kanji);
console.log(JSON.stringify({lessons:curriculum.lessons.length,questions:curriculum.metadata.quizCount,kanji:kanji.entries.length,korean:2136}));

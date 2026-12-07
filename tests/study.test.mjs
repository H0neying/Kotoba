import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {buildStudySession,questionSkill,rubyHtml,rubyParts,annotateJapanese,lessonPairs} from '../app/src/main/assets/study.js';
import {freshState,validateState} from '../app/src/main/assets/core.js';
const lessons=JSON.parse(fs.readFileSync('app/src/main/assets/curriculum.json')).lessons;
test('Every lesson produces ten unique mixed questions without changing stored review indexes',()=>{
  for(const lesson of lessons)for(let visit=0;visit<8;visit++){
    const state={...freshState(),sessions:Array(visit).fill({})},queue=buildStudySession(lesson.id,lessons,state,'2026-12-07');
    assert.equal(queue.length,10);assert.equal(new Set(queue.map(q=>q.id)).size,10);assert(new Set(queue.map(q=>q.skill)).size>=7,lesson.id);
    for(const item of queue){const owner=lessons.find(l=>l.id===item.lessonId);assert.equal(item.question,owner.quiz[item.index]);assert.equal(item.id,owner.id+':'+item.index);}
    for(let i=1;i<queue.length;i++)assert.notEqual(queue[i].skill,queue[i-1].skill,lesson.id);
  }
});
test('Mixed reviews use completed lessons only and update the original question identity',()=>{
  const state={...freshState(),completed:{b01:{at:1,score:90}},reviews:{'b01:0':{due:0,interval:1}}};
  const queue=buildStudySession('n501',lessons,state,'2026-12-07'),reviews=queue.filter(q=>q.review);
  assert.equal(reviews.length,2);assert(reviews.every(q=>q.lessonId==='b01'));assert(reviews.some(q=>q.id==='b01:0'));
  for(let i=1;i<queue.length;i++)assert.notEqual(queue[i].skill,queue[i-1].skill);
  assert(queue.filter(q=>!q.review).every(q=>q.lessonId==='n501'));
});
test('Repeated visits rotate vocabulary instead of keeping the same entire sequence',()=>{
  const sequences=Array.from({length:6},(_,n)=>buildStudySession('b01',lessons,{...freshState(),sessions:Array(n).fill({})},'2026-12-07').map(q=>q.id).join(','));
  assert(new Set(sequences).size>1);
});
test('All sixty lessons have specific Korean grammar comparisons and contextual exercises',()=>{
  for(const lesson of lessons){const c=lesson.koreanComparison;for(const field of ['pattern','bridge','caution'])assert(c[field]?.length>5,lesson.id+field);assert(lesson.quiz.some(q=>q.skill==='dialogue'));assert(lesson.quiz.some(q=>q.skill==='reading'));}
  assert(lessons.find(l=>l.id==='n510').koreanComparison.caution.includes('が'));
  assert(lessons.find(l=>l.id==='n404').koreanComparison.caution.includes('出さない'));
});
test('Furigana aligns okurigana and long reading passages using supplied readings',()=>{
  assert.deepEqual(rubyParts('食べます。','たべます。'),[{text:'食',reading:'た'},{text:'べます。'}]);
  assert.match(rubyHtml('学校に行きます。','がっこうにいきます。'),/<ruby>学校<rt>がっこう<\/rt><\/ruby>に<ruby>行<rt>い<\/rt>/);
  for(const l of lessons.filter(l=>l.reading)){const parts=rubyParts(l.reading.jp,l.reading.kana);assert(parts.length>1,l.id);assert.equal(parts.map(p=>p.reading||p.text).join(''),l.reading.kana,l.id);}
});
test('Furigana OFF hides readings, escapes content and does not guess unrelated kanji',()=>{
  const l=lessons[0],html=annotateJapanese('学生（　）です。',lessonPairs(l));assert.match(html,/<rt>がくせい/);
  assert.equal(annotateJapanese('学生（　）です。',lessonPairs(l),false),'学生（　）です。');
  assert.equal(annotateJapanese('未収録',lessonPairs(l)),'未収録');
  assert.equal(rubyHtml('<script>','かな'), '&lt;script&gt;');
  assert(!rubyHtml('学生','がくせい',false).includes('がくせい'));
});
test('Furigana preference survives backup and older backups acquire a visible default',()=>{
  assert.equal(freshState().showFurigana,true);assert.equal(validateState({...freshState(),showFurigana:false}).showFurigana,false);
  const old=freshState();delete old.showFurigana;assert.equal(validateState(old).showFurigana,true);
});

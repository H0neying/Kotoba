import {correct,normalize} from './core.js';
const escape=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const han=/[\p{Script=Han}々]/u;
const hiragana=s=>s.normalize('NFKC').replace(/[ァ-ヶ]/g,c=>String.fromCharCode(c.charCodeAt(0)-0x60));
export function rubyParts(surface,kana){
  if(!surface||!kana||!han.test(surface))return [{text:surface}];
  const pieces=surface.match(/[\p{Script=Han}々]+|[^\p{Script=Han}々]+/gu),reading=hiragana(kana);
  const failed=new Set();
  function align(i,pos){
    const key=i+':'+pos;if(failed.has(key))return null;
    if(i===pieces.length)return pos===reading.length?[]:null;
    const part=pieces[i];
    if(!han.test(part)){const anchor=hiragana(part);if(!reading.startsWith(anchor,pos))return null;const tail=align(i+1,pos+anchor.length);return tail&&[{text:part},...tail];}
    for(let end=pos+1;end<=reading.length;end++){
      if(i+1<pieces.length&&!reading.startsWith(hiragana(pieces[i+1]),end))continue;
      const tail=align(i+1,end);if(tail)return [{text:part,reading:kana.slice(pos,end)},...tail];
    }
    failed.add(key);return null;
  }
  return align(0,0)||[{text:surface,reading:kana}];
}
export function rubyHtml(surface,kana,enabled=true){
  if(!enabled)return escape(surface);
  return rubyParts(surface,kana).map(p=>p.reading?`<ruby>${escape(p.text)}<rt>${escape(p.reading)}</rt></ruby>`:escape(p.text)).join('');
}
export function annotateJapanese(text,pairs,enabled=true){
  text=String(text??'');if(!enabled)return escape(text);
  const clean=pairs.filter(p=>p.jp&&p.kana&&han.test(p.jp)).sort((a,b)=>b.jp.length-a.jp.length);
  let result='',at=0;
  while(at<text.length){const pair=clean.find(p=>text.startsWith(p.jp,at));if(pair){result+=rubyHtml(pair.jp,pair.kana);at+=pair.jp.length;}else{result+=escape(text[at]);at++;}}
  return result;
}
export function lessonPairs(lesson){
  if(!lesson)return [];
  const pairs=[lesson.example,...lesson.words,{jp:lesson.roleplay.first,kana:lesson.roleplay.firstKana}];
  if(lesson.reading?.kana)pairs.push({jp:lesson.reading.jp,kana:lesson.reading.kana});
  // Only use readings explicitly supplied by the curriculum; do not guess single-kanji readings.
  return pairs.filter(p=>p?.jp&&p?.kana);
}
export function correctStudyAnswer(question,answer,lesson){
  if(correct(question,answer))return true;
  if(question.type!=='order'||!lesson?.example?.kana||normalize(question.answer)!==normalize(lesson.example.jp))return false;
  const entered=normalize(answer);let positions=new Set([0]);
  // Match only readings explicitly attached to this example, including mixed kana/kanji spelling.
  for(const part of rubyParts(lesson.example.jp,lesson.example.kana)){
    const alternatives=new Set([normalize(part.text),normalize(part.reading||part.text)]),next=new Set();
    for(const pos of positions)for(const value of alternatives)if(entered.startsWith(value,pos))next.add(pos+value.length);
    positions=next;if(!positions.size)return false;
  }
  return positions.has(entered.length);
}
export const SKILL_NAMES={grammar:'문법',listen:'문장 듣기',order:'일본어 직접 쓰기',meaning:'단어 뜻',expression:'일본어 표현',readingWord:'단어 읽기',listenWord:'단어 듣기',reading:'짧은 독해',dialogue:'상황 회화'};
export function questionSkill(lesson,index){
  const q=lesson.quiz[index];if(q.skill)return q.skill;
  if(index===0)return 'grammar';if(index===1)return 'listen';if(index===2)return 'order';
  if(lesson.reading&&index===3)return 'reading';
  return ['meaning','expression','readingWord','listenWord'][(index-(lesson.reading?4:3))%4];
}
function hash(text){let h=2166136261;for(const c of text)h=Math.imul(h^c.charCodeAt(0),16777619);return h>>>0;}
export function buildStudySession(lessonId,lessons,state,day=new Date().toLocaleDateString('sv-SE')){
  const lesson=lessons.find(l=>l.id===lessonId);if(!lesson)throw new Error('수업을 찾지 못했습니다.');
  const seed=hash(day+lessonId+state.sessions.length),used=new Set();
  const wrap=(l,index,review=false)=>({id:`${l.id}:${index}`,lessonId:l.id,index,skill:questionSkill(l,index),question:l.quiz[index],review});
  const own=lesson.quiz.map((_,i)=>wrap(lesson,i)),bySkill=Object.fromEntries(Object.keys(SKILL_NAMES).map(k=>[k,own.filter(q=>q.skill===k)]));
  const mastered=lessons.filter(l=>l.id!==lessonId&&state.completed[l.id]);
  const reviews=mastered.flatMap(l=>l.quiz.map((_,i)=>wrap(l,i,true))).sort((a,b)=>{
    const due=x=>state.reviews[x.id]?.due<=Date.now()?0:1;
    return due(a)-due(b)||hash(a.id+seed)-hash(b.id+seed);
  });
  const plan=['grammar','meaning','listen','order','dialogue','readingWord','reading','expression','listenWord','meaning'];
  const queue=[];
  for(let i=0;i<plan.length;i++){
    const previous=queue.at(-1),reviewSlot=mastered.length&&(i===3||i===7);
    let candidates=reviewSlot?reviews.filter(q=>q.skill!==previous?.skill&&q.skill!==plan[i+1]):bySkill[plan[i]];
    candidates=(candidates||[]).filter(q=>!used.has(q.id)&&q.skill!==previous?.skill);
    if(!candidates.length)candidates=own.filter(q=>!used.has(q.id)&&q.skill!==previous?.skill);
    if(!candidates.length)candidates=own.filter(q=>!used.has(q.id));
    if(!candidates.length)break;
    // Rotate vocabulary across visits instead of showing all four variants of one word together.
    const choice=reviewSlot?candidates[0]:candidates[(seed+i)%candidates.length];
    queue.push(choice);used.add(choice.id);
  }
  return queue;
}

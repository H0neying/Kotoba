import {KANJI_VISIBILITY,validateAiQuestions} from './learning.js';
import {validateConversations} from './conversation.js';
export const LEVELS = ['입문','N5','N4','N3','N2','N1'];
export const DAY = 86400000;
export const freshState = () => ({schema:1,started:false,level:'입문',minutes:10,xp:0,completed:{},reviews:{},kanji:{},sessions:[],diagnosis:null,speechRate:0.85,showKana:false,showFurigana:true,practiceMode:'local',showKoreanForm:true,showKoreanMeaning:true,showKoreanReading:true,showJapaneseOn:true,showJapaneseKun:true,aiQuizzes:[],conversations:[]});
export function localDay(date=new Date()){return `${date.getFullYear()}-${String(date.getMonth()+1).padStart(2,'0')}-${String(date.getDate()).padStart(2,'0')}`;}
export function normalize(s){return String(s).normalize('NFKC').replace(/[\s。、！？!?.,]/g,'');}
export function correct(q,answer){return [q.answer,...(q.accepted||[])].some(x=>normalize(x)===normalize(answer));}
export function schedule(previous,grade,now=Date.now()){
  const p=previous||{interval:0,streak:0,lapses:0};
  const streak=grade==='again'?0:p.streak+1;
  const interval=grade==='again'?0:grade==='hard'?Math.max(1,Math.round(p.interval*1.2)):p.interval===0?1:p.interval===1?3:Math.min(180,Math.round(p.interval*2.2));
  return {...p,interval,streak,lapses:p.lapses+(grade==='again'?1:0),due:now+(grade==='again'?10*60000:interval*DAY),last:now};
}
export function placement(answers){
 const breakdown=LEVELS.map(level=>{const all=answers.filter(x=>x.level===level);const attempted=all.filter(x=>!x.skipped);return {level,total:all.length,attempted:attempted.length,correct:attempted.filter(x=>x.correct).length,grammarOK:all.filter(x=>x.skill==='grammar').every(x=>x.correct&&!x.skipped)};});
 let start=0;
 for(let i=0;i<breakdown.length;i++){const b=breakdown[i];if(b.total<3||b.attempted<b.total||b.correct/b.total<0.75||!b.grammarOK)break;start=Math.min(i+1,5);}
 const skills={};for(const skill of ['grammar','reading','listening']){const a=answers.filter(x=>x.skill===skill&&!x.skipped);skills[skill]={correct:a.filter(x=>x.correct).length,total:a.length};}
 return {level:LEVELS[start],breakdown,skills,at:Date.now(),answers};
}
export function streakDays(sessions,today=new Date()){
 const days=new Set(sessions.map(x=>x.day));let d=new Date(today);d.setHours(12,0,0,0);if(!days.has(localDay(d)))d.setDate(d.getDate()-1);let count=0;while(days.has(localDay(d))){count++;d.setDate(d.getDate()-1);}return count;
}
export function validateState(input,lessonIds=new Set(),kanjiChars=new Set()){
 if(!input||input.schema!==1||!LEVELS.includes(input.level)||!Array.isArray(input.sessions)||typeof input.completed!=='object'||!input.completed||typeof input.reviews!=='object'||!input.reviews||typeof input.kanji!=='object'||!input.kanji)throw new Error('지원하는 학습 백업 파일이 아닙니다.');
 const state=freshState();state.started=!!input.started;state.level=input.level;state.minutes=[5,10,15,20,30].includes(input.minutes)?input.minutes:10;state.showFurigana=input.showFurigana!==false;
 state.conversations=validateConversations(input.conversations);
 state.practiceMode=input.practiceMode==='chatgpt'?'chatgpt':'local';
 for(const key of KANJI_VISIBILITY)state[key]=input[key]!==false;
 if(Array.isArray(input.aiQuizzes))for(const quiz of input.aiQuizzes.slice(-10)){
  try{
   if(!quiz||!lessonIds.has(quiz.lessonId)||!Number.isFinite(quiz.at))continue;
   state.aiQuizzes.push({lessonId:quiz.lessonId,at:quiz.at,questions:validateAiQuestions(quiz.questions),score:Number.isFinite(quiz.score)?Math.max(0,Math.min(100,quiz.score)):null});
  }catch{/* Ignore invalid generated questions, preserving all other progress. */}
 }
 state.xp=Number.isFinite(input.xp)?Math.max(0,Math.min(input.xp,1e8)):0;state.speechRate=Number.isFinite(input.speechRate)?Math.max(.5,Math.min(1.2,input.speechRate)):.85;state.showKana=!!input.showKana;
 for(const [id,v] of Object.entries(input.completed)){if(lessonIds.has(id)&&v&&Number.isFinite(v.at)&&Number.isFinite(v.score))state.completed[id]={at:v.at,score:Math.max(0,Math.min(100,v.score))};}
 for(const [id,v] of Object.entries(input.reviews)){if(/^[a-z0-9]+:\d{1,2}$/.test(id)&&lessonIds.has(id.split(':')[0])&&v&&Number.isFinite(v.due)&&Number.isFinite(v.interval))state.reviews[id]={due:v.due,interval:Math.max(0,Math.min(180,v.interval)),streak:Math.max(0,Number(v.streak)||0),lapses:Math.max(0,Number(v.lapses)||0),last:Number(v.last)||0};}
 for(const [char,v] of Object.entries(input.kanji)){if(kanjiChars.has(char)&&[0,1,2,3].includes(v))state.kanji[char]=v;}
 state.sessions=input.sessions.filter(x=>x&&/^\d{4}-\d{2}-\d{2}$/.test(x.day)&&Number.isFinite(x.xp)&&Number.isFinite(x.at)).slice(-3000).map(x=>({day:x.day,xp:x.xp,at:x.at,type:String(x.type||'lesson').slice(0,30)}));
 if(input.diagnosis&&Array.isArray(input.diagnosis.answers)&&input.diagnosis.answers.length<=100)state.diagnosis=placement(input.diagnosis.answers.filter(x=>LEVELS.includes(x.level)&&['grammar','reading','listening'].includes(x.skill)).map(x=>({level:x.level,skill:x.skill,correct:!!x.correct,skipped:!!x.skipped})));
 return state;
}

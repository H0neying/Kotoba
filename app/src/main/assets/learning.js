export const KANJI_VISIBILITY = ['showKoreanForm','showKoreanMeaning','showKoreanReading','showJapaneseOn','showJapaneseKun'];
export function validateAiQuestions(input) {
  if (!Array.isArray(input) || input.length < 1 || input.length > 20) throw new Error('GPT 문제 형식을 확인하지 못했습니다. 다시 생성해 주세요.');
  const text=(value,max)=>{if(typeof value!=='string'||!value.trim()||value.length>max)throw new Error('유효하지 않은 GPT 문제입니다.');return value.trim();};
  return input.map(q=>{
    if(!q||q.type!=='choice'||!Array.isArray(q.options)||q.options.length!==4)throw new Error('4지선다 GPT 문제만 사용할 수 있습니다.');
    const options=q.options.map(v=>text(v,400)),answer=text(q.answer,400);
    if(new Set(options).size!==4||options.filter(v=>v===answer).length!==1)throw new Error('GPT 문제의 정답과 보기를 확인하지 못했습니다.');
    return {type:'choice',prompt:text(q.prompt,1200),options,answer,explanation:text(q.explanation,2000)};
  });
}
export function parseAiQuiz(text) {
  if(typeof text!=='string'||text.length>150000)throw new Error('GPT 문제 응답이 너무 큽니다.');
  const plain=text.trim().replace(/^```(?:json)?\s*\n([\s\S]*?)\n```$/,'$1');
  return validateAiQuestions(JSON.parse(plain).questions);
}
export function koreanSearch(entry,query) {
  const value=entry.korean;
  return !!value&&[...value.forms,...value.readings.flatMap(x=>[x.meaning,x.reading])].some(s=>s.includes(query));
}

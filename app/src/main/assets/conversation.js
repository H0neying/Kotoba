// Backup-compatible subset of native conversation state. No account credentials are accepted.
export function validateConversations(input) {
  if (!Array.isArray(input)) return [];
  const clean=[],ids=new Set(),levels=['입문','N5','N4','N3','N2','N1'];
  const string=(o,k,max,required=false)=>{
    if(o[k]===undefined&&!required)return '';
    if(typeof o[k]!=='string'||o[k].trim().length>max||(required&&!o[k].trim()))throw new Error('대화 형식 오류');
    return o[k].trim();
  };
  for(const raw of input.slice(-10))try{
    const id=string(raw,'id',64,true),level=string(raw,'level',8,true);
    if(!/^[A-Za-z0-9_-]{1,64}$/.test(id)||ids.has(id)||!levels.includes(level)||!Number.isFinite(raw.at)||raw.at<0||!Number.isFinite(raw.updatedAt)||raw.updatedAt<0||!Array.isArray(raw.messages)||raw.messages.length>31)continue;
    const messages=raw.messages.map((m,i)=>{
      const role=i%2===0?'assistant':'user';if(m.role!==role)throw new Error('대화 순서 오류');
      const item={role,text:string(m,'text',role==='user'?600:1200,true)};
      if(role==='assistant')Object.assign(item,{translation:string(m,'translation',1200),feedback:string(m,'feedback',1000),hint:string(m,'hint',500)});
      return item;
    });
    if(raw.provider!==undefined&&!['gemini','chatgpt'].includes(raw.provider))continue;
    clean.push({id,level,provider:raw.provider||'chatgpt',scene:string(raw,'scene',160,true),guide:string(raw,'guide',1200),at:raw.at,updatedAt:raw.updatedAt,draft:string(raw,'draft',600),showTranslation:raw.showTranslation===true,autoSpeak:raw.autoSpeak===true,messages});ids.add(id);
  }catch{/* Preserve other conversations and the learner's existing progress. */}
  return clean;
}

// Native SQLite is the only progress store. No browser-storage fallback is allowed.
export class NativeStore {
  constructor({bridge=globalThis.KotobaNative,validate,onStatus=()=>{}}) {
    Object.assign(this,{bridge,validate,onStatus});
    this.localOnly=true; this.locked=false; this.current=null;
    this.user={id:'device',displayName:'이 휴대폰의 학습 기록'};
    this.statusValue='native';
  }
  readReply(raw) {
    let result;
    try { result=JSON.parse(raw); }
    catch { throw new Error('앱 저장소의 응답을 읽지 못했습니다. 기록을 초기화하지 않고 다시 실행해 주세요.'); }
    if(result?.ok!==true)throw new Error(result?.error||'앱 저장소에 접근하지 못했습니다.');
    return result;
  }
  async load() {
    if(!this.bridge)throw new Error('Android 앱에서 실행해 주세요.');
    const result=this.readReply(this.bridge.loadProgress());
    this.current=result.state===null?null:this.validate(result.state);
    this.onStatus('native'); return this.current;
  }
  commit(state,reset=false) {
    const candidate=this.validate(state);
    try {
      this.readReply(reset==='restore'?this.bridge.restoreProgress(JSON.stringify(candidate)):reset?this.bridge.resetProgress(JSON.stringify(candidate)):this.bridge.saveProgress(JSON.stringify(candidate)));
      this.current=candidate; this.statusValue='native'; this.onStatus('native');
    } catch(error) { this.statusValue='storage-error'; this.onStatus('storage-error'); throw error; }
  }
  save(state) { this.commit(state); }
  reset(state) { this.commit(state,true); }
  restore(state) { this.commit(state,'restore'); }
  async flush() {} // Saves already committed synchronously before UI success is displayed.
}

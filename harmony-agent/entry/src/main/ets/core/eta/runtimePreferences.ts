// Ported from app/src/main/kotlin/io/github/mangi/eta/config/Prefs.kt,
// data/repository/RuntimeConfigRepository.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ReasoningEffort, REASONING_EFFORTS } from './protocol/providerTypes';
export interface RuntimePreferences {
  thinkingEnabled:boolean;
  startupConversationMode?:'new_conversation'|'resume_last';
  defaultEffort?:ReasoningEffort;
  autoCompactionEnabled:boolean;
  backgroundCompaction?:boolean;
  compactionModel?:string;
  compactionEffort?:ReasoningEffort|null;
  startPercent?:number;
  keepRecentTurns?:number;
  titleEnabled?:boolean;
  assistantModel?:string;
  assistantEffort?:ReasoningEffort|null;
  titleModel?:string;
  titleEffort?:ReasoningEffort|null;
}
export const defaultRuntimePreferences = (): RuntimePreferences => ({ thinkingEnabled: true, autoCompactionEnabled: true });
export interface RuntimePreferencesStorage { read(): Promise<string>; write(raw: string): Promise<void>; }

function validated(value:RuntimePreferences):RuntimePreferences {
  if(!value||typeof value.thinkingEnabled!=='boolean'||typeof value.autoCompactionEnabled!=='boolean'||
    (value.defaultEffort!==undefined&&!REASONING_EFFORTS.includes(value.defaultEffort))||
    (value.backgroundCompaction!==undefined&&typeof value.backgroundCompaction!=='boolean')||
    (value.compactionModel!==undefined&&(typeof value.compactionModel!=='string'||value.compactionModel.length>385))||
    (value.compactionEffort!=null&&!REASONING_EFFORTS.includes(value.compactionEffort))||
    (value.startPercent!==undefined&&!Number.isInteger(value.startPercent))||
    (value.keepRecentTurns!==undefined&&!Number.isInteger(value.keepRecentTurns))||
    (value.titleEnabled!==undefined&&typeof value.titleEnabled!=='boolean')||
    (value.assistantModel!==undefined&&typeof value.assistantModel!=='string')||
    (value.assistantEffort!=null&&!REASONING_EFFORTS.includes(value.assistantEffort))||
    (value.titleModel!==undefined&&(typeof value.titleModel!=='string'||value.titleModel.length>385))||
    (value.titleEffort!=null&&!REASONING_EFFORTS.includes(value.titleEffort)))throw Error('运行偏好无效，原文件已保留');
  const result:RuntimePreferences={thinkingEnabled:value.thinkingEnabled,autoCompactionEnabled:value.autoCompactionEnabled};
  // Settings.kt: missing or unrecognised values retain the previous selection.
  if(value.startupConversationMode==='new_conversation'||value.startupConversationMode==='resume_last'){
    result.startupConversationMode=value.startupConversationMode;
  }
  if(value.defaultEffort!==undefined)result.defaultEffort=value.defaultEffort;
  if(value.backgroundCompaction!==undefined)result.backgroundCompaction=value.backgroundCompaction;
  if(value.compactionModel!==undefined)result.compactionModel=value.compactionModel;
  if(value.compactionEffort!==undefined)result.compactionEffort=value.compactionEffort;
  if(value.startPercent!==undefined)result.startPercent=Math.min(80,Math.max(30,value.startPercent));
  if(value.keepRecentTurns!==undefined)result.keepRecentTurns=Math.min(10,Math.max(1,value.keepRecentTurns));
  if(value.titleEnabled!==undefined)result.titleEnabled=value.titleEnabled;
  if(value.assistantModel!==undefined)result.assistantModel=value.assistantModel;
  if(value.assistantEffort!==undefined)result.assistantEffort=value.assistantEffort;
  if(value.titleModel!==undefined)result.titleModel=value.titleModel;
  if(value.titleEffort!==undefined)result.titleEffort=value.titleEffort;
  return result;
}
export class RuntimePreferencesRepository {
  private value = defaultRuntimePreferences(); private loading: Promise<void> | null = null; private tail: Promise<void> = Promise.resolve();
  constructor(private storage: RuntimePreferencesStorage, private changed: () => void = () => {}) {}
  snapshot(): RuntimePreferences { return { ...this.value }; }
  load(): Promise<void> {
    if (!this.loading) this.loading = (async () => {
      const raw = await this.storage.read();
      if (raw) {
        let value:RuntimePreferences;
        try { value=JSON.parse(raw); } catch (_) { throw Error('运行偏好损坏，原文件已保留'); }
        this.value=validated(value);
      }
      this.changed();
    })().catch(e => { this.loading = null; throw e; });
    return this.loading;
  }
  update(patch: Partial<RuntimePreferences>): Promise<void> {
    const run = this.tail.then(async () => {
      await this.load(); const next=validated({...this.value,...patch});
      await this.storage.write(JSON.stringify(next)); this.value=next; this.changed();
    });
    this.tail=run.catch(()=>{});return run;
  }
}

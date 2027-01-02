// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/model/AgentContextSession.kt,
// ui/app/AgentAppState.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { Conversation,ConversationRepository,conversationContext,redactSecrets } from '../../conversations';
import { ProfileRepository } from '../../profiles';
import { HttpTransport,modelEndpoint } from '../../model';
import { RuntimePreferencesRepository } from '../../eta/runtimePreferences';
import { compactFoundationHistory,etaRequestMessages } from '../../eta/protocol/foundationProviderBridge';
import { contextSnapshot,CompactionStats } from '../../eta/model/conversation';
import { transcript } from '../../eta/context/conversationWireCodec';
import { stripArchiveHeader,splitRetainedSummary,RetainedSummary,fitRetained } from '../../eta/context/criticalContext';
import { decodeContextSnapshot } from '../../eta/context/agentContextSession';
import { auxiliaryModels,auxiliarySettings } from './conversationTitle';
import { RunControl } from '../../types';

interface RunningCompaction {manual:boolean;cancel:()=>void}
export type CompactionPhase='manual'|'background'|'saved'|'';
export interface SummaryDetails extends RetainedSummary,CompactionStats {covered:number}
export function summaryDetails(chat?:Conversation):SummaryDetails{
  const snapshot=decodeContextSnapshot(chat?.modelCheckpoint?.snapshot);
  const record=snapshot?.messages.slice().reverse().find(m=>m.contextSummary);
  const text=stripArchiveHeader(record?.content||'').trim();
  const count=record?.compactedUserTurns||snapshot?.coveredUserTurns||0;
  const parsed=splitRetainedSummary(text);
  if(snapshot?.retainedBlock)parsed.lines=splitRetainedSummary(snapshot.retainedBlock).lines;
  return {...parsed,...snapshot?.compactionStats,covered:Number.isSafeInteger(count)&&count>0?count:0};
}
export function savedSummary(chat?:Conversation):string{
  return summaryDetails(chat).body;
}
export class ChatCompactions {
  private pending=new Map<string,RunningCompaction>();
  constructor(private chats:ConversationRepository,private profiles:ProfileRepository,
    private preferences:RuntimePreferencesRepository,private transport:()=>HttpTransport,
    private uuid:()=>string,private changed:()=>void){}
  phase(chat?:Conversation):CompactionPhase{
    if(!chat)return '';
    const record=this.pending.get(chat.id);
    return record?record.manual?'manual':'background':chat.modelCheckpoint?'saved':'';
  }
  cancel(id?:string):void{
    for(const [key,run] of this.pending)if(id===undefined||id===key)run.cancel();
  }
  canCompact(chat:Conversation|undefined):boolean{
    return !!chat&&chat.mode==='chat'&&!this.pending.has(chat.id)&&
      chat.turns[chat.turns.length-1]?.status==='completed'&&
      chat.modelCheckpoint?.sourceTurnIds.length!==chat.turns.length;
  }
  async run(id:string,manual:boolean):Promise<void>{
    const ready=this.chats.prepareHistory(id);
    if(ready)await ready;
    const source=this.chats.get(id);
    if(!source||!this.canCompact(source))return;
    const prefs=this.preferences.snapshot(),last=source.turns[source.turns.length-1],window=last.contextUsageSource?.contextWindow;
    const keep=manual?0:prefs.keepRecentTurns??4;
    if(!manual){
      if(!prefs.autoCompactionEnabled||prefs.backgroundCompaction===false||!window||!last.usage||
        last.contextUsageSource?.profileId!==source.profileId||last.usage.input<window*(prefs.startPercent??60)/100||
        last.usage.input>=window*0.85||source.turns.length<=keep)return;
    }
    const models=auxiliaryModels(this.profiles.document.profiles);
    const custom=manual?undefined:models.find(m=>m.key===prefs.compactionModel);
    const target=custom||models.find(m=>m.profile.id===source.profileId&&m.model===(source.preferredModel||last.modelLabel));
    if(!target){if(manual)throw Error('请先选择可用的对话模型');return;}
    const history=conversationContext(source,window??null).messages;
    if(!manual&&history.filter(m=>m.role==='user').length<=keep)return;
    const operationId=this.uuid(),control=new RunControl(),io=this.transport();
    const cancel=()=>{control.stop();io.cancel();};
    this.pending.set(id,{manual,cancel});this.changed();
    const timer=setTimeout(cancel,90000);
    try{
      const settings=await auxiliarySettings(this.profiles,prefs,target,custom?prefs.compactionEffort:source.reasoningOverride);
      control.check();
      const base=modelEndpoint(settings).replace(/\/chat\/completions$/,'');
      const started=Date.now();
      const secrets=[settings.apiKey,...Object.values(settings.extraHeaders||{})];
      const previous=summaryDetails(source);
      let output:number|undefined,retainedBlock='',prompt=0,cached=0;
      const candidate=await compactFoundationHistory(settings,base,io,history,control,operationId,keep,usage=>{
        if(usage.outputTokens&&usage.outputTokens>0)output=usage.outputTokens;
        if(usage.inputTokens&&usage.inputTokens>0)prompt=usage.inputTokens;
        if(usage.cachedTokens&&usage.cachedTokens>0)cached=usage.cachedTokens;
      },{previous:previous.lines,store:(lines,budget)=>{
        retainedBlock=fitRetained(lines.filter(line=>redactSecrets(line,secrets)===line),budget);
      }});
      const elapsed=Date.now()-started;
      const messages=transcript(etaRequestMessages(candidate)).map(m=>({...m,content:redactSecrets(m.content,secrets)}));
      const snapshot=contextSnapshot(operationId,messages);
      if(retainedBlock&&keep>0)snapshot.retainedBlock=retainedBlock;
      snapshot.compactionStats={tokensBefore:last.usage?.total,summaryTokens:output,llmMs:elapsed>0?elapsed:undefined};
      const recorded=previous.costs;
      if(prompt||output){
        const count=(recorded?.count||0)+1;
        snapshot.compactionStats.costs={count,archiveId:'fold-'+count,prompt,cached:Math.min(prompt,cached),
          total:(recorded?.total||0)+prompt+(output||0)};
      }else if(recorded)snapshot.compactionStats.costs=recorded;
      snapshot.consumedUserTurns=history.reduce((n,m)=>n+(m.role==='user'?1:0)+(m._eta_compacted_users||0),0);
      snapshot.coveredUserTurns=messages.reduce((n,m)=>n+m.compactedUserTurns,0);
      if(!messages.some(m=>m.contextSummary))throw Error('未能整理摘要');
      await this.chats.saveCompletedCheckpoint(source,snapshot,()=>control.check());
    }finally{
      clearTimeout(timer);this.pending.delete(id);this.changed();
    }
  }
}

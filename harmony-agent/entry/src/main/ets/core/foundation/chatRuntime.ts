import { referenceHistoryTool } from '../pang/chat/referenceHistory53';
import type { ReferenceSubmission } from '../pang/chat/referenceTurn53';
// Harmony adapter for app/src/main/kotlin/io/github/mangi/eta/agent/model/AgentLoop.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { manualStopReason } from '../pang/chat/stoppedNoticePresentation';
import { RuntimePreferences, defaultRuntimePreferences } from '../eta/runtimePreferences';
import { modelRoute } from '../eta/catalogRouting';
import { foundationReasoningConfig } from '../eta/foundationReasoningConfig';
// Ported runtime bridge from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentRunStore.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationRunProjection } from '../eta/foundationRunProjection';
import { AgentChatMessageUi } from '../eta/model/conversation';
import { ConversationRepository, MAX_ACTIVE_CHAT_RUNS, redactSecrets } from '../conversations';
import { storyGuidance,storyProjection } from '../pang/library/story';
import { directoryGuide, ProjectDirectory } from '../pang/library/projectDirectory';
import { projectGuidance } from '../eta/presentation/localProjects';
import { ConversationRun } from '../conversationRun';
import { ProfileRepository, modelCatalog } from '../profiles';
import { modelNetworkFailure, ModelNotConnected } from '../pang/model/networkFailure';
import { HttpTransport, OpenAIClient } from '../model';
import { AgentLoop, CHAT_PROMPT } from '../loop';
import { PHONE_OFF_HINT, PHONE_PROMPT } from '../pang/phone/phoneTools';
import { quickModel } from '../pang/phone/quickModel';
import type { PhoneWork } from '../pang/phone/phoneWork';
import { ChatDevice, RunEvent } from '../types';
import type { AttachmentInput } from '../pang/media/chatAttachments';
import { MemoryForChat } from '../eta/memory/memoryChat';
import { ChatTools, chatToolNames, combineChatTools } from './chatTools';
import { DiagnosticLog } from '../diagnostics';
import { implementedProtocol } from '../eta/protocol/foundationProviderBridge';

import { ChatRetryTransport, RetryTick } from '../pang/chat/retryCountdown';
import type { HomeCompletion } from '../pang/shell/homeCompletion';
interface CompactionFailure {reason?:string;size?:number;limit?:number}
export interface ChatActivity {
  compactionFailure?:CompactionFailure;
  firstPublishedAtElapsedMs?:number;
  retry?:RetryTick;lastTool?:string;profileId?:string;
  rewriteTarget?:string;
  plan?:import('../pang/chat/planTool').PlanProgress;
  id: string; conversationId: string; text: string; model: string;
  reply: string; reasoning: string; phase: string; error: string; active: boolean;
}
interface ChatPreferences extends RuntimePreferences { completionReview?: boolean; }
interface Execution { retry?:ChatRetryTransport;activity: ChatActivity; run: ConversationRun; done: Promise<void>; admitted:Promise<void>; projection:FoundationRunProjection; stoppedByUser:boolean; acceptsSupplement?:boolean; transport?:LifecycleTextTransport }

/** A text run may finish a request it already issued, but cannot start another while hidden.
 * This guard deliberately preserves the optional streaming capability and transport cancellation.
 * It does not retry, keep the device awake, or authorize any non-chat tool.
 */
class LifecycleTextTransport implements HttpTransport {
  private pending = 0;
  private attempts=0;
  unsent=false;
  private expire:()=>boolean=()=>false;
  checkAfterResume():void { this.expire(); }
  get?: HttpTransport['get'];
  stream?: HttpTransport['stream'];
  constructor(private inner: HttpTransport, private mayStart: () => boolean, private elapsed:()=>number=Date.now) {
    const get = inner.get, stream = inner.stream;
    if (get) this.get = (url, headers) => this.issue(() => get.call(inner, url, headers));
    if (stream) this.stream = (url, headers, body, onChunk, onStatus) =>
      this.issue(touch => stream.call(inner,url,headers,body,
        part=>touch()?onChunk(part):false,code=>{if(touch())onStatus?.(code);}),300000);
  }
  get inFlight(): boolean { return this.pending > 0; }
  post(url: string, headers: Record<string,string>, body: string): Promise<string> {
    return this.issue(() => this.inner.post(url, headers, body));
  }
  cancel(): void { this.inner.cancel(); }
  private async issue<T>(request: (touch:()=>boolean) => Promise<T>, idleMs=60000): Promise<T> {
    if (!this.mayStart()) throw Error('助手在后台，未发起新的模型请求');
    this.pending++;
    const attempt=++this.attempts;
    this.unsent=false;
    let received=false;
    // NetworkKit owns the live timer. During OS suspension a late callback can
    // precede that timer, so check the very same idle deadline on every wake.
    let last=this.elapsed(),closed=false;
    let rejectExpired:(reason:Error)=>void=()=>{};
    const timeout=new Promise<never>((_,reject)=>{rejectExpired=reject;});
    const expire=():boolean=>{
      if(closed)return true;
      if(this.elapsed()-last<idleMs)return false;
      closed=true;
      rejectExpired(modelNetworkFailure(2300028));
      this.inner.cancel();
      return true;
    };
    this.expire=expire;
    const touch=():boolean=>{if(expire())return false;received=true;last=this.elapsed();return true;};
    try{
      const result=await Promise.race([timeout,request(touch)]);
      if(expire())throw modelNetworkFailure(2300028);
      return result;
    }catch(error){
      // Never mark a partial reply, continuation, retry, timeout or tool
      // follow-up as an unsent question, even if the last connection failed.
      this.unsent=attempt===1&&this.attempts===1&&!received&&error instanceof ModelNotConnected;
      throw error;
    }finally{
      closed=true;this.pending--;
      if(this.expire===expire)this.expire=()=>false;
    }
  }
}

/** 默认是纯文字聊天；给了 tools 才带工具，工具由各条线自己提供。 */
export class FoundationChatRuntime {
  private executions = new Map<string, Execution>();
  private foreground = true;
  constructor(private chats: ConversationRepository, private profiles: ProfileRepository,
    private transport: () => HttpTransport, private uuid: () => string, private changed: () => void,
    private diagnostics?: DiagnosticLog, private clock:()=>number=()=>0,
    private settled:(id:string,stoppedByUser:boolean,saved:boolean)=>Promise<void>=async()=>{},private preferences:()=>ChatPreferences=defaultRuntimePreferences,
    private tools:(conversationId:string)=>ChatTools|undefined|Promise<ChatTools|undefined>=()=>undefined,
    private takeSupplement:(id:string,runId:string)=>Promise<string>=async()=>'',
    private plotMemory:(characterId:string)=>Promise<string>=async()=>'',
    private skills:()=>string=()=>'',
    private children?:import('../pang/tools/subagents').Subagents,
    private memory?:(id:string,window:number|null,tools:boolean,characterId:string)=>Promise<MemoryForChat|undefined>,
    private projectDirectory?:ProjectDirectory) {}
  /** 手机操作；没有连接部件的安装包和预览不给。 */
  phone?:PhoneWork;
  /** 用户在这一轮里又补了一句，还没交给模型。 */
  pendingSupplement:(id:string)=>boolean=()=>false;
  /** 正拿着手机的那一轮离开 PANG 也接着做，别的照旧只在前台跑。 */
  private mayRun(id:string):boolean{return this.foreground||this.phone?.holds(id)===true;}
  acceptsSupplement(id:string):boolean{return Boolean(this.executions.get(id)?.acceptsSupplement&&this.active(id));}
  publishProgress(send:(row:import('../notices/chatNotifications').ChatProgress)=>void):void {
    for(const {activity:a} of this.executions.values()){
      const status=a.active?'running':this.chats.get(a.conversationId)?.turns.find(t=>t.id===a.id)?.status;
      send({id:a.id,conversationId:a.conversationId,phase:a.phase,status:!a.active&&(!status||status==='running')?'failed':status||'running'});
    }
  }
  activity(id: string): ChatActivity | undefined {
    const a=this.executions.get(id)?.activity;
    if(!a)return;
    const plan=a.active?this.chats.livePlan(id,a.id):undefined;
    return plan?{...a,plan}:{...a};
  }
  setCompactionFailure(id:string,turnId:string,failure?:CompactionFailure):void{
    const activity=this.executions.get(id)?.activity;
    if(!activity||activity.id!==turnId)return;
    activity.compactionFailure=failure;
    this.changed();
  }
  private completions=new Set<(notice:HomeCompletion)=>void>();
  observeCompletions(listener:(notice:HomeCompletion)=>void):()=>void{
    this.completions.add(listener);return ()=>this.completions.delete(listener);
  }
  retryNow(chat:string,id:string):boolean{
    const current=this.executions.get(chat);
    return !!(this.foreground&&chat===this.chats.selectedId&&current?.activity.active&&
      current.activity.retry?.id===id&&current.retry?.now(id));
  }
  activeCount(): number {return [...this.executions.values()].filter(e=>e.activity.active).length;}
  active(id?: string): boolean {
    return id ? Boolean(this.executions.get(id)?.activity.active) : [...this.executions.values()].some(e => e.activity.active);
  }
  start(conversationId: string, text: string, profileId: string, model: string, reviseFromTurnId = '',attachments?:AttachmentInput,queueId='',rewrite=false,deferUnsent=false,submission?:ReferenceSubmission): string {
    if (!this.foreground) throw new Error('请返回助手后发送');
    if (this.active(conversationId)) throw new Error('本会话正在回复，请先停止或等待完成');
    if ([...this.executions.values()].filter(e => e.activity.active).length >= MAX_ACTIVE_CHAT_RUNS) throw new Error('运行和等待中的任务已达上限，请等待完成或取消排队任务后再试');
    const conversation=this.chats.get(conversationId);
    if (!conversation) throw new Error('会话不存在');
    if (!text.trim()) throw new Error('请输入消息');
    const profile = this.profiles.document.profiles.find(p => p.id === profileId);
    if (!profile || profile.isEnabled===false || profile.metadata?.find(m=>m.id===model)?.enabled===false || !model.trim() || !modelCatalog(profile.models,profile.model).includes(model)) throw new Error('请先添加服务并选择模型');
    if(!implementedProtocol(profile.protocol))throw Error('鸿蒙版尚未接入此协议');
    const preferences=this.preferences();
    const snapshot = { ...modelRoute(profile,model), ...foundationReasoningConfig(profile,model,preferences,conversation.profileId===profileId&&conversation.preferredModel===model?conversation.reasoningOverride:undefined), model, extraHeaders: { ...profile.extraHeaders } };
    const projectRecord=this.chats.projectFor(conversation.projectId||'');
    const secrets: string[] = [];
    const activity: ChatActivity = { firstPublishedAtElapsedMs:this.clock(),profileId,...(rewrite?{rewriteTarget:reviseFromTurnId}:{}),id: queueId||this.uuid(), conversationId, text, model, reply: '', reasoning: '', phase: '正在准备', error: '', active: true };
    let loop: AgentLoop | undefined, stopped = false, admitted = false;
    let resolveAdmission:()=>void=()=>{},rejectAdmission:(error:Error)=>void=()=>{};
    const admission=new Promise<void>((resolve,reject)=>{resolveAdmission=resolve;rejectAdmission=reject;});
    void admission.catch(()=>{});
    const projection=new FoundationRunProjection(activity.id,this.clock,this.changed);
    const run = new ConversationRun(this.chats, {
      runId: activity.id, conversationId, text, modelLabel: model, profileId, mode: 'chat', references:submission?.references, secrets, reviseFromTurnId, rewrite, attachments:attachments?.keys,
      contextUsageSource:{profileId,contextWindow:typeof snapshot.contextWindow==='number'&&Number.isSafeInteger(snapshot.contextWindow)&&snapshot.contextWindow>0?snapshot.contextWindow:null},
      disconnected:()=>deferUnsent&&execution.transport?.unsent===true,
      onAdmitted:()=>{admitted=true;resolveAdmission();}
    }, (context, journal) => ({
      stop: () => { stopped = true; loop?.stop(); },
      run: async () => {
        // The user turn is durable before even the secret lookup or a network request begins.
        const apiKey = await this.profiles.key(profile); secrets.push(apiKey,...Object.values(snapshot.extraHeaders||{}));
        if (stopped) throw new Error('CANCELLED');
        const enabled=!rewrite&&profile.metadata?.find(m=>m.id===model)?.toolCall!==false;
        const provided=enabled?await this.tools(conversationId):undefined;
        if(stopped)throw new Error('CANCELLED');
        // A failed local memory read must not block the message or offer a write against an unknown version.
        const memory=await this.memory?.(conversationId,snapshot.contextWindow??null,enabled,conversation.story?.characterId||'').catch(()=>undefined);
        const local=memory?.tools?combineChatTools(provided?[provided,memory.tools]:[memory.tools]):provided;
        const character=conversation.story?storyGuidance(conversation.story,await this.plotMemory(conversation.story.characterId).catch(()=>''),
          context.messages,text,snapshot.contextWindow??undefined):'';
        if(stopped)throw new Error('CANCELLED');
        const project=projectGuidance(projectRecord)+await directoryGuide(projectRecord,this.projectDirectory).catch(()=>{
          this.diagnostics?.record('storage','project.directory.read','');return '';
        });
        if(stopped)throw new Error('CANCELLED');
        const guidance=[project,character,memory?.guidance,this.skills()].filter(Boolean).join('\n\n');
        if(guidance&&snapshot.systemPrompt?.trim())snapshot.systemPrompt=snapshot.systemPrompt.trim()+'\n\n'+guidance;
        const transport = new LifecycleTextTransport(this.transport(), () => this.mayRun(conversationId),this.clock);
        execution.transport = transport;
        const retry=new ChatRetryTransport(transport,activity.id,()=>!stopped&&activity.active&&this.mayRun(conversationId)&&
          activity.phase!=='正在整理上下文',value=>{
          if(value)activity.retry=value;else delete activity.retry;
          this.changed();
        },this.clock()===0?Date.now:this.clock,round=>this.chats.annotate(conversationId,activity.id,{retryRound:round}));
        execution.retry=retry;
        let childMessageId='';
        const base=enabled&&this.children?this.children.connect(conversationId,snapshot,this.profiles,
          ()=>new LifecycleTextTransport(this.transport(),()=>this.mayRun(conversationId)),
          ()=>conversation.turns.filter(t=>t.status==='completed').flatMap(t=>[
            ...(t.deletedUser?[]:[{role:'user' as const,content:t.request}]),
            ...(t.deletedAssistant?[]:[{role:'assistant' as const,content:t.reply}])
          ]),local,()=>childMessageId,secrets):local;
        const attached=enabled&&attachments?.tools?combineChatTools(base?[base,attachments.tools]:[attachments.tools]):base;
        const history=enabled&&submission?.selected.size?referenceHistoryTool(this.chats,conversationId,submission.selected):undefined;
        const joined=history?combineChatTools(attached?[attached,history]:[history]):attached;
        // 子智能体拿不到手机工具：同一时间只有这一轮能动手机。角色对话也不给。
        const phone=enabled&&!conversation.story?this.phone:undefined;await phone?.load();
        const hands=phone?.tools(conversationId,quickModel({runId:activity.id,profile,model,preferences,apiKey,
          transport:()=>new LifecycleTextTransport(this.transport(),()=>this.mayRun(conversationId)),interrupted:()=>this.pendingSupplement(conversationId)}));
        const tools=hands?combineChatTools(joined?[joined,hands]:[hands]):joined;
        if (stopped) throw new Error('CANCELLED');
        loop = new AgentLoop(new OpenAIClient({ ...snapshot, elapsedClock:this.clock, apiKey, screenshots: false, systemPrompt:snapshot.systemPrompt,sessionId:conversationId,providerId:profileId,contextCompaction:rewrite?undefined:{operationId:activity.id,onSnapshot:async checkpoint=>{if(stopped)throw Error('CANCELLED');const cleanCheckpoint={...checkpoint,messages:checkpoint.messages.map(m=>({...m,content:redactSecrets(m.content,secrets)}))};await this.chats.saveModelCheckpoint(conversationId,activity.id,cleanCheckpoint,()=>{if(stopped)throw Error('CANCELLED');});},onCompaction:event=>{
          if(stopped)return;
          activity.compactionFailure=event.phase==='failed'?{reason:event.reasonCode,size:event.size,limit:event.limit}:undefined;
          activity.phase=event.phase==='started'?'正在整理上下文':event.phase==='completed'?'上下文已整理':'上下文整理失败，保留原历史';this.diagnostics?.record('chat',activity.phase,event.reasonCode||'');this.changed();}} }, retry, tools?.definitions||[],storyProjection(conversation.story)),
          tools?.device||new ChatDevice(), (event: RunEvent) => {
            if (stopped) return;
            if(event.kind==='stream'||event.kind==='reasoning')delete activity.lastTool;
            if(event.kind==='tool'){
              activity.lastTool=event.toolName;
              execution.acceptsSupplement=true;
              childMessageId=event.toolName==='subagent'&&event.stepId?activity.id+'-tool-0-'+event.stepId:'';
            }
            const clean = redactSecrets(event.text, secrets);
            if (event.kind === 'stream') { activity.reply = clean; run.capture(clean); projection.update('TEXT',clean); }
            else if (event.kind === 'reasoning') { activity.reasoning = clean; run.capture(clean, true); projection.update('THINKING',clean); }
            else {
              activity.phase = clean;
              projection.step(event,redactSecrets(event.detail||'',secrets));
            }
            if(event.kind!=='stream'&&event.kind!=='reasoning')this.changed();
          }, { allowDevice: false, chatPrompt:hands?PHONE_PROMPT:phone?.available?CHAT_PROMPT+PHONE_OFF_HINT:undefined, completionReview:!rewrite&&preferences.completionReview, contextPrompt:guidance&&!snapshot.systemPrompt?.trim()?'\n\n'+guidance:'', attachments:attachments?.parts,
            takeSupplement:async()=>{
              execution.acceptsSupplement=false;
              if(stopped||!this.mayRun(conversationId))return '';
              return this.takeSupplement(conversationId,activity.id);
            },allowedTools: chatToolNames(tools?.definitions||[]), useModelWindow:true,contextTokens:snapshot.contextWindow??undefined,outputTokens:snapshot.maxOutputTokens??undefined,history: context.messages, omittedTurns: context.omittedTurns, journal });
        return loop.run(submission?submission.prompt(chatToolNames(tools?.definitions||[])):text);
      }
    }),this.clock);
    const execution: Execution = { activity, run, done: Promise.resolve(), admitted:admission, projection, stoppedByUser:false };
    this.executions.set(conversationId, execution); this.changed();
    const started = Date.now();
    // Only the model name, timing and size are logged; never the question or the reply.
    this.diagnostics?.record('chat', '开始回复', '模型 ' + model + ' · 流式 ' + (snapshot.streaming === false ? '关' : '开'));
    execution.done = Promise.resolve().then(async () => {
      try {
        activity.reply = await run.run(); projection.update('TEXT',activity.reply); activity.phase = '已完成';
        this.diagnostics?.record('chat', '回复完成', (Date.now() - started) + 'ms · ' + activity.reply.length + ' 字');
      } catch (e) {
        activity.error = redactSecrets(e instanceof Error ? e.message : '回复未完成', secrets); activity.phase = activity.error;
        this.diagnostics?.record('chat', '回复未完成', activity.error + ' · ' + (Date.now() - started) + 'ms · 已收到 ' + activity.reply.length + ' 字', 400);
      }
      finally {
        projection.finish();activity.active = false;
        await this.phone?.settled(conversationId,activity.id);
        if(!admitted)rejectAdmission(new Error(activity.error||'本轮未保存'));
        this.changed();
        const owner=this.chats.get(conversationId),turn=owner?.turns.find(t=>t.id===activity.id);
        if(owner&&!owner.archived&&turn&&!turn.waitingNetwork&&turn.status!=='running'&&turn.status!=='stopped'&&!execution.stoppedByUser){
          for(const listener of this.completions){
            try{listener({id:turn.id,title:owner.title,failed:turn.status!=='completed',desktop:false,target:owner.id});}catch(_){}
          }
        }
        if(!turn?.waitingNetwork)await this.settled(conversationId,execution.stoppedByUser,Boolean(turn&&turn.status!=='running'));
      }
    });
    return activity.id;
  }
  stop(id: string, reason = manualStopReason, byUser=true): void {
    const execution = this.executions.get(id);
    if (execution?.activity.active) { execution.stoppedByUser=execution.stoppedByUser||byUser; execution.activity.phase = '正在停止…'; execution.run.stop(reason); this.changed(); }
  }
  setForeground(value: boolean, continueCurrentText = false): void {
    this.foreground = value;
    if(value)for(const execution of this.executions.values()){
      if(execution.activity.active)execution.transport?.checkAfterResume();
    }
    this.phone?.foreground(value);
    if (!value) for (const [id, execution] of this.executions) {
      if (this.phone?.holds(id)) continue;
      // Only a text request already on the wire may continue. A pending secure-key
      // lookup, a between-request stage or a summary still stops conservatively.
      if (continueCurrentText && execution.transport?.inFlight && execution.activity.phase !== '正在整理上下文') continue;
      this.stop(id, '助手已进入后台，本轮停止；返回后可继续提问');
    }
  }
  async checkpointConversation(id:string):Promise<void>{
    const target=this.executions.get(id);
    if(target?.activity.active)await target.run.checkpointNow();
  }
  async checkpointActive(): Promise<void> {
    // A lifecycle checkpoint is durable best effort, not a keepalive guarantee.
    await Promise.all([...this.executions.values()].filter(e => e.activity.active).map(e => e.run.checkpointNow()));
  }
  async admitted(id:string):Promise<void>{const e=this.executions.get(id);if(!e)throw new Error('运行不存在');await e.admitted;}
  projection(id:string):AgentChatMessageUi[]{return this.executions.get(id)?.projection.messages()||[];}
  async idleConversation(id:string):Promise<void>{await this.executions.get(id)?.done;}
  async idle(): Promise<void> {
    let previous:Promise<void>[]=[];
    while(true){const pending=[...this.executions.values()].map(e=>e.done);if(pending.length===previous.length&&pending.every((p,i)=>p===previous[i]))return;previous=pending;await Promise.all(pending);}
  }
  forget(id: string): void { if (!this.active(id)) this.executions.delete(id); }
}

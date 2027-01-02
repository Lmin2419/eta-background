import { decodeReferences,encodeReferences } from './pang/chat/referenceTokens53';
import { ConversationChange, ConversationChangeResult, TrashIdentity, TrashRow, TrashedConversation,
  durableChatRows, changeConversations, trashConversations, updateTrash, separateTrash } from './pang/chat/conversationManagement';
// Harmony adapter for app/src/main/kotlin/io/github/mangi/eta/agent/model/AgentContextSession.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { CitationSource,normalizedSources } from './pang/chat/messageSources';
import { EtaMessageDefaults } from './eta/tokens';
import { copyTurnView, requestPreview, prepareTurnBodies, turnBodiesReady, releaseTurnBodies } from './eta/storage/runtimeMessagePages';
import { selectedMessageDeletion,DeleteSelectedResult } from './pang/data/selectedMessageDeletion';
import { LegacyContextCheckpoint, checkpointFor, parseLegacyCheckpoint, restoredCheckpointContext } from './eta/context/legacyContextCheckpoint';
import { encodeContextSnapshot } from './eta/context/agentContextSession';
import { AgentContextSnapshot, SystemNoticeCode } from './eta/model/conversation';
import { projectUri } from './pang/library/projectDirectory';
import { LocalProject, groupNameError, LocalProjectDeletionTarget, LocalProjectMoveDirection, LocalProjectOrderTarget, localProjectDeletionTarget, sameLocalProjectDeletionTarget, localProjectOrderTarget, sameLocalProjectOrderTarget, projectOrderAfterMove, parseLocalProjects, validLocalProjectName, validProjectInstructions } from './eta/presentation/localProjects';
import { localConversationTitle } from './eta/presentation/localConversationTitle';
import { addRevision, applyStoryReply, branchPoint, readRevision } from './pang/chat/replyActions';
import type { RoleplayReplyRevision } from './eta/model/runtimeProjection';
import { CharacterStory, parseStory } from './pang/library/story';
import { DataGate } from './dataGate';
import { ImportTextPreview } from './import/conversationPreview';
import { ImportLimits, planLocalTextImport } from './import/localConversationImport';
import { TokenUsage, TurnMetrics, detailedUsage, usageRow, sumUsage } from './usage';
import { validAttachment } from './pang/media/attachmentKeys';
import { planProgress,PlanProgress } from './pang/chat/planTool';
import { projectChatWidget,WidgetState } from './pang/shell/chatWidget';
import { chatStepName } from './toolSummary';
import { Message, RunEvent } from './types';
import { REASONING_EFFORTS, ReasoningEffort } from './eta/protocol/providerTypes';

export type ConversationMode = 'chat' | 'device';
export type TurnStatus = 'running' | 'completed' | 'stopped' | 'failed' | 'interrupted';
export type StepStatus = 'running' | 'completed' | 'failed' | 'interrupted';
export interface ChatStep { id: string; tool: string; status: StepStatus; startedAt: number; endedAt?: number; detail?:string; argsLength?:number }
export interface ContextUsageSource {profileId:string;contextWindow:number|null}
export interface ChatSupplement { id:string; text:string }
export interface ChatTurn {
  references?:string;
  // SQLite retains a private metadata anchor for an unpaired message. These
  // flags distinguish intentional absence from an incomplete/empty response.
  deletedUser?:boolean;deletedAssistant?:boolean;
  supplements?:ChatSupplement[];
  replyCandidates?:RoleplayReplyRevision;questionCandidates?:RoleplayReplyRevision;
  rewriteTarget?:string;rewriteInterrupted?:boolean;
  savingsModelName?:string;savingsDefaultModelId?:string;
  copiedTurn?:boolean;reviewFailures?:number;waitingNetwork?:boolean;retryRounds?:number[];
  id: string; request: string; reply: string; status: TurnStatus; mode: ConversationMode;
  sources?:CitationSource[];modelLabel: string; startedAt: number; endedAt?: number; steps: ChatStep[]; notice: string; reasoning?:string;reasoningSeconds?:number;revisionOf?:string;attachments?:string[];contextNote?:string;usage?:TokenUsage;metrics?:TurnMetrics;contextUsageSource?:ContextUsageSource;
}
export interface Conversation {
  story?:CharacterStory;
  modelCheckpoint?:LegacyContextCheckpoint;
  id: string; title: string; createdAt: number; updatedAt: number;
  profileId: string; mode: ConversationMode; turns: ChatTurn[]; preferredModel?:string; reasoningOverride?:ReasoningEffort; pinned?:boolean; archived?:boolean; pinnedAt?:number; archivedAt?:number; manualTitle?:boolean; projectId?:string;
}
export interface ConversationSummary { isCharacter?:boolean; projectId?:string; id: string; title: string; preview: string; updatedAt: number; count: number; pinned?:boolean; archived?:boolean }
export interface ConversationDocument { recentlyDeleted?:TrashedConversation[]; version: 1; selectedId: string; conversations: Conversation[]; projects?:LocalProject[] }
export interface CompletedLocalChatMetadata {
  conversationId:string;runId:string;title:string;mode:'chat';status:Exclude<TurnStatus,'running'>;
  startedAt:number|null;endedAt:number|null;
}
export interface ConversationStorage {
  read(): Promise<string>;
  write(value: string): Promise<void>;
  readDocument?(): Promise<ConversationDocument>;
  writeChanges?(before:ConversationDocument, after:ConversationDocument): Promise<void>;
  searchMessages?(query:string,codes:SystemNoticeCode[],check:()=>void):Promise<Set<string>|null>;
}
export interface ConversationContext { messages: Message[]; omittedTurns: number }
// Retain the 0.9 text-import contract for legacy callers with a whole-document
// writer. The Eta-backed repository has no conversation, turn or body limits.
/** @deprecated Compatibility settings for the whole-document 0.9 text adapter only. */
export const CHAT_LIMITS = { conversations:50, turns:200, steps:240, request:8000, reply:32000, document:2_000_000, context:48000, contextTurns:20 };
export const ETA_TEXT_IMPORT:ImportLimits = { title:Infinity, conversations:Infinity, turns:Infinity, request:Infinity, reply:Infinity };
export const TOOL_LABELS: Record<string,string> = {
  update_plan:'计划清单',browser_batch:'连续网页操作',browser_readable:'网页正文',browser_scroll:'滚动网页',
  skills_list_curated:'精选技能',skills_inspect_github:'查看 GitHub 技能',skills_install_from_github:'安装 GitHub 技能',
  skills_list:'已启用技能',skills_read:'读取技能',skills_read_resource:'读取技能资料',
  set_reminder:'设置系统提醒',list_reminders:'查看待办提醒',cancel_reminder:'撤销系统提醒',generate_image:'生成图片',subagent:'分身',
  open_known_app:'打开已知应用',browser_snapshot:'网页截图',apps_list:'已知应用',system_status:'系统状态',contact_pick:'选择联系人',calendar_draft:'日历草稿',location_once:'获取位置',browser_open:'浏览器导航',browser_read:'读取网页',browser_click:'网页点击',browser_input:'网页输入',delegate_analysis:'次模型分析',skill_read_resource:'技能资源',
  mcp_search_tools:'检索 MCP 工具',mcp_call_tool:'调用 MCP 工具',
  read_file:'读取附件',mcp_call:'MCP 工具',file_delete:'删除文件',file_list:'工作区文件',file_read:'读取文件',file_write:'保存文件',file_edit:'精确编辑',file_search:'搜索文件',memory_read:'读取记忆',memory_get:'读取记忆',character_memory_get:'读取剧情记忆',character_memory_write:'保存剧情记忆',memory_write:'保存记忆',time_now:'当前时间',web_fetch:'读取网页',web_search:'网页搜索',
  long_press:'长按位置',drag:'拖动对象',scroll:'滚动容器',wait_for:'等待目标',observe_screen:'观察页面', tap_element:'点击控件', tap:'点击位置', swipe:'滑动页面',
  input_text:'输入文字', back:'返回上一页', home:'返回桌面', launch_app:'打开应用', wait:'等待页面', unknown:'未识别的工具'
};
export function statusLabel(status: TurnStatus): string {
  return {running:'进行中',completed:'已完成',stopped:'已停止',failed:'未完成',interrupted:'已中断'}[status];
}
export function redactSecrets(text: string, secrets: string[]): string {
  for (const secret of secrets.filter(s => s.length > 0).sort((a,b) => b.length-a.length)) text = text.split(secret).join('[已隐藏密钥]');
  return text;
}
function clone<T>(value:T):T { return JSON.parse(JSON.stringify(value)); }
function isRecord(value:unknown):value is Record<string,unknown> { return Boolean(value) && typeof value==='object' && !Array.isArray(value); }
function string(value:unknown, max=Infinity):string {
  if (typeof value!=='string' || value.length>max) throw new Error('会话文件格式无效，已保留原文件');
  return value;
}
function parseContextUsageSource(value:unknown):ContextUsageSource{
  if(!isRecord(value)||typeof value.profileId!=='string'||!value.profileId||value.profileId.length>128||!(value.contextWindow===null||typeof value.contextWindow==='number'&&Number.isSafeInteger(value.contextWindow)&&value.contextWindow>0))throw Error('上下文用量来源无效，已保留原文件');
  return {profileId:value.profileId,contextWindow:value.contextWindow as number|null};
}
function time(value:unknown):number {
  if (typeof value!=='number' || !Number.isFinite(value) || value<0) throw new Error('会话时间无效，已保留原文件');
  return value;
}
function mode(value:unknown):ConversationMode {
  if (value!=='chat' && value!=='device') throw new Error('会话模式无效，已保留原文件');
  return value;
}
function uniqueId(value:unknown, ids:Set<string>):string {
  const id=string(value,128);
  if (!id || ids.has(id)) throw new Error('会话记录 ID 无效，已保留原文件');
  ids.add(id);return id;
}
export function parseConversationDocument(raw:string):ConversationDocument {
  let value:unknown;
  try {value=JSON.parse(raw);} catch (_) {throw new Error('会话文件损坏，已保留原文件');}
  return parseConversationValue(value);
}
export function parseConversationValue(value:unknown):ConversationDocument {
  if (!isRecord(value) || value.version!==1 || !Array.isArray(value.conversations)) throw new Error('不支持的会话文件，已保留原文件');
  const projects=parseLocalProjects(value.projects);
  const ids=new Set<string>();const conversations:Conversation[]=[];
  if(value.recentlyDeleted!==undefined&&!Array.isArray(value.recentlyDeleted))throw Error('最近删除记录无效');
  const removed=Array.isArray(value.recentlyDeleted)?value.recentlyDeleted:[];
  if(removed.some(c=>!isRecord(c)||c.deletedAt===undefined))throw Error('会话删除时间无效');
  for (const c of value.conversations.concat(removed)) {
    if (!isRecord(c) || !Array.isArray(c.turns)) throw new Error('会话格式无效，已保留原文件');
    const turns:ChatTurn[]=[]; const turnIds=new Set<string>();
    for (const t of c.turns) {
      if (!isRecord(t) || !Array.isArray(t.steps) || !['running','completed','stopped','failed','interrupted'].includes(String(t.status))) throw new Error('对话轮次无效，已保留原文件');
      const steps:ChatStep[]=[];const stepIds=new Set<string>();
      for (const s of t.steps) {
        if (!isRecord(s) || !['running','completed','failed','interrupted'].includes(String(s.status)) || typeof s.tool!=='string' || !Object.keys(TOOL_LABELS).includes(s.tool)) throw new Error('步骤格式无效，已保留原文件');
        const detail=s.detail===undefined?'':string(s.detail);
        const argsLength=s.argsLength;
        if(argsLength!==undefined&&(typeof argsLength!=='number'||!Number.isSafeInteger(argsLength)||argsLength<0||argsLength>Math.min(500,detail.length)))throw new Error('步骤摘要无效，已保留原文件');
        steps.push({id:uniqueId(s.id,stepIds),tool:s.tool,status:s.status as StepStatus,startedAt:time(s.startedAt),endedAt:s.endedAt===undefined?undefined:time(s.endedAt),detail,...(typeof argsLength==='number'?{argsLength}:{})});
      }
      let supplements:ChatSupplement[]|undefined;
      if(t.supplements!==undefined){
        if(!Array.isArray(t.supplements))throw Error('补充消息格式无效');
        const ids=new Set<string>();
        supplements=t.supplements.map(item=>{
          if(!isRecord(item))throw Error('补充消息格式无效');
          return {id:uniqueId(item.id,ids),text:string(item.text)};
        });
      }
      if(t.deletedUser!==undefined||t.deletedAssistant!==undefined){
        if(t.deletedUser!==undefined&&t.deletedUser!==true||t.deletedAssistant!==undefined&&t.deletedAssistant!==true||
          t.deletedUser&&t.deletedAssistant||t.mode!=='chat'||t.status!=='completed'||steps.length||
          t.deletedUser&&(t.request!==''||!t.reply||supplements?.length||Array.isArray(t.attachments)&&t.attachments.length)||
          t.deletedAssistant&&(t.reply!==''||!t.request||t.reasoning||t.usage||t.metrics||t.contextUsageSource))throw Error('消息缺失标记与内容不符');
      }
      const sources=t.deletedAssistant?[]:normalizedSources(t.sources);
      if(t.reasoningSeconds!==undefined&&(!t.reasoning||typeof t.reasoningSeconds!=='number'||!Number.isSafeInteger(t.reasoningSeconds)||t.reasoningSeconds<0))throw Error('思考用时无效');
      if(t.reviewFailures!==undefined&&(typeof t.reviewFailures!=='number'||!Number.isSafeInteger(t.reviewFailures)||
        t.reviewFailures<1||t.waitingNetwork))throw Error('复核记录无效');
      const retries=t.retryRounds;
      if(retries!==undefined&&(!Array.isArray(retries)||t.waitingNetwork||!retries.length||
        retries.some((round,i)=>!Number.isSafeInteger(round)||round<1||i>0&&round<=retries[i-1])))throw Error('重试记录无效');
      if(t.waitingNetwork!==undefined&&(t.waitingNetwork!==true||c.story||t.status!=='interrupted'||t.mode!=='chat'||
        !string(t.request).trim()||t.reply||steps.length||t.deletedUser||t.deletedAssistant||t.supplements||t.rewriteTarget))throw Error('待发送消息无效');
      if(t.rewriteTarget!==undefined&&(!c.story||t.status!=='running'||!turns.some(x=>x.id===t.rewriteTarget&&!x.deletedAssistant&&!!x.reply)))throw Error('角色改写目标无效');
      if((t.replyCandidates!==undefined||t.questionCandidates!==undefined)&&!c.story)throw Error('角色消息标识无效');
      const references=!t.deletedUser&&typeof t.references==='string'?encodeReferences(decodeReferences(t.references,string(t.request))):undefined;
      turns.push({...(references?{references}:{}),...(sources.length?{sources}:{}),...(t.replyCandidates!==undefined?{replyCandidates:readRevision(t.replyCandidates,string(t.reply))}:{}),
        ...(t.questionCandidates!==undefined?{questionCandidates:readRevision(t.questionCandidates,string(t.request))}:{}),
        ...(t.rewriteTarget!==undefined?{rewriteTarget:string(t.rewriteTarget,128)}:{}),
        ...(t.rewriteInterrupted===true?{rewriteInterrupted:true}:{}),
        ...(t.savingsModelName!==undefined?{savingsModelName:string(t.savingsModelName)}:{}),
        ...(t.savingsDefaultModelId!==undefined?{savingsDefaultModelId:string(t.savingsDefaultModelId)}:{}),
        ...(typeof t.reviewFailures==='number'?{reviewFailures:t.reviewFailures}:{}),
        ...(Array.isArray(retries)?{retryRounds:retries.slice()}:{}),
        ...(t.waitingNetwork===true?{waitingNetwork:true}:{}),
        ...(t.copiedTurn===true?{copiedTurn:true}:{}),
        ...(typeof t.reasoningSeconds==='number'?{reasoningSeconds:t.reasoningSeconds}:{}),...(t.deletedUser?{deletedUser:true}:{}),...(t.deletedAssistant?{deletedAssistant:true}:{}),...(supplements?{supplements}:{}),...(t.contextUsageSource!==undefined?{contextUsageSource:parseContextUsageSource(t.contextUsageSource)}:{}),id:uniqueId(t.id,turnIds),request:string(t.request),reply:string(t.reply),status:t.status as TurnStatus,
        mode:mode(t.mode),modelLabel:string(t.modelLabel),startedAt:time(t.startedAt),endedAt:t.endedAt===undefined?undefined:time(t.endedAt),steps,notice:string(t.notice),reasoning:t.reasoning===undefined?'':string(t.reasoning),revisionOf:t.revisionOf===undefined?'':string(t.revisionOf,128),...usageRow(t.usage,t.metrics),contextNote:t.contextNote===undefined?'':string(t.contextNote),attachments:Array.isArray(t.attachments)?t.attachments.map(n=>string(n,128)).slice(0,t.attachments.every(n=>typeof n==='string'&&validAttachment(n))?t.attachments.length:5):[]});
    }
    if(c.reasoningOverride!==undefined&&(!REASONING_EFFORTS.includes(c.reasoningOverride as ReasoningEffort)||!c.profileId||!c.preferredModel))throw Error('会话思考档位无效，已保留原文件');
    if ((c.pinned!==undefined && typeof c.pinned!=='boolean') || (c.archived!==undefined && typeof c.archived!=='boolean')) throw new Error('会话列表标记无效，已保留原文件');
    if (c.manualTitle!==undefined && typeof c.manualTitle!=='boolean') throw new Error('会话名称标记无效，已保留原文件');
    if(c.projectId!==undefined&&(typeof c.projectId!=='string'||!projects?.some(project=>project.id===c.projectId)))throw Error('会话项目标记无效，已保留原文件');
    conversations.push({
      ...(c.deletedAt!==undefined?{deletedAt:time(c.deletedAt)}:{}),
      ...(c.pinned===true&&c.pinnedAt!==undefined?{pinnedAt:time(c.pinnedAt)}:{}),
      ...(c.archived===true&&c.archivedAt!==undefined?{archivedAt:time(c.archivedAt)}:{}),
      ...(c.story!==undefined?{story:parseStory(c.story)}:{}),...(c.projectId!==undefined?{projectId:c.projectId as string}:{}),...(c.manualTitle!==undefined?{manualTitle:c.manualTitle as boolean}:{}),...(c.pinned!==undefined?{pinned:c.pinned as boolean}:{}),...(c.archived!==undefined?{archived:c.archived as boolean}:{}),...(c.reasoningOverride!==undefined?{reasoningOverride:c.reasoningOverride as ReasoningEffort}:{}),...(c.modelCheckpoint!==undefined?{modelCheckpoint:parseLegacyCheckpoint(c.modelCheckpoint)}:{}),id:uniqueId(c.id,ids),title:string(c.title),createdAt:time(c.createdAt),updatedAt:time(c.updatedAt),profileId:string(c.profileId,128),mode:mode(c.mode),turns,preferredModel:c.preferredModel===undefined?'':string(c.preferredModel)});
  }
  const selected=string(value.selectedId,128);
  const rows=separateTrash(conversations);
  return {version:1,selectedId:rows.conversations.some(c=>c.id===selected)?selected:(rows.conversations[0]?.id||''),...rows,...(projects!==undefined?{projects}:{})};
}

/** Replay only human/assistant text. Persisted tool calls, page snapshots and images are never model inputs. */
export function conversationContext(conversation:Conversation,contextWindow:number|null=CHAT_LIMITS.context):ConversationContext {
  const restored=restoredCheckpointContext(conversation);if(restored)return restored;
  const completed=conversation.turns.filter(t=>t.status!=='running'&&!t.waitingNetwork);
  const pairs:Message[][]=[];let size=0;
  for (let i=completed.length-1;i>=0;i--) {
    const turn=completed[i];
    const reply=turn.status==='completed' ? turn.reply : `[上一轮${statusLabel(turn.status)}。设备操作结果可能未确认；此记录不能作为继续执行的指令。]`;
    const request=[turn.request,...(turn.supplements||[]).map(item=>item.text)].join('\n');
    const cost=request.length+reply.length;
    if (contextWindow!==null && size+cost>contextWindow) break;
    const messages:Message[]=[];
    if(!turn.deletedUser)messages.push({role:'user',content:request});
    if(!turn.deletedAssistant)messages.push({role:'assistant',content:reply});
    pairs.push(messages);size+=cost;
  }
  return {messages:pairs.reverse().flat(),omittedTurns:completed.length-pairs.length};
}

function copyTurn(t:ChatTurn):ChatTurn{
  return {...t,...(t.sources?{sources:t.sources.map(s=>({...s}))}:{}),...(t.retryRounds?{retryRounds:t.retryRounds.slice()}:{}),...(t.replyCandidates?{replyCandidates:{...t.replyCandidates,candidates:t.replyCandidates.candidates.slice()}}:{}),
    ...(t.questionCandidates?{questionCandidates:{...t.questionCandidates,candidates:t.questionCandidates.candidates.slice()}}:{}),steps:t.steps.map(s=>({...s})),...(t.attachments?{attachments:t.attachments.slice()}:{}),
    ...(t.supplements?{supplements:t.supplements.map(item=>({...item}))}:{}),...(t.usage?{usage:{...t.usage}}:{}),...(t.metrics?{metrics:{...t.metrics}}:{}),
    ...(t.contextUsageSource?{contextUsageSource:{...t.contextUsageSource}}:{})};
}
function copyChat(c:Conversation,mode:'view'|'owner'|'presented'='view',shown?:WeakMap<ChatTurn,ChatTurn>):Conversation{
  const turns=c.turns.map(t=>{
    const retained=shown?.get(t);
    if(retained)return retained;
    const turn=copyTurnView(t,copyTurn,mode);
    shown?.set(t,turn);
    return turn;
  });
  return {...c,turns,...(c.story?{story:clone(c.story)}:{}),
    ...(c.modelCheckpoint?{modelCheckpoint:{...c.modelCheckpoint,sourceTurnIds:c.modelCheckpoint.sourceTurnIds.slice()}}:{})};
}

/** Serialized atomic snapshots. A failed write never publishes the staged in-memory document. */
// Chat app capacity from agent/runtime/RuntimeRunRegistry.kt @ bc970716.
// The generic single-writer store still requires hosts to opt into parallel runs.
export const MAX_ACTIVE_CHAT_RUNS=8;
export class ConversationRepository {
  private state:ConversationDocument={version:1,selectedId:'',conversations:[]};
  private durable:ConversationDocument=this.state;
  private tail:Promise<void>=Promise.resolve();
  private loaded=false;
  private committedRevision=0;
  /** In-memory identity of the committed document, independent of wall clock. */
  get contentRevision():number{return this.committedRevision;}
  private skipEmpty=false;
  /** 标题是模型起的（不是用户改的）。和安卓一样只记在内存里。 */
  private generatedTitles=new Set<string>();
  private hasAttachments:(id:string)=>boolean=()=>false;
  useEtaEmptyConversationPolicy(hasAttachments:(id:string)=>boolean=()=>false):void{this.skipEmpty=true;this.hasAttachments=hasAttachments;}
  constructor(private storage:ConversationStorage,private id:()=>string,private now:()=>number=Date.now,private changed:()=>void=()=>{},private concurrentLimit=1,private gate?:DataGate) {}
  snapshot():ConversationDocument{return {version:1,selectedId:this.state.selectedId,...(this.state.projects?{projects:this.state.projects.map(p=>({...p}))}:{}),conversations:this.state.conversations.map(c=>copyChat(c))};}
  /** Only the index is synchronous. Callers needing a full transcript or an
   * earlier window first resolve its bodies without changing the selection. */
  historyReady(id:string):boolean{
    const chat=this.state.conversations.find(row=>row.id===id);
    return !!chat&&turnBodiesReady(chat.turns);
  }
  prepareHistory(id:string,count?:number):Promise<void>|undefined {
    const turns=this.state.conversations.find(c=>c.id===id)?.turns;
    return turns?prepareTurnBodies(count===undefined?turns:turns.slice(-count)):undefined;
  }
  async readHistory(id:string,count?:number):Promise<Conversation|undefined> {
    const chat=this.state.conversations.find(c=>c.id===id);
    if(!chat)return undefined;
    const turns=count===undefined?chat.turns:chat.turns.slice(-count);
    const load=prepareTurnBodies(turns);
    if(load)await load;
    if(!this.state.conversations.includes(chat))throw Error('会话消息已更新，请重新打开');
    return copyChat({...chat,turns});
  }
  prepareSnapshot():Promise<void>|undefined{
    // Large exports and gallery scans share the connection with active
    // chats. Resolve one conversation at a time, even for thousands of IDs.
    const rows=this.state.conversations;
    for(let i=0;i<rows.length;i++){
      const first=prepareTurnBodies(rows[i].turns);
      if(first)return first.then(async()=>{
        for(let j=i+1;j<rows.length;j++){
          const next=prepareTurnBodies(rows[j].turns);
          if(next)await next;
        }
        if(this.state.conversations!==rows)throw Error('会话消息已更新，请重新打开');
      });
    }
    return undefined;
  }
  releaseEarlier(id:string):void{
    const chat=this.state.conversations.find(c=>c.id===id);
    if(chat&&!chat.turns.some(t=>t.status==='running'))releaseTurnBodies(chat.turns.slice(0,-EtaMessageDefaults.PageSize));
  }
  get textImportLimits():typeof ETA_TEXT_IMPORT{return this.storage.writeChanges?ETA_TEXT_IMPORT:CHAT_LIMITS;}
  get canSearchStorage():boolean{return !!this.storage.searchMessages;}
  searchMessages(query:string,codes:SystemNoticeCode[],check:()=>void):Promise<Set<string>|null>{
    return this.storage.searchMessages?.(query,codes,check)??Promise.resolve(null);
  }
  /** Copy on write. Untouched conversations and turns retain object identity so
   * a streaming update cannot accidentally dirty another conversation. */
  private edit(chatId?:string,turnId?:string):ConversationDocument {
    const conversations=this.state.conversations.map(chat=>{
      if(chatId!==chat.id)return chat;
      const turns=chat.turns.slice();
      if(turnId){
        const index=turns.findIndex(turn=>turn.id===turnId);
        if(index>=0)turns[index]=copyTurn(turns[index]);
      }
      return {...chat,turns};
    });
    return {...this.state,conversations,...(this.state.projects?{projects:this.state.projects.map(p=>({...p}))}:{})};
  }
  acceptCommitted(raw:string):void{this.acceptDocument(parseConversationDocument(raw));}
  acceptDocument(document:ConversationDocument):void{if(this.state.conversations.some(c=>c.turns.some(t=>t.status==='running')))throw new Error('请先停止任务');this.state={...document,conversations:document.conversations.map(c=>copyChat(c,'owner')),...(document.projects?{projects:document.projects.map(p=>({...p}))}:{})};this.durable=this.state;this.committedRevision++;this.loaded=true;this.changed();}
  async annotate(id:string,turnId:string,meta:{reviewFailures?:number;retryRound?:number;revisionOf?:string;attachments?:string[];contextNote?:string;usage?:TokenUsage;contextUsageSource?:ContextUsageSource}):Promise<void>{return this.queue(async()=>{const next=this.edit(id,turnId),c=this.find(next,id),turn=c.turns.find(t=>t.id===turnId);if(!turn)throw new Error('轮次不存在');if(meta.revisionOf)turn.revisionOf=meta.revisionOf;if(meta.attachments)turn.attachments=meta.attachments.slice();
    if(meta.reviewFailures!==undefined){
      if(turn.status!=='running'||!Number.isSafeInteger(meta.reviewFailures)||meta.reviewFailures<1||turn.reviewFailures)throw Error('复核记录无效');
      turn.reviewFailures=meta.reviewFailures;
    }
    if(meta.retryRound!==undefined){
      const rounds=turn.retryRounds||[];
      if(turn.status!=='running'||!Number.isSafeInteger(meta.retryRound)||meta.retryRound<=(rounds[rounds.length-1]||0))throw Error('重试记录无效');
      turn.retryRounds=[...rounds,meta.retryRound];
    }
    if(meta.usage){
      // The per-turn counters may accumulate multiple replies. A context-window comparison
      // requires one actual text response with its initiating source, not that aggregate.
      if(!turn.usage&&meta.contextUsageSource&&turn.status==='running'&&turn.mode==='chat'&&meta.contextUsageSource.profileId===c.profileId)turn.contextUsageSource=parseContextUsageSource(meta.contextUsageSource);else delete turn.contextUsageSource;
      const measured=usageRow(sumUsage(detailedUsage(turn),meta.usage));
      turn.usage=measured.usage;
      if(measured.metrics)turn.metrics=measured.metrics;
    }if(meta.contextNote)turn.contextNote=meta.contextNote;await this.commit(next);});}
  conversationIds():string[]{return this.state.conversations.map(c=>c.id);}
  hasRunningTurn():boolean{return this.state.conversations.some(c=>c.turns.some(t=>t.status==='running'));}
  hasRun(id:string,run:string):boolean{
    return this.state.conversations.find(c=>c.id===id)?.turns.some(t=>t.id===run||t.supplements?.some(s=>s.id===run))??false;
  }
  modelBinding(id:string):{profileId:string;preferredModel?:string}|undefined{
    const c=this.state.conversations.find(c=>c.id===id);
    return c?{profileId:c.profileId,preferredModel:c.preferredModel}:undefined;
  }
  get selectedId():string {return this.state.selectedId;}
  get(id:string,presented=false,shown?:WeakMap<ChatTurn,ChatTurn>):Conversation|undefined {
    const c=this.state.conversations.find(c=>c.id===id);
    return c?copyChat(c,presented?'presented':'view',presented?shown:undefined):undefined;
  }
  /** One read-only presentation per selected history window. The repository
   * replaces edited turns on commit, so identity retains only untouched
   * views. Dropping this reader releases any earlier bodies it presented.
   * Editing, retry, export and ordinary get() always take separate copies. */
  createChatView(id:string):()=>Conversation|undefined {
    const shown=new WeakMap<ChatTurn,ChatTurn>();
    return ()=>this.get(id,true,shown);
  }
  livePlan(id:string,runId:string):PlanProgress|undefined{
    const chat=this.state.conversations.find(c=>c.id===id);
    const turn=chat?.turns[chat.turns.length-1];
    return turn&&turn.status==='running'&&turn.id===runId?planProgress(turn.steps):undefined;
  }
  widgetState(active:(id:string)=>boolean,configured:boolean):WidgetState{
    return projectChatWidget(this.state.conversations,active,configured);
  }
  list(query='',scope:'all'|'active'|'archived'='all'):ConversationSummary[] {
    const q=query.trim().toLocaleLowerCase();
    return this.state.conversations.filter(c=>!this.skipEmpty||c.turns.length>0||this.hasAttachments(c.id)).filter(c=>scope==='all'||Boolean(c.archived)===(scope==='archived')).filter(c=>!q || c.title.toLocaleLowerCase().includes(q) || c.turns.some(t=>(t.request+'\n'+t.reply).toLocaleLowerCase().includes(q)))
      .map(c=>({...(c.story?{isCharacter:true}:{}),id:c.id,title:c.title,updatedAt:c.updatedAt,count:c.turns.length,preview:requestPreview(c.turns[c.turns.length-1])||'还没有消息',...(c.projectId?{projectId:c.projectId}:{}),...(c.pinned!==undefined?{pinned:c.pinned}:{}),...(c.archived!==undefined?{archived:c.archived}:{})}))
      .sort((a,b)=>Number(Boolean(a.archived))-Number(Boolean(b.archived)) || (!a.archived&&!b.archived?Number(Boolean(b.pinned))-Number(Boolean(a.pinned)):0) || b.updatedAt-a.updatedAt);
  }
  /** Retained local-model-marked terminal chat metadata, not proof of an
   * original execution (a user-selected own backup may restore old records).
   * Explicit text imports are not tasks. Never project prompt/reply/notice,
   * operation steps or model/provider identity; inspect only the local loaded state. */
  completedLocalChatMetadata():CompletedLocalChatMetadata[]|null {
    if(!this.loaded)return null;
    const rows:CompletedLocalChatMetadata[]=[];
    const known=(value:number|undefined):number|null=>typeof value==='number'&&Number.isSafeInteger(value)&&value>=0&&value<=8640000000000000?value:null;
    for(const c of this.state.conversations){
      if(c.mode!=='chat')continue;
      for(const turn of c.turns){
        if(turn.waitingNetwork||turn.copiedTurn)continue;
        // Local model admission requires a non-empty label; text imports
        // deliberately lack one and use the import timestamp, not a run time.
        if(turn.mode!=='chat'||turn.status==='running'||!turn.modelLabel.trim())continue;
        const startedAt=known(turn.startedAt);
        const end=turn.status==='interrupted'?null:known(turn.endedAt);
        // Without a valid start the recorded end cannot be trusted either.
        const endedAt=end!==null&&startedAt!==null&&end>=startedAt?end:null;
        rows.push({conversationId:c.id,runId:turn.id,title:c.title,mode:'chat',status:turn.status,startedAt,endedAt});
        // Maintain a bounded window, newest known completion first; unknown
        // times remain unknown and order ties keep stored traversal order.
        rows.sort((a,b)=>(b.endedAt??-1)-(a.endedAt??-1));
        if(rows.length>20)rows.pop();
      }
    }
    return rows;
  }
  // AgentAppState.withStoredConversations @ bc970716. Enter before awaiting
  // anything. An edit targeting the old document must never run after a restore.
  private maintenance=false;
  private outstandingWrites=0;
  async withStoredConversations<T>(work:()=>Promise<T>):Promise<T>{
    if(!this.loaded)throw Error('BACKUP_RUNTIME');
    if(this.maintenance||this.outstandingWrites)throw Error('BACKUP_PERSISTENCE');
    if(this.hasRunningTurn())throw Error('BACKUP_ACTIVE');
    this.maintenance=true;
    let release:(()=>void)|undefined;
    try{
      release=this.gate?.maintain();
      return await work();
    }finally{release?.();this.maintenance=false;}
  }
  async pendingWrites():Promise<void>{await this.tail;}
  private queue<T>(fn:()=>Promise<T>):Promise<T> {
    if(this.maintenance)return Promise.reject(Error('BACKUP_PERSISTENCE'));
    const release=this.gate?.enter();
    this.outstandingWrites++;
    const result=this.tail.then(fn);this.tail=result.then(()=>{},()=>{});
    return result.finally(()=>{this.outstandingWrites--;release?.();});
  }
  private async commit(next:ConversationDocument,previousDurable:ConversationDocument=this.durable):Promise<void> {
    const selected=next.conversations.find(c=>c.id===next.selectedId);
    if(selected){
      const ready=prepareTurnBodies(selected.turns.slice(-EtaMessageDefaults.PageSize));
      if(ready)await ready;
    }
    // Import preserves even previously persisted empty records, while the normal
    // new-chat policy still excludes never-saved empty drafts.
    const previousIds=new Set(previousDurable.conversations.filter(c=>!c.turns.length).map(c=>c.id));
    const durable=this.skipEmpty?{...next,conversations:next.conversations.filter(c=>c.turns.length>0||this.hasAttachments(c.id)||previousIds.has(c.id))}:next;
    if(!durable.conversations.some(c=>c.id===durable.selectedId))durable.selectedId=
      durable.conversations.some(c=>c.id===previousDurable.selectedId)?previousDurable.selectedId:durable.conversations[0]?.id||'';
    if(this.storage.writeChanges)await this.storage.writeChanges(this.durable,durable);
    else await this.storage.write(JSON.stringify(durable));
    this.durable=durable;this.state=next;this.committedRevision++;
    try {this.changed();} catch (_) { /* View errors cannot roll back durable state. */ }
  }
  async load():Promise<number> {
    return this.queue(async()=>{
      if (this.loaded) throw new Error('会话仓库不能重复加载');
      const raw=this.storage.readDocument?'':await this.storage.read();
      const loaded=this.storage.readDocument?await this.storage.readDocument():raw?parseConversationDocument(raw):this.state;
      this.durable=loaded;
      for(const c of loaded.recentlyDeleted||[])this.changedAt=Math.max(this.changedAt,c.deletedAt);
      for(const c of loaded.conversations)this.changedAt=Math.max(this.changedAt,c.archivedAt||0);
      const next={...loaded,conversations:loaded.conversations.map(c=>c.turns.some(t=>t.status==='running')?
        {...c,turns:c.turns.map(t=>t.status==='running'?copyTurn(t):t)}:c)};
      let interrupted=0;
      for (const c of next.conversations) for (const t of c.turns) if (t.status==='running') {
        if(t.rewriteTarget){
          const index=c.turns.findIndex(old=>old.id===t.rewriteTarget);
          if(index<0)throw Error('角色改写目标无效');
          c.turns[index]={...copyTurn(c.turns[index]),rewriteInterrupted:true};
          c.turns=c.turns.filter(item=>item!==t);
          c.updatedAt=this.now();interrupted++;continue;
        }
        t.status='interrupted';t.endedAt=this.now();t.notice='上次运行已中断，未自动恢复操作。继续前请先确认手机当前状态。';
        for (const s of t.steps) if (s.status==='running') {s.status='interrupted';s.endedAt=this.now();}
        c.updatedAt=this.now();interrupted++;
      }
      if (interrupted) await this.commit(next); else {this.state=next;this.committedRevision++;}
      this.loaded=true;return interrupted;
    });
  }
  private requireLoaded():void {if (!this.loaded) throw new Error('会话尚未成功载入');}
  private find(next:ConversationDocument,id:string):Conversation {
    const c=next.conversations.find(c=>c.id===id);if(!c) throw new Error('会话不存在');return c;
  }
  private idle(c:Conversation):void {if(c.turns.some(t=>t.status==='running')) throw new Error('请先停止正在运行的任务');}
  /** AskSession.prepare archives only finished replies. Commit the new conversation,
   * all answers in ask order and the selection together, or keep the old chat. */
  openAskedConversation(selection:string,turns:{command:string;body:string}[],profileId:string,model:string):Promise<string>{
    return this.queue(async()=>{
      this.requireLoaded();
      if(!turns.length||turns.some(t=>!t.command.trim()||!t.body.trim()))throw Error('ASK_INVALID_TRANSCRIPT');
      const next=this.edit(),id=this.id(),at=this.now();
      const used=new Set<string>();
      for(const chat of next.conversations){used.add(chat.id);for(const row of chat.turns)used.add(row.id);}
      if(!id||used.has(id))throw Error('ASK_DUPLICATE');
      used.add(id);
      const title=turns[0].command.slice(0,64).replace(/[\uD800-\uDBFF]$/,'');
      const rows=turns.map((turn,i):ChatTurn=>{
        const turnId=this.id();
        if(!turnId||used.has(turnId))throw Error('ASK_DUPLICATE');
        used.add(turnId);
        return {id:turnId,request:turn.command+(i||!selection?'':'\n\n'+selection),reply:turn.body,status:'completed',
          mode:'chat',modelLabel:model,startedAt:at+i,endedAt:at+i,steps:[],notice:''};
      });
      next.conversations.push({id,title,createdAt:at,updatedAt:at+rows.length-1,profileId,mode:'chat',preferredModel:model,turns:rows});
      next.selectedId=id;
      await this.commit(next);
      return id;
    });
  }
  /** Append a scheduler result without changing the current conversation.
   * A deleted destination gets a fresh archive, never the selected chat. */
  appendScheduledResult(existing:string,title:string,profileId:string,model:string,request:string,reply:string,at:number):Promise<string>{
    return this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(existing),now=this.now();
      let chat=next.conversations.find(c=>c.id===existing);
      if(!chat){
        chat={id:this.id(),title,manualTitle:true,createdAt:at,updatedAt:now,profileId,mode:'chat',
          archived:true,archivedAt:now,preferredModel:model,turns:[]};
        next.conversations.push(chat);
      }
      this.idle(chat);
      chat.turns.push({id:this.id(),request,reply,status:'completed',mode:'chat',modelLabel:model,
        startedAt:at,endedAt:now,steps:[],notice:''});
      chat.updatedAt=now;
      await this.commit(next);return chat.id;
    });
  }
  async create(profileId='',requestedMode:ConversationMode='chat',story?:CharacterStory,preferredModel='',greeting=''):Promise<string> {
    return this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(),id=this.id(),now=this.now();
      if(story&&(requestedMode!=='chat'||profileId.length>128))throw Error('角色对话无效');
      // AgentAppState.startCharacterConversation stores an unpaired opening
      // line. Commit it with the selected conversation, with no synthetic user.
      const turns:ChatTurn[]=[];
      if(story&&greeting.trim())turns.push({id:'greeting-'+id,request:'',reply:greeting,deletedUser:true,status:'completed',
        mode:'chat',modelLabel:'',startedAt:now,endedAt:now,steps:[],notice:''});
      next.conversations.push({id,title:story?.characterName||'新会话',createdAt:now,updatedAt:now,profileId,mode:requestedMode,turns,
        ...(story?{story:parseStory(story),preferredModel}:{} )});next.selectedId=id;
      await this.commit(next);return id;
    });
  }
  /** Admit the already copied and persisted share as one selected draft. Never
   * overwrite another conversation's content or publish an unsaved new ID. */
  async admitShare(previous:string,id:string,profileId:string,model:string):Promise<void>{
    return this.queue(async()=>{
      this.requireLoaded();
      if(!this.skipEmpty||!this.hasAttachments(id)||this.state.selectedId!==previous)throw Error('分享草稿已变更');
      const next=this.edit();
      if(previous===id){
        const reused=this.find(next,id);
        if(reused.turns.length||reused.archived||reused.story)throw Error('分享草稿已变更');
      }else{

        if(!/^[a-zA-Z0-9_-]{1,128}$/.test(id)||next.projects?.some(p=>p.id===id)||
          next.conversations.some(c=>c.id===id||c.turns.some(t=>t.id===id)))throw Error('会话标识无效');
        const now=time(this.now());
        next.conversations.push({id,title:'新会话',createdAt:now,updatedAt:now,profileId,preferredModel:model,mode:'chat',turns:[]});
      }
      next.selectedId=id;
      await this.commit(next);
    });
  }
  /** Explicit local project compose, with the same empty-history policy as
   * normal PANG chat. No project file access, instructions or model execution. */
  async createInLocalProject(projectId:string,profileId='',preferredModel=''):Promise<string> {
    return this.queue(async()=>{
      this.requireLoaded();
      if(!this.skipEmpty)throw Error('空对话仅可在当前聊天流程中新建');
      if(!this.storage.writeChanges && this.state.conversations.length>=CHAT_LIMITS.conversations)throw Error('旧版文本存储最多保留 50 个会话');
      if(typeof projectId!=='string'||!projectId||!this.state.projects?.some(project=>project.id===projectId))throw Error('项目不存在');
      if(typeof profileId!=='string'||profileId.length>128||typeof preferredModel!=='string'||(preferredModel.length>0&&!profileId))throw Error('会话模型标记无效');

      const id=this.id(),now=time(this.now());
      if(typeof id!=='string'||!id||id.length>128||this.state.projects?.some(project=>project.id===id)||
        this.state.recentlyDeleted?.some(c=>c.id===id)||this.state.conversations.some(c=>c.id===id||c.turns.some(turn=>turn.id===id)))throw Error('无法分配会话标记');
      const next=this.edit();
      next.conversations.push({id,title:'新会话',createdAt:now,updatedAt:now,profileId,preferredModel,mode:'chat',turns:[],projectId});
      next.selectedId=id;
      // Preserve any previously persisted empty imports. The new draft remains
      // memory-only until the user explicitly submits the first turn.
      const previousDurable=this.skipEmpty?this.durable:undefined;
      await this.commit(next,previousDurable);
      return id;
    });
  }
  /** Explicitly confirmed local text import. One normal serialized durable
   * commit, no task admission, no credentials or model binding, no auto-send. */
  async appendImportedText(preview:ImportTextPreview,confirmed:boolean,onProgress?:(done:number)=>void,beforeWrite?:()=>Promise<void>):Promise<number>{
    if(confirmed!==true)throw new Error('请先确认本地导入');
    if(!beforeWrite&&this.hasRunningTurn())throw new Error('请先停止正在运行的任务');
    return this.withStoredConversations(async()=>{
      if(beforeWrite)await beforeWrite();
      const plan=planLocalTextImport(preview,this.textImportLimits);

      const next=this.edit(),used=new Set<string>();
      for(const c of next.conversations){used.add(c.id);for(const t of c.turns)used.add(t.id);}
      const fresh=():string=>{const id=this.id();if(typeof id!=='string'||!id||id.length>128||used.has(id))throw new Error('无法分配新的会话记录；没有修改历史');used.add(id);return id;};
      const now=this.now();
      if(!Number.isFinite(now)||now<0)throw new Error('本地时间无效；没有修改历史');
      let done=0,added=0;
      for(const item of plan){
        if(item.externalId&&used.has(item.externalId)){
          onProgress?.(++done);
          continue;
        }
        if(item.externalId)used.add(item.externalId);
        const createdAt=Math.min(item.createdAt??item.updatedAt??now,now);
        const updatedAt=Math.max(createdAt,Math.min(item.updatedAt??createdAt,now));
        const turns:ChatTurn[]=item.turns.map(turn=>({id:fresh(),request:turn.request,reply:turn.reply,
          status:turn.missingReply?'interrupted':'completed',mode:'chat',modelLabel:'',startedAt:createdAt,endedAt:updatedAt,steps:[],
          notice:turn.missingReply?'本地导入的末条记录没有回复；没有发送请求。':''}));
        next.conversations.push({id:item.externalId??fresh(),title:item.title,createdAt,updatedAt,profileId:'',mode:'chat',turns});
        added++;
        onProgress?.(++done);
        if(onProgress&&done%32===0)await new Promise<void>(resolve=>setTimeout(resolve,0));
      }
      if(!added)return 0;
      const previousDurable=this.skipEmpty?this.durable:undefined;
      await this.commit(next,previousDurable);
      return added;
    });
  }
  /** Project metadata is committed atomically with conversation membership. */
  async toggleProjectCollapsed(id:string):Promise<void>{
    await this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(),project=next.projects?.find(p=>p.id===id);
      if(!project)throw Error('项目不存在');
      if(project.collapsed)delete project.collapsed;else project.collapsed=true;
      await this.commit(next);
    });
  }
  projectChoices():LocalProject[]{return this.state.projects?.map(p=>({...p}))||[];}
  projectFor(id:string):LocalProject|undefined{const p=this.state.projects?.find(p=>p.id===id);return p?{...p}:undefined;}
  groupDeletionTarget(id:string):LocalProjectDeletionTarget|null{return localProjectDeletionTarget(this.state,id);}
  groupOrderTarget(id:string):LocalProjectOrderTarget|null{return localProjectOrderTarget(this.state,id);}
  /** Commit creation and all requested moves together. A lost target never leaves an empty new group. */
  async savePaneGroup(name:string,projectId:string|null,ids:readonly string[],blocked:(id:string)=>boolean):Promise<void>{
    const targets=Array.from(new Set(ids));
    await this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(),groups=next.projects||[],now=time(this.now());
      if(groupNameError(groups,name,projectId??undefined))throw Error('分组名称无效');
      if(projectId!==null){
        const group=groups.find(p=>p.id===projectId);
        if(!group||targets.length)throw Error('分组已变化，请重试');
        if(group.name===name.trim())return;
        group.name=name.trim();group.updatedAt=now;
      }else{
        const id=this.id();
        if(typeof id!=='string'||!id||id.length>128||groups.some(p=>p.id===id)||durableChatRows(next).some(c=>c.id===id))throw Error('无法分配项目标记');
        next.projects=[...groups,{id,name:name.trim(),createdAt:now,updatedAt:now}];
        const result=changeConversations(next,targets,'move',now,blocked,id);
        if(result.ids.length!==targets.length)throw Error('会话已变化，请重试');
      }
      await this.commit(next);
    });
  }
  async createLocalProject(name:string,guidance='',uri=''):Promise<string>{
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(),title=validLocalProjectName(name);
      const projects=next.projects||[];
      const id=this.id(),now=time(this.now());
      if(typeof id!=='string'||!id||id.length>128||projects.some(p=>p.id===id)||next.conversations.some(c=>c.id===id))throw Error('无法分配项目标记');
      const instructions=validProjectInstructions(guidance),directory=projectUri(uri);
      next.projects=[...projects,{id,name:title,createdAt:now,updatedAt:now,...(directory?{directory}:{}),...(instructions?{instructions}:{})}];await this.commit(next);return id;
    });
  }
  async renameLocalProject(id:string,name:string,guidance?:string,uri?:string):Promise<void>{
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(),project=next.projects?.find(p=>p.id===id),title=validLocalProjectName(name);
      if(!project)throw Error('项目不存在');
      const instructions=validProjectInstructions(guidance??project.instructions);
      const directory=projectUri(uri===undefined?project.directory:uri);
      if(project.name===title&&(project.instructions||'')===instructions&&(project.directory||'')===directory)return;
      if(directory)project.directory=directory;else delete project.directory;
      if(instructions)project.instructions=instructions;else delete project.instructions;
      project.name=title;project.updatedAt=time(this.now());await this.commit(next);
    });
  }
  /** Explicit up/down action changes only the persisted local project array.
   * Reject stale visible order/identity rather than moving an unexpected neighbour. */
  async reorderLocalProject(expected:LocalProjectOrderTarget,direction:LocalProjectMoveDirection):Promise<void>{
    const target=clone(expected);
    return this.queue(async()=>{
      this.requireLoaded();
      const current=localProjectOrderTarget(this.state,target.id);
      if(!current||!sameLocalProjectOrderTarget(current,target))throw Error('项目顺序已变化，请重试');
      const order=projectOrderAfterMove(current,direction);
      if(!order)throw Error('无法移动项目');
      const next=this.edit(),projects=next.projects||[];
      // The verified order is a permutation of existing project identities.
      next.projects=order.map(id=>projects[projects.findIndex(p=>p.id===id)]);
      const previousDurable=this.skipEmpty?this.durable:undefined;
      await this.commit(next,previousDurable);
    });
  }
  /** Android project deletion unassigns members instead of deleting history.
   * The explicit named confirmation must still match the current local project.
   * Never remove messages, conversation IDs or any files, even for a blank draft. */
  async deleteLocalProject(expected:LocalProjectDeletionTarget,confirmed:boolean):Promise<void>{
    const target=clone(expected);
    return this.queue(async()=>{
      this.requireLoaded();
      if(confirmed!==true)throw Error('未确认删除项目');
      const current=localProjectDeletionTarget(this.state,target.id);
      if(!current||!sameLocalProjectDeletionTarget(current,target))throw Error('项目已变化，请重新确认');
      const next=this.edit();
      for(const [index,member] of next.conversations.entries()){
        if(member.projectId!==target.id)continue;
        const conversation=next.conversations[index]={...member};
        this.idle(conversation);
        delete conversation.projectId;
      }
      if(next.recentlyDeleted)next.recentlyDeleted=next.recentlyDeleted.map(c=>{
        if(c.projectId!==target.id)return c;
        const copy={...c};delete copy.projectId;return copy;
      });
      next.projects=(next.projects||[]).filter(project=>project.id!==target.id);
      const previousDurable=this.skipEmpty?this.durable:undefined;
      await this.commit(next,previousDurable);
    });
  }
  /** Move existing history into/out of theme project only, preserving chat identity and context. */
  async moveLocalConversation(id:string,projectId:string|null):Promise<void>{
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(id),c=this.find(next,id);this.idle(c);
      if(!c.turns.length)throw Error('空对话不属于历史记录');
      const target=projectId===null?undefined:next.projects?.find(p=>p.id===projectId);
      if(projectId!==null&&!target)throw Error('项目不存在');
      if((c.projectId??null)===projectId)return;
      const previous=next.projects?.find(p=>p.id===c.projectId),now=time(this.now());
      if(previous)previous.updatedAt=now;
      if(target){c.projectId=target.id;target.updatedAt=now;}else delete c.projectId;
      await this.commit(next);
    });
  }
  async select(id:string):Promise<void> {return this.queue(async()=>{this.requireLoaded();const next=this.edit();this.find(next,id);next.selectedId=id;await this.commit(next);});}
  /** Local organization only; preserves selected identity, content, timestamps and model bindings. */
  async setListFlag(id:string,flag:'pinned'|'archived',enabled:boolean):Promise<void> {
    return this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(id),c=this.find(next,id);
      if ((flag!=='pinned'&&flag!=='archived')||typeof enabled!=='boolean') throw new Error('会话列表标记无效');
      if (this.skipEmpty&&!c.turns.length) throw new Error('空对话不属于历史记录');
      this.idle(c);
      if (Boolean(c[flag])===enabled) return;
      if (flag==='pinned') {
        if(enabled){c.pinned=true;if(this.storage.writeChanges)c.pinnedAt=time(this.now());}
        else{delete c.pinned;delete c.pinnedAt;}
      }else{
        if(enabled){c.archived=true;if(this.storage.writeChanges)c.archivedAt=time(this.now());}
        else{delete c.archived;delete c.archivedAt;}
      }
      await this.commit(next);
    });
  }
  async applyGeneratedTitle(id:string,first:string,expected:string,title:string,allowed:()=>boolean):Promise<void> {
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(id),chat=next.conversations.find(c=>c.id===id);
      if(!chat||chat.manualTitle||chat.title!==expected||chat.turns[0]?.id!==first||chat.turns[0].status!=='completed'||!title.trim()||!allowed())return;
      chat.title=title.trim().slice(0,40);
      await this.commit(next);this.generatedTitles.add(id);
    });
  }
  async rename(id:string,title:string):Promise<void> {
    return this.queue(async()=>{this.requireLoaded();if(!title.trim()) throw new Error('会话名称不能为空');const next=this.edit(id),c=this.find(next,id);if(!this.skipEmpty)this.idle(c);c.title=title.trim();c.manualTitle=true;await this.commit(next);});
  }
  private changedAt=0;
  private nextChangeTime():number{
    this.changedAt=Math.max(this.changedAt+1,time(this.now()));
    return this.changedAt;
  }
  async changeList(ids:readonly string[],kind:ConversationChange,blocked:(id:string)=>boolean=()=>false,
    projectId?:string|null,expectedArchive?:number):Promise<ConversationChangeResult>{
    const targets=[...ids];
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit();
      const result=changeConversations(next,targets,kind,this.nextChangeTime(),blocked,projectId,expectedArchive);
      if(result.ids.length)await this.commit(next);
      return result;
    });
  }
  async trash(ids:readonly string[]):Promise<void>{
    const targets=[...ids];
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit();
      trashConversations(next,targets,this.nextChangeTime());
      await this.commit(next);
    });
  }
  recentlyDeleted():TrashRow[]{
    return (this.state.recentlyDeleted||[]).map(c=>({id:c.id,title:c.title,deletedAt:c.deletedAt})).sort((a,b)=>b.deletedAt-a.deletedAt);
  }
  retainedAttachments(id:string):string[]{
    return this.state.recentlyDeleted?.find(row=>row.id===id)?.turns.flatMap(t=>t.attachments||[])||[];
  }
  async modifyTrash(targets:readonly TrashIdentity[],restore:boolean):Promise<{id:string;keys:string[]}[]>{
    const expected=targets.map(t=>({id:t.id,deletedAt:t.deletedAt}));
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(),changed=updateTrash(next,expected,restore);
      if(changed.length)await this.commit(next);
      return changed.map(c=>({id:c.id,keys:restore?[]:c.turns.flatMap(t=>t.attachments||[])}));
    });
  }
  async remove(id:string):Promise<void> {
    return this.queue(async()=>{this.requireLoaded();const next=this.edit();this.idle(this.find(next,id));next.conversations=next.conversations.filter(c=>c.id!==id);if(next.selectedId===id) next.selectedId=next.conversations[0]?.id||'';await this.commit(next);});
  }
  /** RoleplayConversationReducer.edit keeps both sides of every later turn.
   * Clear the old model checkpoint so the next prompt uses the revised text. */
  async editStoryText(id:string,messageId:string,expected:string,text:string,references?:string):Promise<void>{
    return this.queue(async()=>{
      this.requireLoaded();
      const assistant=messageId.endsWith('-assistant');
      const turnId=messageId.slice(0,assistant?-10:-5);
      const next=this.edit(id,turnId),chat=this.find(next,id),turn=chat.turns.find(t=>t.id===turnId);
      this.idle(chat);
      if(next.selectedId!==id||!chat.story||chat.mode!=='chat'||!text.trim()||!turn||
        (assistant?turn.deletedAssistant||turn.reply!==expected:
          !messageId.endsWith('-user')||turn.deletedUser||turn.request!==expected))throw Error('要编辑的消息不存在');
      if(assistant)applyStoryReply(turn,text);
      else{
        turn.questionCandidates=addRevision(turn.questionCandidates,turn.request,text);
        turn.request=text;
        if(references)turn.references=references;else delete turn.references;
      }
      delete chat.modelCheckpoint;
      chat.updatedAt=this.now();
      await this.commit(next);
    });
  }
  async chooseStoryReply(id:string,turnId:string,expected:string,index:number):Promise<void>{
    return this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(id,turnId),chat=this.find(next,id),turn=chat.turns.find(t=>t.id===turnId);
      this.idle(chat);
      if(next.selectedId!==id||!chat.story||!turn?.replyCandidates||turn.deletedAssistant||turn.reply!==expected||
        !Number.isSafeInteger(index)||index<0||index>=turn.replyCandidates.candidates.length)throw Error('角色消息候选无效');
      turn.replyCandidates.selected=index;
      turn.reply=turn.replyCandidates.candidates[index];
      delete turn.rewriteInterrupted;
      delete chat.modelCheckpoint;
      chat.updatedAt=this.now();
      await this.commit(next);
    });
  }
  async branchFrom(sourceId:string,target:string,branchId:string,baseTitle:string,expectedRevision:number,
    copyFiles:(keys:string[])=>Promise<void>):Promise<void>{
    return this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(),source=this.find(next,sourceId);
      if(next.selectedId!==sourceId||expectedRevision!==this.contentRevision)throw Error('branch-unavailable');
      const index=source.turns.findIndex(t=>t.id+'-assistant'===target);
      if(index<0)throw Error('branch-unavailable');
      // Do not allocate IDs or copy files before validating every source block.
      const pending=prepareTurnBodies(source.turns.slice(0,index+1));
      if(pending)await pending;
      const end=branchPoint(source,target);
      if(next.selectedId!==sourceId||expectedRevision!==this.contentRevision||end<0||!branchId||!baseTitle.trim()||
        next.conversations.some(c=>c.id===branchId)||next.recentlyDeleted?.some(c=>c.id===branchId))throw Error('branch-unavailable');
      const titles=new Set(next.conversations.map(c=>c.title));
      let title=baseTitle,count=2;
      while(titles.has(title))title=baseTitle+' '+String(count++);
      const turns=source.turns.slice(0,end+1).filter(turn=>!turn.waitingNetwork).map(turn=>{
        const copy=copyTurn(turn);
        copy.id=this.id();copy.copiedTurn=true;
        copy.steps=copy.steps.map(step=>({...step,id:this.id()}));
        if(copy.supplements)copy.supplements=copy.supplements.map(item=>({...item,id:this.id()}));
        delete copy.revisionOf;
        return copy;
      });
      const now=this.now(),cp=source.modelCheckpoint;
      const branch:Conversation={...source,id:branchId,turns,title,manualTitle:true,createdAt:now,updatedAt:now};
      if(cp&&source.turns.slice(0,cp.sourceTurnIds.length).some(t=>t.waitingNetwork))delete branch.modelCheckpoint;
      else if(cp)branch.modelCheckpoint={...cp,sourceTurnIds:cp.sourceTurnIds.map((_,i)=>turns[i].id)};
      delete branch.pinned;delete branch.pinnedAt;delete branch.archived;delete branch.archivedAt;
      const keys=Array.from(new Set(turns.flatMap(t=>t.attachments||[])));
      if(keys.length)await copyFiles(keys);
      next.conversations.push(branch);next.selectedId=branchId;
      await this.commit(next);
    });
  }
  async preferences(id:string,profileId:string,requestedMode:ConversationMode,preferredModel?:string):Promise<void> {
    return this.queue(async()=>{this.requireLoaded();const next=this.edit(id),c=this.find(next,id);this.idle(c);if(c.profileId!==profileId||preferredModel!==undefined&&c.preferredModel!==preferredModel)delete c.reasoningOverride;c.profileId=profileId;c.mode=requestedMode;if(preferredModel!==undefined)c.preferredModel=preferredModel;await this.commit(next);});
  }
  /** Changes future routing only. While replying, accept exactly the user-selected
   * run captured by the controller. A stale or foreign run still fails closed. */
  async applyLocalModelPreset(id:string,profileId:string,model:string,effort:ReasoningEffort|null,stillCurrent:()=>boolean,activeRun?:string):Promise<void>{
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(id),c=this.find(next,id);
      if(!activeRun)this.idle(c);
      else{
        const latest=c.turns[c.turns.length-1];
        if(!latest||latest.id!==activeRun||latest.status!=='running'||latest.mode!=='chat'||
          c.turns.some(t=>t.status==='running'&&t.id!==activeRun))throw Error('模型不可用，请重新选择');
      }
      if(next.selectedId!==id||c.mode!=='chat'||!profileId.trim()||profileId.length>128||!model.trim()||
        /[\u0000-\u001f\u007f]/.test(profileId+model)||effort!==null&&!REASONING_EFFORTS.includes(effort)||!stillCurrent())throw Error('模型不可用，请重新选择');
      if(c.profileId===profileId&&c.preferredModel===model&&(c.reasoningOverride??null)===effort)return;
      c.profileId=profileId;c.preferredModel=model;
      if(effort===null)delete c.reasoningOverride;else c.reasoningOverride=effort;
      await this.commit(next);
    });
  }
  async setReasoningOverride(id:string,profileId:string,model:string,effort:ReasoningEffort|null):Promise<void>{
    return this.queue(async()=>{this.requireLoaded();const next=this.edit(id),c=this.find(next,id);this.idle(c);
      if((c.profileId&&c.profileId!==profileId)||(c.preferredModel&&c.preferredModel!==model))throw Error('模型已变化，请重新选择');
      if(effort===null)delete c.reasoningOverride;else{if(!REASONING_EFFORTS.includes(effort)||!profileId||!model)throw Error('思考档位无效');c.profileId=profileId;c.preferredModel=model;c.reasoningOverride=effort;}
      await this.commit(next);});
  }
  /** A waiting row has no transport admission, tool effects or model context.
   * Confirming it replaces only that exact row in the admission transaction. */
  async waitForNetwork(id:string,text:string,files:string[],editing='',references?:string):Promise<string>{
    return this.queue(async()=>{
      this.requireLoaded();
      const next=this.edit(id),chat=this.find(next,id);
      this.idle(chat);
      if(next.selectedId!==id||chat.story||chat.mode!=='chat'||!text.trim()||!files.every(validAttachment))throw Error('待发送消息无效');
      const index=editing?chat.turns.findIndex(t=>t.id===editing&&t.waitingNetwork):chat.turns.length;
      if(index<0)throw Error('待发送消息已变化');
      const at=this.now(),turnId=editing||this.id();
      if(!editing&&chat.turns.some(t=>t.id===turnId))throw Error('待发送消息已变化');
      chat.turns[index]={id:turnId,request:text,reply:'',mode:'chat',modelLabel:'',startedAt:at,endedAt:at,
        status:'interrupted',steps:[],notice:'',waitingNetwork:true,...(references?{references}:{}),...(files.length?{attachments:files.slice()}:{})};
      if(chat.turns.length===1&&!chat.manualTitle)chat.title=localConversationTitle(text);
      chat.updatedAt=at;delete chat.archived;delete chat.archivedAt;
      await this.commit(next);return turnId;
    });
  }
  async begin(id:string,request:string,modelLabel:string,profileId:string,requestedMode:ConversationMode,runId='',reviseFromTurnId='',attachments:string[]=[],contextWindow?:number|null,rewrite=false,references?:string):Promise<{turnId:string;context:ConversationContext}> {
    return this.queue(async()=>{
      this.requireLoaded();if(!request.trim())throw new Error('消息不能为空');
      if(!this.storage.writeChanges&&request.length>CHAT_LIMITS.request)throw new Error('旧版文本存储单条消息最多 8000 字符');
      if(this.state.conversations.reduce((n,c)=>n+c.turns.filter(t=>t.status==='running').length,0)>=this.concurrentLimit) throw new Error('已有任务运行中或等待恢复，请先停止');
      const next=this.edit(id),c=this.find(next,id);this.idle(c);
      const pending=prepareTurnBodies(c.turns);
      if(pending)await pending;
      if(runId && c.turns.some(t=>t.id===runId))throw new Error('运行已经接纳，拒绝重复执行');
      // Revision and admission are one durable write. A failed write leaves the old history intact.
      let projection=c;
      if(rewrite){
        const index=c.turns.findIndex(t=>t.id===reviseFromTurnId),target=c.turns[index];
        if(!c.story||!target||target.deletedUser||target.deletedAssistant||!target.reply||target.request!==request.trim())throw Error('角色改写目标无效');
        // Keep the journal untouched until the replacement is complete. No
        // later replies, stale compacted prefix or original answer go on wire.
        projection={...c,turns:c.turns.slice(0,index),modelCheckpoint:undefined};
      }else if(reviseFromTurnId&&c.turns.some(turn=>turn.id===reviseFromTurnId&&turn.waitingNetwork)){
        c.turns=c.turns.filter(turn=>turn.id!==reviseFromTurnId);
        if(c.modelCheckpoint?.sourceTurnIds.includes(reviseFromTurnId))delete c.modelCheckpoint;
      }else if(reviseFromTurnId){const index=c.turns.findIndex(t=>t.id===reviseFromTurnId);if(index<0)throw new Error('要修订的轮次不存在');
        // 改写第一句话：标题如果是自动来的，马上换成新的这句，之后再重新起。
        const old=c.turns[index].request;
        if(index===0&&old!==request.trim()&&!c.manualTitle&&!c.story&&(c.title===localConversationTitle(old)||this.generatedTitles.has(id))){c.title=localConversationTitle(request);this.generatedTitles.delete(id);}
        c.turns=c.turns.slice(0,index);}
      const context=conversationContext(projection,contextWindow===undefined&&this.storage.writeChanges?null:contextWindow),turnId=runId||this.id(),now=this.now();
      if(c.turns.some(t=>t.id===turnId))throw new Error('运行已经接纳，拒绝重复执行');
      c.turns.push({id:turnId,request:request.trim(),...(references?{references}:{}),reply:'',status:'running',mode:requestedMode,modelLabel,startedAt:now,steps:[],notice:'',...(attachments.length?{attachments:attachments.slice()}:{}),...(rewrite?{rewriteTarget:reviseFromTurnId}:reviseFromTurnId?{revisionOf:reviseFromTurnId}:{})});
      if(!reviseFromTurnId && c.turns.length===1 && !c.manualTitle && c.title==='新会话') c.title=localConversationTitle(request);
      if(c.profileId!==profileId||c.preferredModel!==modelLabel)delete c.reasoningOverride;c.profileId=profileId;c.mode=requestedMode;c.updatedAt=now;if(!runId)next.selectedId=id;
      await this.commit(next);return {turnId,context};
    });
  }
  /** Only explicit speaker IDs may be erased. This operation does not revise,
   * truncate, retitle or reorder later turns. The repository publishes after
   * the same transaction has committed the rows, checkpoint and journal. */
  async deleteSelectedMessages(id:string,ids:readonly string[],expectedRevision:number,
    stillPresented:()=>boolean):Promise<DeleteSelectedResult>{
    const requested=ids.slice();
    return this.queue(async()=>{
      this.requireLoaded();
      if(id!==this.selectedId||expectedRevision!==this.contentRevision||!stillPresented())return 'Changed';
      const next=this.edit(id),c=this.find(next,id);
      const revised=selectedMessageDeletion(c,requested);
      if(!revised)return 'Unmapped';
      c.turns=revised.turns;
      if(revised.checkpoint)c.modelCheckpoint=revised.checkpoint;
      else delete c.modelCheckpoint;
      try{await this.commit(next);}catch(_){return 'WriteFailed';}
      return 'Saved';
    });
  }
  async truncateFrom(id:string,turnId:string):Promise<void>{
    return this.queue(async()=>{this.requireLoaded();const next=this.edit(id),c=this.find(next,id);this.idle(c);
      const index=c.turns.findIndex(t=>t.id===turnId);if(index<0)throw new Error('要删除的轮次不存在');
      if(c.turns[index].waitingNetwork&&c.turns.length>1){
        c.turns.splice(index,1);c.updatedAt=this.now();
        if(c.modelCheckpoint?.sourceTurnIds.includes(turnId))delete c.modelCheckpoint;
      }else if(index===0){next.conversations=next.conversations.filter(v=>v.id!==id);if(next.selectedId===id)next.selectedId=next.conversations[0]?.id||'';}
      else {c.turns=c.turns.slice(0,index);c.updatedAt=this.now();}await this.commit(next);
    });
  }
  async supplement(id:string,run:string,item:ChatSupplement):Promise<void>{
    return this.queue(async()=>{
      const next=this.edit(id,run),turn=this.find(next,id).turns.find(t=>t.id===run);
      if(!turn||turn.status!=='running'||!item.text.trim()||
        !item.id||item.id.length>128||turn.supplements?.some(s=>s.id===item.id))throw Error('本轮无法接纳插话');
      turn.supplements=(turn.supplements||[]).concat({...item});
      await this.commit(next);
    });
  }
  async step(id:string,turnId:string,event:RunEvent):Promise<void> {
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(id,turnId),c=this.find(next,id),t=c.turns.find(t=>t.id===turnId);
      if(!t || t.status!=='running') throw new Error('运行记录已经结束，拒绝迟到步骤');
      if(!event.stepId || !event.toolName || !['tool','result','error'].includes(event.kind)) throw new Error('步骤事件无效');
      const chatTool=t.mode==='chat'?chatStepName(event.toolName):'';
      const tool=chatTool||(Object.keys(TOOL_LABELS).includes(event.toolName)?event.toolName:'unknown');
      const found=t.steps.find(s=>s.id===event.stepId);
      if(event.kind==='tool') {
        if(found) throw new Error('步骤重复');
        const detail=(event.detail||'').slice(0,500);
        t.steps.push({id:event.stepId,tool,status:'running',startedAt:this.now(),detail,...(chatTool?{argsLength:detail.length}:{})});
      } else {
        if(!found || found.status!=='running' || found.tool!==tool) throw new Error('步骤结果与开始记录不匹配');
        found.status=event.kind==='result'?'completed':'failed';found.endedAt=this.now();found.detail=[found.detail,event.detail||''].filter(Boolean).join('\n').slice(0,2000);
      }
      c.updatedAt=this.now();await this.commit(next);
    });
  }
  async saveCompletedCheckpoint(source:Conversation,snapshot:AgentContextSnapshot,check:()=>void):Promise<void>{
    return this.queue(async()=>{
      check();this.requireLoaded();
      const next=this.edit(source.id),chat=this.find(next,source.id),sourceTurnIds=source.turns.map(t=>t.id);
      // Appending a newer turn does not invalidate a completed prefix. Revisions,
      // model changes and a newer checkpoint do, even if the title is identical.
      if(!sourceTurnIds.length||sourceTurnIds.some((turn,i)=>chat.turns[i]?.id!==turn)||
        chat.turns[sourceTurnIds.length-1].status!=='completed'||chat.profileId!==source.profileId||
        chat.preferredModel!==source.preferredModel||chat.modelCheckpoint?.snapshot!==source.modelCheckpoint?.snapshot)
        throw Error('会话已变更，原始上下文已保留');
      chat.modelCheckpoint=parseLegacyCheckpoint({version:1,sourceTurnIds,snapshot:encodeContextSnapshot(snapshot),
        omittedTurns:Math.max(0,sourceTurnIds.length-snapshot.consumedUserTurns)});
      await this.commit(next);
    });
  }
  async saveModelCheckpoint(id:string,runId:string,snapshot:AgentContextSnapshot,check:()=>void):Promise<void>{return this.queue(async()=>{check();const next=this.edit(id),c=this.find(next,id);c.modelCheckpoint=checkpointFor(c,runId,snapshot);await this.commit(next);});}
  async progress(id:string,turnId:string,reply:string,reasoning?:string,reasoningSeconds?:number,sources?:CitationSource[]):Promise<void> {
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(id,turnId),c=this.find(next,id),t=c.turns.find(t=>t.id===turnId);
      if(!t||t.status!=='running')throw new Error('运行记录已经结束，拒绝迟到回复');
      t.reply=reply;if(reasoning!==undefined)t.reasoning=reasoning;
      if(t.reasoning&&reasoningSeconds!==undefined)t.reasoningSeconds=reasoningSeconds;
      if(!t.reasoning)delete t.reasoningSeconds;
      if(sources?.length&&t.mode==='chat')t.sources=normalizedSources(sources);
      await this.commit(next);
    });
  }
  async finish(id:string,turnId:string,status:Exclude<TurnStatus,'running'|'interrupted'>,reply='',notice='',unsent=false):Promise<void> {
    return this.queue(async()=>{
      this.requireLoaded();const next=this.edit(id,turnId),c=this.find(next,id),t=c.turns.find(t=>t.id===turnId);
      if(!t || t.status!=='running') throw new Error('运行记录已经结束，拒绝迟到回复');
      if(t.rewriteTarget){
        const index=c.turns.findIndex(turn=>turn.id===t.rewriteTarget);
        if(index<0||c.turns[c.turns.length-1]!==t)throw Error('角色改写目标无效');
        const target=copyTurn(c.turns[index]);
        if(status==='completed'&&reply.trim()){
          applyStoryReply(target,reply);
          delete c.modelCheckpoint;
        }else target.rewriteInterrupted=true;
        c.turns[index]=target;c.turns.pop();
        c.updatedAt=this.now();await this.commit(next);
        return;
      }
      if(unsent&&status==='failed'&&t.mode==='chat'&&!c.story&&!reply&&!t.reply&&!t.reasoning&&!t.steps.length&&
        !t.supplements&&!t.reviewFailures&&!t.retryRounds&&!t.usage&&!t.revisionOf){
        // Preserve the original durable row and attachment identities. Never
        // write a terminal failure first: it would enter the next prompt.
        t.waitingNetwork=true;t.status='interrupted';t.modelLabel='';t.notice='';t.endedAt=this.now();
        c.updatedAt=t.endedAt;await this.commit(next);return;
      }
      t.status=status;t.reply=reply;t.notice=notice;t.endedAt=this.now();
      for(const s of t.steps) if(s.status==='running') {s.status='interrupted';s.endedAt=this.now();}
      c.updatedAt=this.now();await this.commit(next);
    });
  }
  exportMarkdown(id:string):string {
    const c=this.get(id);if(!c) throw new Error('会话不存在');this.idle(c);
    const lines=['# '+c.title,'','导出时间：'+new Date(this.now()).toISOString(),'','步骤记录不包含原始页面、截图或工具参数。模型回复可能包含它引用的页面内容。',''];
    for(const t of c.turns) {
      if(!t.deletedUser)lines.push('## 用户', '', t.request, '');
      if(!t.deletedAssistant)lines.push('## 助手 · '+statusLabel(t.status), '', t.reply||'（没有完整回复）', '');
      if(t.notice) lines.push('说明：'+t.notice,'');
      if(t.steps.length) {lines.push('### 执行步骤','');for(const s of t.steps) lines.push('- '+TOOL_LABELS[s.tool]+'：'+({running:'进行中',completed:'执行返回',failed:'失败',interrupted:'结果未确认'}[s.status]));lines.push('');}
      lines.push('模型：'+t.modelLabel+'；模式：'+(t.mode==='chat'?'聊天':'操作手机'),'');
    }
    return lines.join('\n');
  }
}

import { BackgroundTask,desktopBackground } from './desktopBackground';
import type { LocalTaskRow } from '../../tasks/localTaskView';
import {DesktopRead} from './desktopRead';
import { sameJobRun } from './desktopControls';
// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/remote/{DesktopBridgeClient,DesktopBridgeProtocol,DesktopSessionState,DesktopDesk}.kt @ bc97071
import { DeskModelSelection, DeskModelState, modelSelection, readCatalog, validModelChoice } from './desktopModels';
import { DesktopReferenceRow, DesktopReferenceWorkspace } from './desktopReference';
import { canChangeSession, SessionChange } from './desktopSessionChange';
import { DesktopCodec, DesktopError, DesktopSocket, DesktopTls, desktopPair } from './desktopSocket';

import {DeskControls, DeskFrame, DeskJobOutput, deskJob, emptyControls, list, needsPermissionConfirmation,
  num, object, projectControls, seq, str} from './desktopControls';
import {DeskQueued,DESK_HANDOFF_MS,desktopQueue} from './desktopQueue';
import {DeskDraft,DeskHistory,DeskSchedule,checkDraft,readSchedule,readHistory} from './desktopSchedules';
import {DeskUsage,DeskDirectory,DeskLedger,DeskPreview,directory,emptyUsage,usageProjection,readLedger,
  workspaceType,workspacePath,workspacePreview} from './desktopInspect';
import { desktopCompletion, HomeCompletion } from '../shell/homeCompletion';
import { ChildSession, childSessions, DisplayTool, describeTool, hiddenTrigger, Trace, traceFrame, TurnData, completedTurns } from './desktopSession';
import { DesktopRegistry,DesktopRegistryPort } from './desktopRegistry';
import { DesktopNoticePort, DesktopLinkPrefs, DesktopReminders, linkPrefs, watchSession, persistentGroup, toggleGroup } from './desktopReminders';
import { DesktopServer,desktopServer,desktopTunnel,LinkOption,LinkResult,changeLinkSetting } from './desktopLink';
import {DeskCommand,commandLine,failedPrompt,readCommands} from './desktopInline';
import {DESK_FILE_QUERY_LENGTH,DeskFileCandidate,fileCandidates} from './desktopFileReference';
import { WorkflowEvent,WorkflowRun,workflowCards,workflowEvent } from './desktopWorkflow';
import {BranchResult,DesktopUpload,createdSession,filesAllowed,recoveredSession,rewindPoint} from './desktopBranches';
import { DeskCard,CardAnswer,DetailLine,ToolFields,ToolDetail,toolFields,detailFor,splitCard,readCards,canActCard,cardAnswer,unifiedLines } from './desktopToolDetail';
type Frame=DeskFrame;
import {DesktopQuestion,DesktopAnswer,QuestionResult,activeQuestion,projectQuestions,addQuestion,validAnswers,questionKey} from './desktopQuestions';
import {AgentPreset,DesktopFailure,desktopFailure,presetAction,safeDiagnostic} from './desktopFailure';
export interface DeskApproval {id:string;sessionId:string;tool:string;reason:string}
export interface DeskMessage {
  card?:DeskCard;toolFields?:ToolFields[];toolMeta?:DeskFrame;descriptions?:ToolDetail[];
  event?:WorkflowEvent;workflow?:WorkflowRun;reason?:string;
  seq:number;kind:string;text:string;detail:string;images:string[];
  prompt?:string;uploads?:string[];failure?:DesktopFailure;trace?:Trace;trigger?:string;heading?:string;tools?:DisplayTool[];turn?:TurnData;hidden?:boolean;
  command?:string;noticeId?:string;status?:string;operation?:string;files?:string[];
  tool:string;metadata:string;truncated:boolean;failed:boolean;omitted:number;exit?:number;signal:string;
}
export interface DesktopImage {mediaType:string;data:string}
export function desktopImage(url:string):DesktopImage|null{
  const match=/^data:(image\/(?:jpeg|png|webp|gif|avif|bmp|heic|heif));base64,([A-Za-z0-9+/]+={0,2})$/i.exec(url);
  return match?{mediaType:match[1],data:match[2]}:null;
}
export interface DesktopChange {name:string;added:number;deleted:number;index:number}
export interface DesktopChanges {files:DesktopChange[];total:number}
export interface DesktopDiff {lines?:DetailLine[];kind:string;truncated:boolean;coarse:boolean;content:string}
export interface DesktopResult {text:string;truncated:boolean}
function metadata(meta:Frame):string{
  const lines=[str(meta.operation),str(meta.path)];
  for(const change of list(meta.diffs)){
    lines.push(str(change.path));
    if(typeof change.oldText==='string')lines.push('- '+change.oldText.split('\n').join('\n- '));
    if(typeof change.newText==='string')lines.push('+ '+change.newText.split('\n').join('\n+ '));
    if(change.truncated)lines.push('…');
  }
  if(meta.diffsTruncated)lines.push('…');
  for(const source of list(meta.sources))lines.push(str(source.title),str(source.url));
  return lines.filter(Boolean).join('\n');
}
export interface DeskState extends DeskModelState {
  settingsReadFailures?:number;
  server?:DesktopServer;cached?:boolean;rowsLoaded?:boolean;listFailed?:boolean;refreshing?:boolean;reconnectReason?:DesktopError;
  prefs:DesktopLinkPrefs;cards:DeskCard[];child?:ChildSession;hasChildren:boolean;workflowLinks:string[];subagentsRunning:number;commands:DeskCommand[];compact:boolean;
  failure?:DesktopFailure;searchFailure?:DesktopFailure;
  address:string; latency:number; loading:boolean; connecting:boolean; online:boolean; error:DesktopError;
  schedules:DeskSchedule[];scheduleReady:boolean;scheduleFailed:boolean;workPaths:string[];requestError:string;
  usage:DeskUsage;controls:DeskControls;features:string[];rows:DesktopReferenceRow[];workspaces:DesktopReferenceWorkspace[];
  sessionId:string;title:string;running:boolean;loaded:boolean;items:DeskMessage[];more:boolean;
  queue:DeskQueued[];queuePending:boolean;live:string;thinking:string;questions:DesktopQuestion[];approvals:DeskApproval[];pending:boolean;image:string;imagePending:boolean;imageRef?:string;
}
export function emptyDesk():DeskState{
  return {prefs:linkPrefs(),cards:[],hasChildren:false,workflowLinks:[],subagentsRunning:0,commands:[],compact:false,catalog:readCatalog(),model:null,address:'',latency:0,loading:false,connecting:false,online:false,error:'',schedules:[],scheduleReady:false,scheduleFailed:false,workPaths:[],requestError:'',usage:emptyUsage(),controls:emptyControls(),features:[],rows:[],workspaces:[],sessionId:'',title:'',
    running:false,loaded:false,queue:[],queuePending:false,items:[],more:false,live:'',thinking:'',questions:[],approvals:[],pending:false,image:'',imagePending:false};
}
export interface DesktopPorts {
  notices?:DesktopNoticePort;registry?:DesktopRegistryPort;
  read():Promise<string>;save(value:string):Promise<void>;clear():Promise<void>;
  tls():DesktopTls;codec:DesktopCodec;uuid():string;
}
interface Pending {read?:DesktopRead;owner?:number;fallback?:(code:string)=>boolean;op:string;quiet:boolean;done:(data:Frame|null)=>void;timer:ReturnType<typeof setTimeout>}

function row(f:Frame):DesktopReferenceRow{
  return {id:str(f.id),title:str(f.title),workspaceId:str(f.workspaceId)||null,cwd:str(f.cwd)||undefined,updatedAt:seq(f.updatedAt),
    pinned:f.pinned===true,busy:f.running===true||seq(f.subagentsRunning)>0,attention:false,unread:false,
    archived:f.archived===true,blank:f.blank===true,subagent:f.subagent===true};
}
function approval(f:Frame):DeskApproval{
  return {id:str(f.id),sessionId:str(f.sessionId),tool:str(f.toolName),reason:str(object(f.displayReason).zh)||str(f.reason)||str(object(f.displayReason).en)};
}
function message(f:Frame):DeskMessage{
  const text:string[]=[],detail:string[]=[],tools:string[]=[];
  let card:DeskCard|undefined;
  const failure=f.k==='turn_end'&&f.reason==='error'?desktopFailure(str(f.code),str(f.message)):undefined;
  if(f.k==='assistant'){
    for(const b of list(f.blocks)){
      if(b.type==='text'){
        const parsed=splitCard(str(f.id),str(b.text));
        text.push(parsed.text);card=card||parsed.card;
      }
      if(b.type==='reasoning')detail.push(str(b.text));
      if(b.type==='tool'){
        tools.push(str(b.name));
        detail.push(str(b.name),typeof b.args==='string'?b.args:JSON.stringify(b.args??b.summary??{},null,2));
        if(b.summary&&b.args)detail.push(JSON.stringify(b.summary,null,2));
      }
    }
  }else if(f.k==='tool_result'){
    const error=object(f.error);
    detail.push(str(f.text),str(error.reason)||str(error.code));
  }
  else if(failure)text.push(failure.detail);
  else if(['user','trigger','notice'].includes(str(f.k)))text.push(str(f.text));
  if(Array.isArray(f.files))text.push(...f.files.map(str));
  const meta=object(f.meta),trace=['turn_start','step_start','tool_call','tool_result','assistant','turn_end'].includes(str(f.k))?traceFrame(f):undefined;
  const hidden=['turn_start','step_start','tool_call'].includes(str(f.k));
  const trigger=f.k==='trigger'?str(f.kind)||'other':undefined;
  const display=f.k==='assistant'?list(f.blocks).filter(b=>b.type==='tool').map(describeTool):undefined;
  const command=f.k==='notice'&&['command','command_done'].includes(str(f.code))?str(f.code):undefined;
  return {card,toolFields:f.k==='assistant'?list(f.blocks).filter(b=>b.type==='tool').map(toolFields):undefined,
    toolMeta:f.k==='tool_result'?meta:undefined,event:f.k==='workflow'?workflowEvent(f):undefined,reason:f.k==='turn_end'?str(f.reason):undefined,
    uploads:f.k==='user'&&Array.isArray(f.files)?f.files.map(str).filter(Boolean):undefined,prompt:f.k==='user'?str(f.text):undefined,failure,trace,hidden,trigger,tools:display,operation:str(meta.operation),files:list(meta.diffs).map(file=>str(file.path)).filter(Boolean),
    command,noticeId:str(f.id),status:str(f.kind),heading:str(f.summary)||str(f.name)||str(f.sender),
    seq:seq(f.seq),kind:str(f.k),text:text.join('\n').trim(),detail:detail.join('\n').trim(),
    tool:tools.join(' · '),metadata:metadata(object(f.meta)),truncated:f.truncated===true,failed:f.isError===true,
    omitted:Math.max(0,seq(f.omitted)),exit:typeof f.exitCode==='number'?f.exitCode:undefined,signal:str(f.signal),
    images:list(f.imageRefs).filter(x=>str(x.attachmentId)).map(x=>JSON.stringify(x))};
}
export function mergeDesktopMessages(existing:DeskMessage[],frames:Frame[]):DeskMessage[]{
  const bySeq=new Map(existing.map(item=>[item.seq,item]));
  for(const frame of frames){
    const item=message(frame);
    if(item.trigger&&hiddenTrigger(item.trigger))continue;
    if(item.seq>=0&&!bySeq.has(item.seq)&&(item.card||item.event||item.trace||item.text||item.detail||item.command||item.trigger||item.images.length||item.kind==='changes'))bySeq.set(item.seq,item);
  }
  const all=Array.from(bySeq.values()).sort((a,b)=>a.seq-b.seq),turns=completedTurns(all);
  const workflows=workflowCards(all),calls=new Map<string,ToolFields>();
  const results=new Map<string,DeskMessage>(),finished=new Map<string,DeskMessage>(),lines=new Map<string,DeskMessage>();
  for(const row of all){
    for(const field of row.toolFields||[])if(field.id)calls.set(field.id,field);
    if(row.kind==='tool_result'&&row.trace?.call)results.set(row.trace.call,row);
    if(row.noticeId&&row.command==='command_done')finished.set(row.noticeId,row);
    if(row.noticeId&&row.command==='command')lines.set(row.noticeId,row);
  }
  return all.map(row=>{
    if(row.kind==='tool_result'&&row.toolMeta){
      const id=row.trace?.call||'',field=calls.get(id)||{id,name:'',fields:{}};
      const exit=row.exit??(['bash','pwsh'].includes(field.name)&&!row.signal&&!row.failed?0:undefined);
      return {...row,exit,descriptions:[detailFor(field,row.toolMeta)]};
    }
    if(row.event)return {...row,workflow:workflows.get(row.seq),hidden:!workflows.has(row.seq)};
    if(row.kind==='turn_end')return {...row,turn:turns.get(row.seq),hidden:!turns.has(row.seq)&&!row.text&&!row.failure};
    if(row.kind==='assistant'&&row.tools?.length){
      const tools=row.tools.map(tool=>{
        const result=results.get(tool.id);
        if(tool.kind==='write'&&result?.operation==='create')return {...tool,kind:'create'};
        if(tool.kind==='patch'&&!tool.count&&result?.files?.length){
          const files=Array.from(new Set(result.files));
          return {...tool,target:files[0].split('/').slice(-2).join('/'),count:files.length};
        }
        return tool;
      });
      const descriptions=row.toolFields?.filter(field=>!results.has(field.id)).map(field=>detailFor(field));
      return {...row,tools,descriptions};
    }
    if(row.command==='command'&&row.noticeId&&finished.has(row.noticeId))return {...row,hidden:true};
    if(row.command==='command_done')return {...row,heading:lines.get(row.noticeId||'')?.text||'/'};
    return row;
  });
}

/** A single foreground link. Only subscriptions are re-established. Mutating requests are never replayed. */
export class DesktopClient {
  private state=emptyDesk();
  private listeners=new Set<()=>void>();
  private link?:DesktopSocket;
  private generation=0;
  private retry?:ReturnType<typeof setTimeout>;
  private heartbeat?:ReturnType<typeof setTimeout>;
  private heartbeatSetting?:DesktopRead;
  private heartbeatPing?:DesktopRead;
  private imageRequest?:DesktopRead;
  private refollow?:ReturnType<typeof setTimeout>;
  private handoff?:ReturnType<typeof setTimeout>;
  private failures=0;
  private listing=0;
  private catalogRequest=0;
  private started=0;
  private foregrounded=true;
  private foregroundObservers=new Set<(active:boolean)=>void>();
  observeForeground(listener:(active:boolean)=>void):()=>void{
    this.foregroundObservers.add(listener);listener(this.foregrounded);
    return ()=>this.foregroundObservers.delete(listener);
  }
  private readingOnOpen=false;
  private turns=new Map<string,number>();
  private manual=new Set<string>();
  private followed='';
  private lastSearch='';
  private roster:AgentPreset[]=[];
  private drafts=new Map<string,string>();
  private moved=new Set<string>();
  private calls=new Map<string,Pending>();
  private cursor=-1;
  private olderBefore=-1;
  private attempt='';
  private committed=-1;
  private reading=new Map<string,boolean>();
  private readingEnabled=false;
  private busyStorage=false;
  private loaded=false;
  private selected=0;
  private preview=0;
  private scheduleVersion=0;
  private children=new Map<string,ChildSession>();
  private reminders:DesktopReminders;
  private registry:DesktopRegistry;
  private publishing:Promise<void>=Promise.resolve();
  private linkSetting=false;
  pendingActionCount():number{return this.state.approvals.length+this.state.questions.length;}
  constructor(private ports:DesktopPorts){
    this.reminders=new DesktopReminders(ports.notices,prefs=>{this.state.prefs=prefs;this.emit();});
    this.registry=new DesktopRegistry(ports.registry,this.reminders,ports.notices,()=>this.requestId(true));
  }
  get online():boolean{return this.state.online;}
  snapshot():DeskState{
    const s=this.state;
    return {...s,rows:s.rows.map(x=>({...x,unread:this.reading.get(x.id)===true,attention:s.approvals.some(a=>a.sessionId===x.id)||s.questions.some(q=>q.sessionId===x.id)})),
      questions:s.questions.filter(q=>q.sessionId===s.sessionId),approvals:s.approvals.filter(a=>a.sessionId===s.sessionId)};
  }
  // Listen only to new authenticated turn events. A home banner must not create a session or start a connection.
  private completions=new Map<(notice:HomeCompletion)=>void,(notice:HomeCompletion)=>boolean>();
  observeCompletions(listener:(notice:HomeCompletion)=>void,visible:(notice:HomeCompletion)=>boolean=()=>false):()=>void{
    this.completions.set(listener,visible);return ()=>this.completions.delete(listener);
  }
  protected publishCompletion(notice:HomeCompletion):boolean{
    let shown=false;
    this.completions.forEach((visible,listener)=>{
      try{listener(notice);if(this.foregrounded&&visible(notice))shown=true;}catch(_){}
    });
    return shown;
  }
  backgroundTasks(current:string,local:LocalTaskRow[]):BackgroundTask[]{
    return desktopBackground(this.indicatorState(),local,current);
  }
  // Watching a badge must never start a connection or restore a session.
  observePassive(listener:()=>void):()=>void{
    this.listeners.add(listener);listener();
    return ()=>this.listeners.delete(listener);
  }
  protected indicatorState():DeskState{return this.state;}
  observeRunIndicators(listener:(enabled:boolean,running:boolean)=>void):()=>void{
    let previous='';
    const sync=():void=>{
      const s=this.indicatorState(),enabled=!!s.address&&s.prefs.enabled;
      const running=enabled&&s.online&&(s.running||s.subagentsRunning>0||s.rows.some(row=>row.busy));
      const key=String(enabled)+String(running);
      if(key!==previous){previous=key;listener(enabled,running);}
    };
    return this.observePassive(sync);
  }
  observeHistoryStatus(listener:(unread:boolean,pending:boolean)=>void):()=>void{
    let lastRead:boolean|undefined,lastPending:boolean|undefined;
    const sync=():void=>{
      const pending=this.pendingActionCount()>0;
      let unread=false;
      for(const value of this.reading.values())if(value){unread=true;break;}
      if(lastRead===unread&&lastPending===pending)return;
      lastRead=unread;lastPending=pending;listener(unread,pending);
    };
    return this.observePassive(sync);
  }
  observePendingActions(listener:(count:number)=>void):()=>void{
    let previous=-1;
    const sync=():void=>{
      const current=this.pendingActionCount();
      if(previous!==current){previous=current;listener(current);}
    };
    this.listeners.add(sync);sync();
    return ()=>this.listeners.delete(sync);
  }
  observe(listener:()=>void):()=>void{
    this.listeners.add(listener);listener();
    if(!this.loaded&&!this.busyStorage)void this.restore();
    return ()=>this.listeners.delete(listener);
  }
  private emit():void{for(const listener of this.listeners)listener();}
  restoreSavedLink():void{if(!this.loaded&&!this.busyStorage)void this.restore();}
  private connection(online:boolean,refresh=false):void{
    const port=this.ports.notices;
    if(!port?.connection)return;
    if(online&&!this.state.prefs.showStatus)return;
    const quiet=this.state.prefs.quiet;
    this.publishing=this.publishing.then(()=>port.connection!(online,quiet,refresh))
      .catch(()=>{port.log('desktop.notifications.connection');});
  }
  async toggleSessionGroup(key:string):Promise<boolean>{
    if(!persistentGroup(key)||this.busyStorage||this.linkSetting)return false;
    return await this.reminders.save(p=>toggleGroup(p,key))==='saved';
  }
  async linkOption(option:LinkOption,on:boolean):Promise<LinkResult>{
    if(!this.ports.notices||this.busyStorage||this.linkSetting||!this.state.address)return 'storage';
    if(!this.state.prefs.enabled&&option!=='enabled')return 'storage';
    this.linkSetting=true;
    try{
      const ask=option==='quiet'||on&&option!=='enabled';
      const result=await this.reminders.save(p=>changeLinkSetting(p,option,on),ask);
      if(result!=='saved')return result;
      if(option==='enabled'){
        if(on)this.reconnect();
        else{
          this.stop();this.state.error='';this.state.requestError='';this.emit();
        }
      }else if(this.online&&option==='quiet')this.connection(true);
      else if(this.online&&option==='showStatus')this.connection(on);
      return result;
    }finally{this.linkSetting=false;}
  }
  private async restore():Promise<void>{
    const version=this.generation;
    this.busyStorage=true;this.state.loading=true;this.emit();
    try{
      const code=await this.ports.read();
      await this.reminders.load();
      if(version!==this.generation)return;
      if(code&&this.ports.registry&&this.reminders.current.enabled&&!this.state.rowsLoaded&&desktopPair(code)){
        const view=await this.registry.read();
        if(version!==this.generation)return;
        if(view&&!this.state.rowsLoaded){
          this.state.rowsLoaded=true;this.state.cached=true;this.state.rows=view.rows;this.state.workspaces=view.workspaces;this.state.workPaths=[];
        }
      }
      this.loaded=true;
      this.state.settingsReadFailures=0;
      if(this.state.error==='storage')this.state.error='';
      if(code)this.start(code);
    }catch{
      if(version!==this.generation)return;
      this.loaded=false;
      this.state.error='storage';
      this.state.settingsReadFailures=(this.state.settingsReadFailures||0)+1;
      this.ports.notices?.log('desktop.settings.read');
    }
    finally{this.busyStorage=false;this.state.loading=false;this.emit();}
  }
  /** The reusable secret never leaves the transport. Only the matching
   * public certificate fingerprint can enter the manual configuration view. */
  async pairingPin(authority:string):Promise<string>{
    if(!authority||authority!==this.state.address||this.busyStorage)return '';
    const version=this.generation;
    try{
      const current=desktopPair(await this.ports.read());
      return version===this.generation&&current?.address.authority===authority?current.address.pin:'';
    }catch(_){this.ports.notices?.log('desktop.pairing.fingerprint');return '';}
  }
  async reconnectSaved(authority:string,pin:string):Promise<boolean>{
    if(!pin||!authority||this.busyStorage||this.linkSetting||this.state.address!==authority)return false;
    this.busyStorage=true;this.state.loading=true;this.emit();
    const version=this.generation;
    try{
      const code=await this.ports.read(),current=desktopPair(code);
      if(!current||version!==this.generation||authority!==current.address.authority||pin!==current.address.pin)return false;
      if(!this.state.prefs.enabled){
        if(await this.reminders.save(p=>changeLinkSetting(p,'enabled',true))!=='saved'||version!==this.generation)return false;
      }
      this.start(code);return true;
    }catch(_){this.state.error='storage';return false;}
    finally{this.busyStorage=false;this.state.loading=false;this.emit();}
  }
  async pair(code:string):Promise<boolean>{
    if(this.busyStorage||this.linkSetting)return false;
    if(code&&!desktopPair(code)){this.state.error='pair';this.emit();return false;}
    this.busyStorage=true;this.state.loading=true;this.emit();
    try{
      // Wait for older writes before changing profiles. Forgetting the computer
      // remains available even if both the file and local preferences are locked.
      if(this.ports.registry&&!await this.registry.reset()&&code)throw Error('registry');
      if(code)await this.ports.save(code.trim());else await this.ports.clear();
      if(this.ports.notices)await this.reminders.save(()=>linkPrefs());
      this.stop();this.children.clear();this.drafts.clear();this.moved.clear();this.state=emptyDesk();this.reading.clear();this.cursor=-1;this.selected++;
      this.loaded=true;this.failures=0;this.turns.clear();this.manual.clear();this.readingOnOpen=false;
      if(code)this.start(code);
      return true;
    }catch{this.state.error='storage';return false;}
    finally{this.busyStorage=false;this.state.loading=false;this.emit();}
  }
  reconnect():void{if(!this.busyStorage){this.stop();void this.restore();}}
  stop():void{
    ++this.generation;clearTimeout(this.handoff);this.state.queuePending=false;
    clearTimeout(this.retry);clearTimeout(this.heartbeat);clearTimeout(this.refollow);
    this.heartbeatSetting?.cancel();this.heartbeatPing?.cancel();this.imageRequest?.cancel();
    this.listing++;this.state.listFailed=false;this.state.refreshing=false;this.followed='';this.state.loaded=false;this.preview++;this.state.imagePending=false;this.state.imageRef=undefined;this.state.image='';
    // A new hello may succeed before sessions.list or the resumed snapshot.
    // Retain the last titles and drafts, never the old live activity.
    this.state.running=false;this.state.subagentsRunning=0;this.state.cached=!!this.state.rowsLoaded;
    for(const row of this.state.rows)row.busy=false;
    const connected=this.online,link=this.link;
    this.state.online=false;this.state.connecting=false;
    this.link=undefined;
    if(connected)this.connection(false);
    link?.close();
    this.roster=[];this.state.failure=undefined;this.state.searchFailure=undefined;this.state.online=false;this.state.connecting=false;this.state.pending=false;this.state.approvals=[];this.state.questions=[];
    for(const call of this.calls.values()){
      clearTimeout(call.timer);call.read?.fail('offline','');call.done(null);
    }
    this.calls.clear();
  }
  private start(code:string):void{
    const config=desktopPair(code);
    if(!config){this.state.error='pair';return;}
    this.stop();
    if(!this.reminders.current.enabled){
      this.state.address=config.address.authority;
      this.state.error='';this.emit();return;
    }
    const version=this.generation;
    this.started=Date.now();
    this.state.address=config.address.authority;this.state.error='';this.state.connecting=true;
    this.link=new DesktopSocket(this.ports.tls(),this.ports.codec,()=>void this.hello(version),
      value=>{if(this.generation===version)this.receive(JSON.parse(value));},
      error=>{if(version===this.generation)this.drop(error);});
    void this.link.connect(config);
    this.emit();
  }
  private drop(error:DesktopError):void{
    this.stop();this.state.error=error;
    this.state.reconnectReason=error==='network'||error==='timeout'?error:undefined;
    if(['network','timeout'].includes(error)){
      this.failures=Date.now()-this.started>10000?0:Math.min(this.failures+1,4);
      this.retry=setTimeout(()=>this.reconnect(),[300,1000,2000,4000,8000][this.failures]);
    }
    this.emit();
  }
  foreground(value:boolean):void{
    if(value===this.foregrounded)return;
    this.foregrounded=value;
    for(const listener of this.foregroundObservers)listener(value);
    if(!this.online){
      if(value&&['network','timeout'].includes(this.state.error))this.reconnect();
      return;
    }
    this.pulse();
    if(!value){
      if(this.followed)void this.call('sessions.unfollow',{sessionId:this.followed},true);
      this.followed='';clearTimeout(this.refollow);
    }else{
      void this.refresh();this.follow();
    }
  }
  private pulse():void{
    clearTimeout(this.heartbeat);
    // A foreground change replaces the ping loop even on the same socket.
    // Drop only its pending request ids so old deadlines cannot close this link.
    this.heartbeatSetting?.cancel();this.heartbeatPing?.cancel();
    const intervalMs=this.foregrounded?15000:60000;
    this.link?.heartbeat(intervalMs);
    if(this.state.features.includes('heartbeat')){
      this.heartbeatSetting=new DesktopRead();
      void this.call('client.heartbeat',{intervalMs},true,undefined,this.heartbeatSetting);
    }
    const version=this.generation;
    const tick=async():Promise<void>=>{
      const request=new DesktopRead();
      this.heartbeatPing=request;
      const result=await this.call('ping',{},true,undefined,request);
      if(request.cancelled||version!==this.generation||!this.online)return;
      if(!result){this.drop('timeout');return;}
      this.connection(true,true);
      if(intervalMs===(this.foregrounded?15000:60000)){
        clearTimeout(this.heartbeat);
        this.heartbeat=setTimeout(()=>void tick(),intervalMs);
      }
    };
    this.heartbeat=setTimeout(()=>void tick(),intervalMs);
  }
  private requestId(quiet=false):string{
    // Both the protocol envelope and a queued prompt require an ID from
    // the system. Never send a partial request or leave a local echo pending.
    try{
      const id=str(this.ports.uuid());
      if(id.trim())return id;
    }catch(_){/* Report a generic failure without exposing system details. */}
    if(!quiet){
      this.state.error='request';this.state.requestError='';this.state.failure=undefined;this.emit();
    }
    return '';
  }
  private call(op:string,fields:Frame={},quiet=false,fallback?:(code:string)=>boolean,read?:DesktopRead):Promise<Frame|null>{
    if(read?.cancelled)return Promise.resolve(null);
    const link=this.link;
    if(!link||(!this.state.online&&op!=='hello'))return Promise.resolve(null);
    const id=this.requestId(quiet);
    if(!id){
      if(op==='hello'||op==='sessions.follow')this.drop('request');
      return Promise.resolve(null);
    }
    if(op==='sessions.search'){this.lastSearch=id;this.state.searchFailure=undefined;}
    return new Promise(resolve=>{
      const limit=op==='commands.run'?300000:op==='sessions.fork'?60000:['hello','ping'].includes(op)?10000:op==='workspace.bytes'?120000:['attachments.image','team.set','workspace.read'].includes(op)||op.startsWith('schedule.')?60000:
        op==='sessions.prompt'&&(fields.images||fields.files)?120000:20000;
      const cancel=():void=>{
        const pending=this.calls.get(id);
        if(!pending)return;
        clearTimeout(pending.timer);this.calls.delete(id);pending.done(null);
      };
      const timer=setTimeout(()=>{
        if(!this.calls.has(id))return;
        if(op==='hello'||op==='ping'||op==='client.heartbeat'){this.drop('timeout');return;}
        // A timed-out operation is not evidence that the transport died.
        // Do not replay writes. Discard even a late success for this id.
        if(read)read.fail('timeout','');
        else if(!quiet){
          this.state.error='request';this.state.requestError='timeout';
          this.state.failure=desktopFailure('timeout','');this.emit();
        }
        cancel();
      },limit);
      this.calls.set(id,{op,done:resolve,timer,quiet,fallback,read,
        owner:op==='sessions.prompt'||op==='sessions.selectModel'?this.selected:undefined});
      read?.bind(cancel);
      try{
        if(!link.send(JSON.stringify({id,op,...fields}))){
          if(read){read.fail('too-large','');cancel();return;}
          clearTimeout(timer);this.calls.delete(id);this.state.error='large';resolve(null);this.emit();
        }
      }catch{
        // Frame encoding can fail synchronously. Drain the registered calls
        // and their timers before retrying the link. Never send a fallback frame.
        this.drop('network');
      }
    });
  }
  private async hello(version:number):Promise<void>{
    const before=Date.now();
    const data=await this.call('hello');
    if(version!==this.generation)return;
    if(data?.protocol!==1){this.drop('protocol');return;}
    this.state.latency=Math.max(0,Date.now()-before);
    this.state.online=true;this.state.connecting=false;this.state.reconnectReason=undefined;
    this.state.server=desktopServer(data);
    this.connection(true);
    this.state.features=Array.isArray(data.features)?data.features.map(str).filter(Boolean):[];
    this.pulse();
    void this.refreshCatalog();
    if(this.state.features.includes('schedule'))void this.schedules();
    this.state.questions=[];
    for(const frame of list(data.questions)){
      const pending=activeQuestion(frame);
      if(pending)this.state.questions=addQuestion(this.state.questions,pending);
    }
    this.state.approvals=list(data.approvals).map(approval).filter(a=>a.id&&a.sessionId);
    this.readingEnabled=this.state.features.includes('reading');
    this.applyReading(list(data.reading),true);
    this.emit();
    await this.refresh();
    if(version===this.generation&&this.state.sessionId)this.follow();
  }
  async refreshCatalog():Promise<void>{
    if(!this.state.online)return;
    const version=this.generation,request=++this.catalogRequest;
    const data=await this.call('models.list',{},true);
    // An unavailable controller or a stale reply says nothing about the last verified list.
    if(version!==this.generation||request!==this.catalogRequest||!this.state.online||!data||!Array.isArray(data.groups))return;
    this.state.catalog=readCatalog(data);
    this.emit();
  }
  dismissRejectedModel(sessionId:string):void{
    if(this.state.sessionId===sessionId&&this.state.error==='request'&&this.state.failure?.chooseModel){
      this.state.failure=undefined;this.state.error='';this.state.requestError='';this.emit();
    }
  }
  async selectModel(sessionId:string,choice:DeskModelSelection):Promise<boolean>{
    const s=this.state;
    if(!s.loaded||!sessionId||sessionId!==s.sessionId||!s.rows.some(row=>row.id===sessionId&&!row.subagent)||
      !validModelChoice(s,choice))return false;
    const data=await this.mutate('sessions.selectModel',{sessionId,provider:choice.provider,model:choice.model,
      reasoningEffort:choice.reasoningEffort});
    if(!data)return false;
    if(data.selected===false){s.error='request';this.emit();return false;}
    // Follow projections are authoritative, even if another desktop user
    // changed the selection while our response was in flight.
    return true;
  }
  async refreshList():Promise<void>{
    if(!this.state.online||this.state.refreshing)return;
    if(this.state.error==='request'){this.state.error='';this.state.requestError='';this.state.failure=undefined;}
    await this.refresh();
  }
  async refresh():Promise<void>{
    if(!this.state.online)return;
    const listing=++this.listing;
    this.state.listFailed=false;this.state.refreshing=true;this.emit();
    const data=await this.call('sessions.list');
    if(listing!==this.listing)return;
    this.state.refreshing=false;
    if(!data){this.state.listFailed=true;this.emit();return;}
    // Old plugins can omit workspaces. A malformed registry is not an
    // authoritative empty one. Keep the previous rows, paths and titles together.
    const sessions=list(data.sessions),workspaces=list(data.workspaces);
    const rows=sessions.map(row).filter(r=>r.id.trim());
    const validWorkspaces=workspaces.filter(w=>str(w.id).trim());
    if(!Array.isArray(data.sessions)||(sessions.length>0&&!rows.length)||
      (data.workspaces!==undefined&&!Array.isArray(data.workspaces))||(workspaces.length>0&&!validWorkspaces.length)){
      this.state.listFailed=true;this.state.error='request';this.state.requestError='';this.state.failure=undefined;
      this.emit();return;
    }
    this.state.rowsLoaded=true;this.state.cached=false;this.state.rows=rows;
    this.state.workPaths=validWorkspaces.map(w=>str(w.path));
    this.state.workspaces=validWorkspaces.map(w=>({id:str(w.id),title:str(w.title)}));
    if(!this.busyStorage)this.registry.save(this.state);
    this.emit();
  }
  async search(query:string):Promise<DesktopReferenceRow[]>{
    return (await this.searchSessions(query)||[]).map(row=>({
      ...row,title:[row.title,row.snippet].filter(Boolean).join(' · ')
    }));
  }
  async searchSessions(query:string):Promise<DesktopReferenceRow[]|null>{
    if(!query.trim())return [];
    const data=await this.call('sessions.search',{query:query.trim()},true);
    if(!data)return null;
    const rows=this.snapshot().rows;
    const result:DesktopReferenceRow[]=[];
    for(const item of list(data.items)){
      const r=rows.find(x=>x.id===item.sessionId&&!x.subagent&&!x.blank);
      if(r)result.push({...r,snippet:str(item.snippet)});
    }
    return result;
  }
  private applyReading(items:Frame[],baseline:boolean):void{
    if(baseline){this.reading.clear();this.turns.clear();this.manual.clear();}
    for(const item of items){
      const id=str(item.sessionId),turn=seq(item.completedTurn);
      if(!id)continue;
      this.reading.set(id,item.unread===true);
      if(turn>=0)this.turns.set(id,turn);
      if(item.manual===true)this.manual.add(id);else this.manual.delete(id);
      if(this.state.loaded&&this.followed===id)this.acknowledge(id);
    }
  }
  async changeSession(sessionId:string,action:SessionChange,title=''):Promise<boolean>{
    const target=this.state.rows.find(row=>row.id===sessionId);
    if(!canChangeSession(target,this.state.features,action,title))return false;
    const next=title.trim();
    const data=await this.mutate('sessions.'+action,action==='rename'?{sessionId,title:next}:{sessionId});
    if(!data)return false;
    const row=this.state.rows.find(item=>item.id===sessionId);
    if(!row)return false;
    if(action==='rename'){
      row.title=next;
      if(this.state.sessionId===sessionId)this.state.title=next;
    }else{
      // Pin and archive live in the desktop registry. A response or push
      // may update both flags, so never just invert the old local bit.
      if(typeof data.archived!=='boolean'||typeof data.pinned!=='boolean')return false;
      row.archived=data.archived;
      row.pinned=!row.archived&&data.pinned;
    }
    if(!this.busyStorage)this.registry.save(this.state);
    this.emit();
    return true;
  }
  async mark(sessionId:string,unread:boolean):Promise<void>{
    if(!this.readingEnabled||!this.online||!this.state.rows.some(row=>row.id===sessionId))return;
    const data=await this.mutate('reading.mark',{sessionId,action:unread?'unread':'read'});
    if(data?.ok===true){
      this.reading.set(sessionId,unread);
      if(unread)this.manual.add(sessionId);else this.manual.delete(sessionId);
      this.emit();
    }
  }
  private acknowledge(sessionId:string):void{
    if(!this.foregrounded||!this.readingEnabled)return;
    const throughTurn=this.turns.get(sessionId);
    if(this.readingOnOpen){
      this.readingOnOpen=false;this.manual.delete(sessionId);
      void this.call('reading.mark',{sessionId,action:'read'},true);
    }else if(this.reading.get(sessionId)&&!this.manual.has(sessionId)&&throughTurn!==undefined){
      void this.call('reading.mark',{sessionId,action:'acknowledge',throughTurn},true);
    }else return;
    this.reading.set(sessionId,false);
  }
  private follow():void{
    const sessionId=this.state.sessionId;
    if(!sessionId||!this.foregrounded||this.followed===sessionId||!this.online)return;
    this.followed=sessionId;this.state.loaded=false;
    void this.call('sessions.follow',{sessionId,afterSeq:this.cursor>=0?this.cursor:undefined});
  }
  select(id:string):void{
    if(this.state.sessionId===id)return;
    ++this.selected;clearTimeout(this.handoff);
    if(this.followed)void this.call('sessions.unfollow',{sessionId:this.followed},true);
    this.followed='';clearTimeout(this.refollow);
    this.readingOnOpen=!!id;
    this.cursor=-1;this.olderBefore=-1;this.attempt='';this.committed=-1;
    const old=this.state;
    const child=this.children.get(id);if(id&&!child)this.children.clear();
    this.state={...old,cards:[],imageRef:undefined,questions:old.questions.filter(q=>!!q.questionId),child,hasChildren:false,workflowLinks:[],subagentsRunning:0,commands:[],compact:false,model:null,usage:emptyUsage(),controls:emptyControls(),sessionId:id,title:child?.title||old.rows.find(r=>r.id===id)?.title||'',running:false,loaded:false,
      queue:[],queuePending:false,items:[],more:false,live:'',thinking:'',image:'',imagePending:false,pending:false};
    if(this.state.error==='request'&&this.state.failure?.chooseModel){
      this.state.error='';this.state.requestError='';this.state.failure=undefined;
    }
    if(id&&this.state.online)this.follow();
    this.emit();
  }
  async older():Promise<void>{
    if(this.olderBefore<0||!this.state.more)return;
    const selected=this.selected;
    const data=await this.call('sessions.older',{sessionId:this.state.sessionId,beforeSeq:this.olderBefore});
    if(!data||selected!==this.selected)return;
    this.history(data);this.emit();
  }
  private history(data:Frame):void{
    const frames=list(data.items);
    this.state.items=mergeDesktopMessages(this.state.items,frames);
    const first=seq(data.firstSeq);
    this.olderBefore=first>=0?first:seq(frames[0]?.seq);
    this.state.more=data.hasMore===true&&this.olderBefore>=0;
  }
  get supportsNotices():boolean{return !!this.ports.notices;}
  async sessionReminder(id:string,on:boolean):Promise<LinkResult>{
    if(this.state.sessionId!==id||!id||this.state.child)return 'storage';
    return this.reminders.save(prefs=>watchSession(prefs,id,on),on);
  }
  async childrenOfSession(read?:DesktopRead):Promise<ChildSession[]|null>{
    const current=this.selected,sessionId=this.state.sessionId;
    if(!this.online||!this.state.loaded||!sessionId)return null;
    const response=await this.call('sessions.subagents',{sessionId},!!read,undefined,read);
    if(!response||read?.cancelled||this.selected!==current)return null;
    const rows=childSessions(response);
    this.children.clear();
    for(const child of rows)if(child.mode!=='external'&&child.id!==sessionId)this.children.set(child.id,child);
    return rows;
  }
  private created(result:Frame|null):string{
    const id=createdSession(result);
    if(id&&result?.workspaceMoved&&typeof result.workspaceMoved==='object')this.moved.add(id);
    else if(id)this.moved.delete(id);
    return id;
  }
  workspaceMoved(id:string):boolean{return this.moved.has(id);}
  async branchPrompt(seq:number,edit?:string):Promise<BranchResult|null>{
    const s=this.state,version=this.generation,source=s.items.find(row=>row.seq===seq);
    if(!this.can('fork')||s.pending||s.child||source?.kind!==(edit===undefined?'assistant':'user'))return null;
    const point=rewindPoint(s.items,seq);
    if(!point)return null;
    const current=s.rows.find(r=>r.id===s.sessionId);
    const active=()=>s===this.state&&version===this.generation;
    const text=edit??point.text;
    s.pending=true;s.error='';s.requestError='';s.failure=undefined;this.emit();
    try{
      const response=point.at===undefined?
        await this.call('sessions.create',{workspaceId:current?.workspaceId||undefined,cwd:current?.workspaceId?undefined:current?.cwd}):
        await this.call('sessions.fork',{sessionId:s.sessionId,atSeq:point.at});
      if(!active())return null;
      const id=this.created(response);
      if(!id||id===s.sessionId){if(!s.error)s.error='request';return null;}
      const branch:BranchResult={id,moved:this.workspaceMoved(id),sent:false,hadFiles:!!point.files.length};
      void this.refresh();
      // A branch at an unconfirmed location must never receive the original message or image data.
      if(branch.moved)return branch;
      this.drafts.set(id,text);
      const images:DesktopImage[]=[];
      for(const ref of point.images){
        if(!active())return null;
        const data=await this.call('attachments.image',{ref:JSON.parse(ref)},true);
        if(!active())return null;
        const image=desktopImage('data:'+(str(data?.mediaType)||'image/jpeg')+';base64,'+str(data?.data));
        if(!image)return branch;
        images.push(image);
      }
      if(!text.trim()&&!images.length)return branch;
      const requestId=this.requestId();
      if(!requestId)return branch;
      const sent=await this.call('sessions.prompt',{sessionId:id,text,mode:'queue',requestId,
        images:images.length?images:undefined});
      if(!active())return null;
      branch.sent=sent?.accepted===true;
      if(branch.sent){this.drafts.delete(id);await this.reminders.sent(id);}
      return branch;
    }finally{if(active()){s.pending=false;this.emit();}}
  }
  async fork(atSeq?:number):Promise<string>{
    if(this.state.child||!this.can('fork')||atSeq!==undefined&&!this.state.items.some(item=>item.seq===atSeq&&item.kind==='turn_end'))return '';
    const selected=this.selected,sessionId=this.state.sessionId;
    const result=await this.mutate('sessions.fork',{sessionId,atSeq});
    const id=this.created(result);
    if(id&&selected===this.selected){void this.refresh();return id;}
    return '';
  }
  async compactSession():Promise<boolean>{
    if(this.state.child||!this.can('commands')||!this.state.compact||this.state.running)return false;
    const result=await this.mutate('commands.run',{sessionId:this.state.sessionId,line:'/compact'});
    return !!result&&result.kind!=='error';
  }
  private async discoverCommands():Promise<void>{
    if(!this.can('commands')||this.state.child)return;
    const selected=this.selected;
    const data=await this.call('commands.list',{sessionId:this.state.sessionId},true);
    if(selected!==this.selected)return;
    this.state.commands=readCommands(data?.commands);
    this.state.compact=this.state.commands.some(command=>command.name==='compact');
    this.emit();
  }
  async transcript():Promise<DeskMessage[]|null>{
    const selected=this.selected;
    if(!this.online||!this.state.loaded||!this.state.sessionId||this.state.child)return null;
    let before=this.olderBefore,rows=this.state.items,more=this.state.more;
    while(more){
      if(before<0)return null;
      const data=await this.call('sessions.older',{sessionId:this.state.sessionId,beforeSeq:before});
      if(!data||selected!==this.selected)return null;
      const frames=list(data.items),first=seq(data.firstSeq)>=0?seq(data.firstSeq):seq(frames[0]?.seq);
      if(first<0||first>=before)return null;
      rows=mergeDesktopMessages(rows,frames);before=first;more=data.hasMore===true;
    }
    return rows.filter(row=>!row.hidden);
  }
  async agentPresets():Promise<AgentPreset[]|null>{
    const generation=this.generation;
    if(!this.online)return null;
    if(!this.state.features.includes('presets'))return [];
    const data=await this.call('presets.list');
    if(!data||generation!==this.generation||!this.online)return null;
    this.roster=list(data.presets).filter(p=>!!str(p.id)).map(p=>({id:str(p.id),name:str(p.name)||str(p.id),
      description:str(p.description),isDefault:p.isDefault===true,broken:typeof p.broken==='string'?safeDiagnostic(p.broken):null}));
    return this.roster.map(p=>({...p}));
  }
  async create(workspaceId='',agentPreset=''):Promise<string>{
    if(agentPreset&&!this.roster.some(p=>p.id===agentPreset&&p.broken===null))return '';
    if(!agentPreset&&presetAction(this.roster)!=='default')return '';
    const response=await this.mutate('sessions.create',{workspaceId:workspaceId||undefined,agentPreset:agentPreset||undefined});
    if(!response)return '';
    const id=this.created(response);
    if(id)void this.refresh();
    else{
      this.state.error='request';this.state.requestError='session-create/no-id';
      this.state.failure=desktopFailure(this.state.requestError,'');this.emit();
    }
    return id;
  }
  private async mutate(op:string,fields:Frame):Promise<Frame|null>{
    const s=this.state;
    if(s.pending||!s.online)return null;
    s.pending=true;s.error='';s.requestError='';s.failure=undefined;this.emit();
    const version=this.generation;
    const data=await this.call(op,fields);
    if(this.state!==s||this.generation!==version)return null;
    s.pending=false;
    if((!data||data.accepted===false)&&!s.error)s.error='request';
    this.emit();
    return data?.accepted===false?null:data;
  }
  async schedules():Promise<void>{
    if(!this.state.features.includes('schedule'))return;
    // A refresh can race a reconnect or another list event. Keep a failed
    // read local to this page and retain the last successful schedule list.
    const request=++this.scheduleVersion,version=this.generation;
    const data=await this.call('schedule.list',{},true);
    if(version!==this.generation||request!==this.scheduleVersion||!this.state.online)return;
    this.state.scheduleFailed=!data;
    if(!data){this.emit();return;}
    this.state.schedules=list(data.items).map(readSchedule).filter(item=>item.id);
    this.state.scheduleReady=true;this.emit();
  }
  async historyPage(scheduleId:string,before=''):Promise<DeskHistory|null>{
    if(!this.state.features.includes('schedule'))return null;
    const data=await this.call('schedule.history',{scheduleId,before:before||undefined});
    return data?readHistory(data):null;
  }
  async saveSchedule(draft:DeskDraft,item?:DeskSchedule):Promise<string>{
    const reminders=this.state.features.includes('schedule-reminders');
    if(!this.state.features.includes('schedule')||reminders&&item?.status==='ended')return 'unsupported';
    const checked=checkDraft(draft,item,reminders);
    if(checked.problem)return checked.problem;
    if(item&&!Object.keys(checked.fields).length)return '';
    const data=item?await this.mutate('schedule.edit',{scheduleId:item.id,expectedUpdatedAt:item.updatedAt||undefined,patch:checked.fields}):
      await this.mutate('schedule.create',checked.fields);
    if(!data)return this.state.requestError||'request';
    await this.schedules();return '';
  }
  async scheduleAction(item:DeskSchedule,action:string):Promise<boolean>{
    if(!this.state.features.includes('schedule')||!['run','delete','pause','resume'].includes(action))return false;
    const scheduleId=item.id,expectedUpdatedAt=item.updatedAt||undefined;
    if(action!=='delete'&&(this.state.features.includes('schedule-reminders')||item.status==='ended'))return false;
    if(action==='run'&&item.running)return false;
    const result=action==='delete'?await this.mutate('schedule.delete',{scheduleId,expectedUpdatedAt}):
      action==='run'?await this.mutate('schedule.run',{scheduleId}):
      await this.mutate('schedule.edit',{scheduleId,expectedUpdatedAt,patch:{active:action==='resume'}});
    if(result||this.state.requestError==='conflict')await this.schedules();
    return !!result;
  }
  private can(feature:string):boolean{
    return this.online&&this.state.loaded&&!!this.state.sessionId&&this.state.features.includes(feature);
  }
  private async query(feature:string,op:string,fields:Frame,fallback?:(code:string)=>boolean,read?:DesktopRead):Promise<Frame|null>{
    if(!this.can(feature)){read?.fail(this.online?'unsupported':'offline','');return null;}
    const selected=this.selected;
    const data=await this.call(op,{...fields,sessionId:this.state.sessionId},!!read,fallback,read);
    return !read?.cancelled&&selected===this.selected?data:null;
  }
  private project(frame:Frame):void{
    this.state.controls=projectControls(this.state.controls,frame);
    this.emit();
  }
  async ledger(beforeSeq?:number):Promise<DeskLedger|null>{
    const data=await this.query('ledger','stats.turns',{beforeSeq});
    return data?readLedger(data):null;
  }
  // DesktopBridge.drafts is process-local. Forget and pairing clear all previous host drafts.
  draft(id:string):string{return this.drafts.get(id)||'';}
  setDraft(id:string,text:string):void{
    if(!id||this.snapshot().sessionId!==id)return;
    if(text)this.drafts.set(id,text);else this.drafts.delete(id);
  }
  async completeFiles(id:string,query:string,onError?:(code:string)=>void):Promise<DeskFileCandidate[]|null>{
    if(this.state.sessionId!==id||this.state.child||query.length>DESK_FILE_QUERY_LENGTH)return null;
    // The dialog owns its errors. A stale response must not replace the current session's notice.
    const selected=this.selected;
    let issue='';
    const data=await this.query('file-references','files.complete',{query:query.trim()},code=>{
      issue=code;
      return !!onError;
    });
    if(issue&&onError&&this.selected===selected)onError(issue);
    return data&&Array.isArray(data.items)?fileCandidates(data.items):null;
  }
  async files(path:string,search='',read?:DesktopRead):Promise<DeskDirectory|null>{
    if(!workspacePath(path))return null;
    const query=search.trim();
    const data=query?await this.query('browse','workspace.search',{query},undefined,read):
      await this.query('browse','workspace.list',{path},undefined,read);
    return data&&Array.isArray(query?data.matches:data.entries)?directory(data,path,!!query):null;
  }
  async previewFile(path:string,offset=1,read?:DesktopRead):Promise<DeskPreview|null>{
    if(!path||!workspacePath(path)||!Number.isSafeInteger(offset)||offset<1)return null;
    const type=workspaceType(path);
    const data=type?await this.query('browse','workspace.bytes',{path},undefined,read):
      await this.query('browse','workspace.read',{path,offset},undefined,read);
    if(!data)return null;
    const preview=workspacePreview(data,type,offset);
    if(!preview&&type){
      if(read)read.fail('unreadable','');else this.state.requestError='unreadable';
    }
    return preview;
  }
  async permissions():Promise<void>{
    const selected=this.selected;
    if(!this.can('permissions'))return;
    // Do not leave old choices actionable when a refreshed catalog fails.
    if(this.state.controls.permissions.length){
      this.state.controls={...this.state.controls,permissions:[]};
      this.emit();
    }
    const data=await this.call('permissions.catalog');
    if(!data||selected!==this.selected)return;
    const options=list(data.options).filter(o=>str(o.value)).map(o=>({value:str(o.value),name:str(o.name)||str(o.value),
      description:str(o.description)}));
    this.state.controls={...this.state.controls,permissions:options};
    this.emit();
  }
  async permission(preset:string,confirmed=false):Promise<boolean>{
    const controls=this.state.controls;
    if(!this.can('permissions')||!controls.permissions.some(o=>o.value===preset)||
      (needsPermissionConfirmation(preset)&&!confirmed))return false;
    const data=await this.mutate('permissions.set',{sessionId:this.state.sessionId,preset});
    if(!data)return false;
    this.project({permission:{currentValue:str(data.currentValue)||preset}});
    return true;
  }
  async plan(active:boolean):Promise<void>{
    if(!this.can('plan')||this.state.controls.planPending)return;
    const data=await this.mutate('plan.set',{sessionId:this.state.sessionId,active});
    if(!data)return;
    const controls=this.state.controls;
    this.state.controls={...controls,planReply:str(data.text),plan:data.kind==='error'?controls.plan:active};
    if(data.kind==='error')this.state.error='request';
    this.emit();
  }
  async goal(action:string,text=''):Promise<boolean>{
    const edit=action==='create'||action==='edit';
    if(!this.can('goal')||(edit?!text.trim():!['pause','resume','complete','clear'].includes(action)))return false;
    const data=await this.mutate('goal.act',{sessionId:this.state.sessionId,action,objective:edit?text.trim():undefined});
    if(!data||!('goal' in data))return false;
    this.project({goal:data.goal});return true;
  }
  async jobs():Promise<void>{
    const previous=this.state.controls.jobs;
    const data=await this.query('jobs','jobs.list',{});
    if(data&&previous===this.state.controls.jobs)this.project({jobs:data.jobs});
  }
  async jobOutput(jobId:string,from?:number,read?:DesktopRead):Promise<DeskJobOutput|null>{
    const job=this.state.controls.jobs.find(j=>j.id===jobId);
    if(!job||!this.foregrounded)return null;
    const data=await this.query('jobs','jobs.output',{jobId,from},undefined,read);
    if(!data)return null;
    const next=deskJob(object(data.job)),current=this.state.controls;
    if(!sameJobRun(job,current.jobs.find(row=>row.id===jobId)))return null;
    if(next.id&&(!sameJobRun(job,next)||next.id!==jobId)){
      // A job ID can be reused. Do not append the replacement process to the old output cursor.
      if(next.id===jobId)void this.jobs();
      return null;
    }
    if(next.id===jobId&&current.jobs.includes(job)){
      this.state.controls={...current,jobs:current.jobs.map(item=>item===job?next:item)};this.emit();
    }
    const status=this.state.controls.jobs.find(j=>j.id===jobId)?.status;
    return {text:str(data.text),gap:data.gap===true,next:num(data.next),running:status==='running'||status==='stopping'};
  }
  async killJob(jobId:string):Promise<void>{
    if(!this.can('jobs')||!this.state.controls.jobs.some(j=>j.id===jobId&&j.status==='running'))return;
    const data=await this.mutate('jobs.kill',{sessionId:this.state.sessionId,jobId});
    if(data)await this.jobs();
  }
  async team(enabled:boolean):Promise<void>{
    if(!this.can('team'))return;
    const data=await this.mutate('team.set',{sessionId:this.state.sessionId,enabled});
    if(data){
      this.state.controls={...this.state.controls,team:data.enabled===true};this.emit();
    }
  }
  async retryTurn(at:number):Promise<'retry'|'resent'|'failed'>{
    const s=this.state,version=this.generation;
    const prompt=failedPrompt(s.items,at);
    if(!s.sessionId||!s.loaded||s.pending||s.running||s.child||!s.online||!prompt||s.queue.length)return 'failed';
    s.pending=true;s.error='';s.requestError='';s.failure=undefined;this.emit();
    const active=()=>this.generation===version&&this.state===s;
    let fallback=false;
    try{
      const requestId=this.requestId(),sessionId=s.sessionId;
      if(!requestId)return 'failed';
      const response=await this.call('sessions.retry',{sessionId,requestId},false,code=>{
        fallback=code==='unsupported'||code==='unknown-op';
        return fallback;
      });
      if(!active())return 'failed';
      if(response?.accepted===true)return 'retry';
      if(fallback){
        const ready=()=>active()&&!s.running&&!s.queue.length&&failedPrompt(s.items,at)===prompt;
        const images:DesktopImage[]=[];
        for(const ref of prompt.images){
          if(!ready())return 'failed';
          const data=await this.call('attachments.image',{ref:JSON.parse(ref)},true);
          const image=desktopImage('data:'+(str(data?.mediaType)||'image/jpeg')+';base64,'+str(data?.data));
          if(!image){if(active()&&!s.error)s.error='request';return 'failed';}
          images.push(image);
        }
        // A retried user prompt never runs as a slash command. Do not resend displayed file paths as text.
        const text=prompt.prompt||'';
        if(ready()&&(text.trim()||images.length)){
          const result=await this.call('sessions.prompt',{sessionId,text,mode:'queue',images:images.length?images:undefined,requestId});
          if(result?.accepted===true&&active()){await this.reminders.sent(sessionId);return 'resent';}
        }
      }
      if(active()&&!s.error)s.error='request';
      return 'failed';
    }finally{if(active()){s.pending=false;this.emit();}}
  }
  private async slash(line:string):Promise<boolean|null>{
    const s=this.state,version=this.generation;
    if(!s.online||s.pending)return false;
    s.pending=true;s.error='';s.requestError='';s.failure=undefined;this.emit();
    let fallback=false;
    const result=await this.call('commands.run',{sessionId:s.sessionId,line},false,code=>{
      fallback=code==='unknown-command';return fallback;
    });
    if(s!==this.state||version!==this.generation)return false;
    s.pending=false;
    if(result?.kind==='error'){s.error='request';s.failure=desktopFailure('command',str(result.text));}
    this.emit();
    return fallback?null:!!result&&result.kind!=='error';
  }
  async send(text:string,urls:string[]=[],files:DesktopUpload[]=[]):Promise<boolean>{
    if(files.length&&(!this.can('files')||this.state.child||!filesAllowed(files)))return false;
    if(this.state.child&&this.state.child.mode!=='continuable')return false;
    if(!this.state.sessionId||(!text.trim()&&!urls.length&&!files.length)||!this.state.loaded)return false;
    if(this.state.child){
      if(urls.length)return false;
      const requestId=this.requestId();
      if(!requestId)return false;
      const response=await this.mutate('subagents.prompt',{childSessionId:this.state.sessionId,text:text.trim(),mode:'queue',
        requestId,timeZone:Intl.DateTimeFormat().resolvedOptions().timeZone});
      return response?.accepted===true;
    }
    const line=!files.length&&!urls.length&&this.can('commands')?commandLine(this.state.commands,text):'';
    if(line){
      const state=this.state,version=this.generation,result=await this.slash(line);
      if(result!==null)return result;
      if(state!==this.state||version!==this.generation)return false;
    }
    const images:DesktopImage[]=[];
    for(const url of urls){
      const image=desktopImage(url);
      if(!image){this.state.error='request';this.emit();return false;}
      images.push(image);
    }
    const s=this.state;
    if(s.pending||!s.online)return false;
    const requestId=this.requestId();
    if(!requestId)return false;
    if(s.running&&s.features.includes('queue-by-request')){
      const echo:DeskQueued={id:'echo-'+requestId,rpcId:requestId,text:[text.trim(),...files.map(file=>file.name)].filter(Boolean).join('\n'),steering:false,echo:true,leaving:0};
      s.queue=s.queue.concat(echo);
    }
    const data=await this.mutate('sessions.prompt',{sessionId:s.sessionId,text:text.trim(),mode:'queue',
      images:images.length?images:undefined,files:files.length?files:undefined,requestId});
    if(data?.accepted!==true&&s===this.state){
      s.queue=s.queue.filter(row=>!row.echo||row.rpcId!==requestId);this.emit();
    }
    if(data?.accepted===true&&!s.child)await this.reminders.sent(s.sessionId);
    return data?.accepted===true;
  }
  private updateQueue(frame:Frame):void{
    const s=this.state;
    clearTimeout(this.handoff);
    const now=Date.now();
    s.queue=desktopQueue(s.queue,frame,s.running,now);
    const leaving=s.queue.filter(row=>row.leaving>0);
    if(leaving.length){
      const first=leaving.reduce((time,row)=>Math.min(time,row.leaving),now);
      this.handoff=setTimeout(()=>{this.updateQueue({});this.emit();},Math.max(0,first+DESK_HANDOFF_MS-now));
    }
  }
  async queueAction(id:string,steer:boolean):Promise<boolean>{
    const s=this.state,version=this.generation;
    const item=s.queue.find(row=>row.id===id&&!row.steering);
    if(!s.loaded||!s.online||s.queuePending||!item)return false;
    s.queuePending=true;s.error='';s.requestError='';this.emit();
    const data=await this.call('sessions.queue',{sessionId:s.sessionId,action:steer?'steer':'remove',
      itemId:item.echo?undefined:id,requestId:item.echo?item.rpcId:undefined});
    if(this.state!==s||this.generation!==version)return false;
    s.queuePending=false;
    const accepted=data?.accepted===true;
    if(accepted||s.requestError==='not-queued'){
      const matches=(row:DeskQueued):boolean=>row.id===id||!!item.rpcId&&row.rpcId===item.rpcId;
      if(steer&&accepted)s.queue=s.queue.map(row=>matches(row)?{...row,steering:true}:row);
      else s.queue=s.queue.filter(row=>!matches(row));
      if(steer&&!accepted){s.error='';s.requestError='';}
    }else if(!s.error)s.error='request';
    this.emit();
    return accepted;
  }
  async cancel():Promise<void>{
    if(this.state.child){
      if(this.state.child.mode==='continuable')await this.mutate('subagents.interrupt',{childSessionId:this.state.sessionId});
      return;
    }
    if(this.state.sessionId)await this.mutate('sessions.cancel',{sessionId:this.state.sessionId});
  }
  async answerQuestion(target:DesktopQuestion,answers:DesktopAnswer[]):Promise<QuestionResult>{
    const selected=this.selected,version=this.generation,s=this.state,key=questionKey(target);
    const current=s.questions.find(q=>q.sessionId===s.sessionId&&questionKey(q)===key);
    if(!current||JSON.stringify(current)!==JSON.stringify(target))return 'closed';
    if(!this.can('questions')||s.pending||!validAnswers(current,answers))return 'error';
    const reply=answers.map(a=>({id:a.id,selected:a.selected.slice(),custom:a.custom?.trim()||undefined}));
    s.pending=true;s.error='';s.requestError='';s.failure=undefined;this.emit();
    const response=current.questionId?
      await this.call('question.answer',{questionId:current.questionId,answers:reply}):
      await this.call('question.reply',{sessionId:current.sessionId,callId:current.callId,answers:reply});
    if(version!==this.generation||selected!==this.selected||this.state!==s)return 'closed';
    s.pending=false;
    if(response&&typeof response.accepted==='boolean')s.questions=s.questions.filter(q=>questionKey(q)!==key);
    this.emit();
    return response?.accepted===true?'sent':response?.accepted===false?'closed':'error';
  }
  async answer(id:string,allow:boolean):Promise<void>{
    if(!this.state.approvals.some(a=>a.sessionId===this.state.sessionId&&a.id===id))return;
    const response=await this.mutate('approval.answer',{approvalId:id,outcome:allow?'allowed-once':'rejected'});
    if(response?.accepted===true)this.dismissApproval(id);
  }
  private dismissApproval(id:string):void{
    this.state.approvals=this.state.approvals.filter(a=>a.id!==id);this.emit();
  }
  async image(ref:string):Promise<void>{
    if(ref&&!this.state.items.some(i=>i.images.includes(ref)))return;
    this.imageRequest?.cancel();
    const active=++this.preview;
    this.state.image='';this.state.imageRef=ref||undefined;
    if(!ref){this.state.imagePending=false;this.emit();return;}
    const selected=this.selected;
    const request=new DesktopRead();this.imageRequest=request;
    this.state.imagePending=true;this.emit();
    const data=await this.call('attachments.image',{ref:JSON.parse(ref)},true,undefined,request);
    if(request.cancelled||active!==this.preview||selected!==this.selected)return;
    this.state.imagePending=false;
    const url='data:'+(str(data?.mediaType)||'image/jpeg')+';base64,'+str(data?.data);
    if(desktopImage(url))this.state.image=url;
    // Keep the failed reference for viewer retry. Other desktop errors are unrelated.
    this.emit();
  }
  private async itemData(op:string,feature:string,kind:string,at:number,index?:number):Promise<Frame|null>{
    const selected=this.selected;
    if(!this.state.features.includes(feature)||!this.state.items.some(i=>i.seq===at&&i.kind===kind))return null;
    const data=await this.call(op,{sessionId:this.state.sessionId,seq:at,index});
    return selected===this.selected?data:null;
  }
  async fullResult(at:number):Promise<DesktopResult|null>{
    const data=await this.itemData('tools.result','tool-result','tool_result',at);
    return typeof data?.text==='string'?{text:data.text,truncated:data.truncated===true}:null;
  }
  async changes(at:number):Promise<DesktopChanges|null>{
    const data=await this.itemData('changes.summary','changes','changes',at);
    if(!data?.available)return null;
    const files=list(data.files).map((file,index)=>({index,name:str(file.display)||str(file.path),
      added:Math.max(0,seq(file.added)),deleted:Math.max(0,seq(file.deleted))}));
    return {files,total:Math.max(files.length,seq(data.total))};
  }
  async diff(at:number,index:number):Promise<DesktopDiff|null>{
    const data=await this.itemData('changes.diff','changes','changes',at,index);
    if(!data?.available)return null;
    const content=list(data.hunks).map(hunk=>'@@ -'+seq(hunk.oldStart)+' +'+seq(hunk.newStart)+' @@\n'+
      (Array.isArray(hunk.lines)?hunk.lines.map(str).join('\n'):'')).join('\n');
    return {kind:str(data.kind)||'text',lines:unifiedLines(data.hunks),truncated:data.truncated===true,coarse:data.coarse===true,content};
  }
  async actOnCard(card:DeskCard,verb:string,confirmed=false):Promise<CardAnswer|null>{
    const s=this.state,current=s.cards.find(c=>c.id===card.id);
    if(!this.can('action-cards')||s.child||s.pending||!current||current.title!==card.title||
      current.action!==card.action||current.phase!==card.phase||!canActCard(current,verb,confirmed))return null;
    const version=this.generation;
    s.pending=true;this.emit();
    const reply=await this.call('actionCards.act',{sessionId:s.sessionId,cardId:current.id,verb},true);
    if(s!==this.state||this.generation!==version)return null;
    s.pending=false;
    const result=reply?cardAnswer(reply):null;
    // A newer host projection supersedes the in-flight result.
    if(result?.phase&&s.cards.includes(current))s.cards=s.cards.map(c=>c===current?{...c,phase:result.phase}:c);
    this.emit();return result;
  }
  private receive(frame:Frame):void{
    const s=this.state,id=str(frame.sessionId),current=!!id&&id===s.sessionId;
    if(frame.t==='res'){
      const key=str(frame.id),call=this.calls.get(key);
      if(!call)return;
      clearTimeout(call.timer);this.calls.delete(key);call.read?.settle();
      if(!frame.ok){
        const error=object(frame.error),code=str(error.code),failure=desktopFailure(code,str(error.message));
        call.read?.fail(code,str(error.message));
        const recovered=recoveredSession(call.op,code,str(error.message));
        if(recovered){call.done({sessionId:recovered,workspaceMoved:{}});return;}
        if(!call.quiet&&!call.fallback?.(code)&&(call.owner===undefined||call.owner===this.selected)){
          s.error='request';s.requestError=code;s.failure=failure;
        }else if(call.op==='sessions.search'&&this.lastSearch===key)s.searchFailure=failure;
      }
      call.done(frame.ok?object(frame.data):null);this.emit();return;
    }
    if(frame.t==='tunnel'&&s.server){s.server={...s.server,tunnel:desktopTunnel(frame)};this.emit();return;}
    if(frame.t==='schedule')void this.schedules();
    const visible=this.foregrounded?this.followed:'';
    if(frame.t==='question'){
      const q=activeQuestion(object(frame.question));
      if(q&&!s.questions.some(item=>item.questionId===q.questionId)){
        s.questions=addQuestion(s.questions,q);
        void this.reminders.event({t:'question',sessionId:q.sessionId},visible);
      }
    }
    if(frame.t==='question-done'&&str(frame.questionId))s.questions=s.questions.filter(q=>q.questionId!==frame.questionId);
    if(frame.t==='session-removed')s.questions=s.questions.filter(q=>q.sessionId!==id);
    if(frame.t==='approval'){
      const next=approval(object(frame.approval));
      if(next.id&&next.sessionId&&!s.approvals.some(a=>a.id===next.id)){
        s.approvals=s.approvals.concat(next);void this.reminders.event({t:'approval',sessionId:next.sessionId},visible);
      }
    }
    if(frame.t==='approval-done')this.dismissApproval(str(frame.approvalId));
    if(frame.t==='reading'){
      this.applyReading(list(frame.items),frame.baseline===true);
    }
    if(frame.t==='session'||frame.t==='session-removed'||frame.t==='workspaces')void this.refresh();
    if(frame.t==='session-removed')this.drafts.delete(id);
    if(frame.t==='session-removed'&&current){s.loaded=false;s.error='request';}
    const r=s.rows.find(candidate=>candidate.id===id);
    if(frame.t==='turn'&&id){
      const notice=desktopCompletion(id,seq(frame.turn),str(frame.reason)||'completed',seq(frame.subagentsRunning),r);
      if(!notice||!this.publishCompletion(notice))void this.reminders.event(frame,visible);
    }
    if(r&&frame.t==='session-flags'){r.archived=frame.archived===true;r.pinned=frame.pinned===true;}
    if(r&&frame.t==='activity')r.updatedAt=seq(frame.updatedAt);
    if(frame.t==='projection'&&typeof frame.title==='string'){if(r)r.title=frame.title;if(current)s.title=frame.title;}
    if(frame.t==='status'){
      if(r)r.busy=frame.running===true||seq(frame.subagentsRunning)>0;
      if(current)s.running=frame.running===true;
    }
    if(current&&this.followed===id){
      if(frame.t==='snapshot'&&(!frame.resumed||seq(frame.cursor)>=this.cursor)){
        s.model=modelSelection(frame.model)||s.model;
        s.questions=projectQuestions(s.questions,id,frame.questions);
        s.controls=projectControls(s.controls,frame);s.usage=usageProjection(s.usage,frame);
        this.acknowledge(id);
        if(!frame.resumed){s.items=[];this.history(frame);}
        else s.items=mergeDesktopMessages(s.items,list(frame.items));
        this.cursor=seq(frame.cursor);s.loaded=true;s.running=frame.running===true;
        s.hasChildren=list(frame.subagents).length>0||seq(frame.subagentsRunning)>0;
        void this.discoverCommands();
        if(typeof frame.title==='string')s.title=frame.title;
        this.updateQueue(frame);
        const live=object(frame.live);
        this.resetLive(str(live.attemptId));this.delta(list(live.blocks));
      }
      if((frame.t==='snapshot'||frame.t==='projection')&&Array.isArray(frame.cards))s.cards=readCards(frame.cards);
      else if(frame.t==='snapshot'&&!frame.resumed)s.cards=[];
      if(Array.isArray(frame.subagents)){
        s.hasChildren=frame.subagents.length>0;
        s.workflowLinks=childSessions({children:frame.subagents}).filter(c=>c.mode!=='external'&&c.id!==id).map(c=>c.id);
      }else if(frame.t==='snapshot'&&!frame.resumed)s.workflowLinks=[];
      if('subagentsRunning' in frame||frame.t==='snapshot'&&!frame.resumed){
        s.subagentsRunning=Math.max(0,seq(frame.subagentsRunning));
        if(s.subagentsRunning)s.hasChildren=true;
      }
      if(frame.t==='projection'&&Array.isArray(frame.queue))this.updateQueue(frame);
      if(frame.t==='status'&&!s.running)this.updateQueue(frame);
      if(frame.t==='projection'){
        s.questions=projectQuestions(s.questions,id,frame.questions);
        s.usage=usageProjection(s.usage,frame);
        if('model' in frame)s.model=modelSelection(frame.model)||s.model;
      }
      if(frame.t==='projection'||frame.t==='jobs')s.controls=projectControls(s.controls,frame);
      if(frame.t==='item'){
        const f=object(frame.item),at=seq(f.seq);
        s.items=mergeDesktopMessages(s.items,[f]);
        if(at>this.cursor){
          this.cursor=at;
          if(f.k==='turn_start')s.running=true;
          if(f.k==='turn_end'){s.running=false;this.resetLive('');}
        }
        if(f.k==='user'||f.k==='turn_end')this.updateQueue(frame);
        if(f.k==='assistant'&&at===this.committed)this.resetLive('');
      }
      if(frame.t==='live'){
        const attempt=str(frame.attemptId);
        if(frame.op==='start'){this.resetLive(attempt);s.running=true;}
        if(attempt===this.attempt){
          if(frame.op==='delta')this.delta(list(frame.deltas));
          if(frame.op==='end'){
            this.committed=seq(frame.seq);
            if(!frame.committed||this.committed<0||s.items.some(i=>i.seq===this.committed))this.resetLive('');
          }
        }
      }
      if(frame.t==='follow-end'){
        this.followed='';s.loaded=false;clearTimeout(this.refollow);
        this.refollow=setTimeout(()=>this.follow(),500);
      }
      if(frame.t==='follow-error'||frame.t==='error')s.error='request';
    }
    this.emit();
  }
  private resetLive(attempt:string):void{
    this.attempt=attempt;this.committed=-1;this.state.live='';this.state.thinking='';
  }
  private delta(parts:Frame[]):void{
    for(const part of parts){
      if(part.kind==='text')this.state.live+=str(part.text);
      if(part.kind==='reasoning')this.state.thinking+=str(part.text);
      if(part.kind==='tool')this.state.thinking+=str(part.name)+str(part.text);
    }
  }
}

import {DesktopRead} from './desktopRead';
import {BranchResult,rewindPoint} from './desktopBranches';
import {DeskCard,CardAnswer,canActCard} from './desktopToolDetail';
import {toolExample} from './desktopToolExample';
import {workflowExample} from './desktopWorkflowExample';
import {DeskFileCandidate,fileCandidates} from './desktopFileReference';
// Test fixture for PangDesktopLinkedPreview only. No device, socket, credentials,
// files or network. Protocol behavior is exercised separately against dsh-bridge.
import { DeskModelSelection, readCatalog, validModelChoice } from './desktopModels';
import { canChangeSession,SessionChange } from './desktopSessionChange';
import { chatExample } from './desktopExample';
import { ChildSession, childSessions } from './desktopSession';
import { list } from './desktopControls';
import { toggleGroup, watchSession } from './desktopReminders';
import { DesktopClient,DeskMessage,DeskState,emptyDesk,mergeDesktopMessages } from './desktopClient';
import { desktopReferenceRows,desktopReferenceWorkspaces,DesktopReferenceRow } from './desktopReference';
import { DeskDirectory, DeskLedger, DeskPreview, directory, emptyUsage, readLedger, usageProjection,
  workspacePreview } from './desktopInspect';
import { DeskDraft, DeskHistory, DeskSchedule, checkDraft, readHistory, readSchedule } from './desktopSchedules';
import {AgentPreset,desktopFailure} from './desktopFailure';
import {DesktopQuestion,DesktopAnswer,QuestionResult,activeQuestion,projectQuestions,validAnswers,questionKey} from './desktopQuestions';
import { DeskControls, DeskFrame, DeskJobOutput, emptyControls, object, projectControls } from './desktopControls';
import { DeskQueued,desktopQueue } from './desktopQueue';
import { previewController } from '../../foundation/previewFixture';
import { FoundationController } from '../../foundation/controller';

function unavailable():never{throw Error('DESKTOP_PREVIEW_OFFLINE');}
function itemMessage(seq:number,kind:string,text:string,tool='',detail=''):DeskMessage{
  return {seq,kind,text,tool,detail,images:[],metadata:'',truncated:false,failed:false,omitted:0,signal:''};
}

import { desktopServer,changeLinkSetting,LinkOption,LinkResult } from './desktopLink';
class LinkedPreview extends DesktopClient {
  private view:DeskState=emptyDesk();
  private observers=new Set<()=>void>();
  private threads=new Map<string,DeskMessage[]>();
  private inbox=new Map<string,DeskQueued[]>();
  private selectedModels=new Map<string,DeskModelSelection>();
  private settings=new Map<string,DeskControls>();
  private tasks=new Map<string,DeskFrame>();
  private reports=new Map<string,DeskFrame[]>();
  private firstStatusWrite=true;
  private firstHistory=true;
  private firstReferenceSearch=true;
  private firstLogRead=true;
  private textPages=0;
  private firstPermissionRead=true;
  private terminalLogs=false;
  private example=false;
  private sequence=0;
  private workspaceReads=-1;
  private suggestions:DeskCard[]=[];
  constructor(exampleSchedules:boolean=false,tools:boolean=false,emptyWorkspace:boolean=false){
    super({read:unavailable,save:unavailable,clear:unavailable,tls:unavailable,uuid:unavailable,
      codec:{encode:unavailable,decode:unavailable,base64:unavailable,random:unavailable,sha1:unavailable}});
    if(emptyWorkspace){
      // DesktopGroupTouch38Test.kt uses the same connected empty workspace
      // on the phone and on the cover display, without a first-visit tip.
      this.example=true;this.workspaceReads=0;
      this.view={...emptyDesk(),address:'fixture',latency:42,online:true,rowsLoaded:true,
        server:desktopServer({version:'0.9.0'}),features:['presets'],workspaces:[{id:'fixture',title:'示例工作区'}],
        workPaths:['/fixture/empty']};
      return;
    }
    this.threads.set('s1',[itemMessage(1,'user','检查登录页的空值处理。'),
      itemMessage(2,'tool_result','','read_file','Login.ets · 24'),
      itemMessage(3,'assistant','找到了一个没有处理空值的分支。')]);
    this.view={...emptyDesk(),address:'studio.example',latency:18,online:true,
      rowsLoaded:true,server:desktopServer({version:'0.5.0',runtime:'desktop',dsh:{version:'0.2.2',api:['events']},tunnel:{state:'connected'}}),
      features:['reading','pin','archive','titles','schedule','plan','queue-by-request','browse','context-breakdown','ledger'],scheduleReady:true,
      rows:desktopReferenceRows().map(row=>({...row,updatedAt:Date.now()-(510-row.updatedAt)*60000})),workspaces:desktopReferenceWorkspaces(),workPaths:['/example/web'],
      approvals:[{id:'check',sessionId:'s1',tool:'review',reason:'核对登录页面的改动。'}]};
    this.terminalLogs=tools;
    if(tools){
      // DesktopScreensRenderTest.controlGoal/controlJobs. These are labels and
      // in-memory statuses only, never run commands in a screenshot fixture.
      this.settings.set('s6',projectControls(emptyControls(),{permission:{currentValue:'workspace-write'},
        plan:{active:true,pending:false},goal:{objective:'把登录流程的单测补齐并全部跑通',phase:'paused',rounds:4,maxRounds:10},
        jobs:[{id:'bash-1',kind:'bash',label:'npm run dev -- --port 5173',status:'running',progress:'watching for changes'},
          {id:'bash-2',kind:'bash',label:'npm test',status:'completed',exitCode:1},
          {id:'wf-1',kind:'workflow',label:'release-check',status:'killed'}]}));
      const rows=mergeDesktopMessages([],toolExample);
      this.threads.set('s2',rows);
      this.suggestions=rows.map(r=>r.card).filter((c):c is DeskCard=>!!c);
      this.view.features.push('action-cards');
    }
    if(exampleSchedules){
      this.example=true;this.view.approvals=[];
      this.threads.set('s6',mergeDesktopMessages([],workflowExample));
      // DesktopScreensRenderTest.kt / questionSheetLight and planReviewSheetLight
      this.view.features.push('questions');
      this.view.questions=[activeQuestion({id:'q1',sessionId:'s4',callId:'call',questions:[
        {id:'fmt',question:'周报用什么格式？',options:[{label:'Markdown',description:'直接贴进飞书'},{label:'PDF'}]},
        {id:'parts',question:'要包含哪些部分？',options:[{label:'进度'},{label:'风险'},{label:'下周计划'}],multiSelect:true}]})!,
        activeQuestion({id:'p',sessionId:'s4',questions:[{id:'plan',question:'批准这个计划吗？',
          detail:'## 计划\n1. 给 `validate()` 加判空\n2. 补充登录表单单测\n3. 跑一遍回归',options:[{label:'批准'},{label:'修改'}],
          intent:{kind:'plan-review',approve:'批准'}}]})!];
      this.view.questions=projectQuestions(this.view.questions,'s4',{active:[{callId:'wait',state:'continued',
        questions:[{id:'name',question:'这份文件怎么命名？'}]}]});
      this.view.rows=this.view.rows.map(row=>row.id==='s1'?{...row,busy:false}:row);
      this.threads.set('s1',mergeDesktopMessages([],list(chatExample.items)));
      this.threads.set('s2',[itemMessage(1,'user','帮我检查构建记录。'),
        {...itemMessage(2,'turn_end','rate limited: try again later'),failure:desktopFailure('','rate limited: try again later')}]);
      this.threads.set('c9',[itemMessage(1,'assistant','检查注册页 已完成')]);
      // DesktopScreensRenderTest.kt / deskSchedules. Use the local date so
      // the fixture preserves the screenshot's relative day across time zones.
      const day=new Date();day.setHours(11,54,0,0);
      const now=day.getTime(),timeZone=Intl.DateTimeFormat().resolvedOptions().timeZone;
      this.tasks.set('a',{id:'a',title:'早报',prompt:'总结昨天合并的提交和还开着的 PR',status:'active',kind:'weekly',
        scheduledAt:new Date(now+3600000).toISOString(),updatedAt:'1',target:{kind:'session',sessionId:'s2'},
        rule:{kind:'weekly',time:'09:00:00.000',timeZone,weekdays:[1,2,3,4,5]}});
      this.tasks.set('b',{id:'b',title:'盯 CI',prompt:'看一眼主分支 CI，失败就把原因写下来',status:'active',kind:'every',
        scheduledAt:new Date(now+600000).toISOString(),running:true,updatedAt:'2',rule:{kind:'every',everySeconds:1800}});
      this.tasks.set('c',{id:'c',title:'周报',prompt:'生成本周周报',status:'paused',kind:'cron',updatedAt:'3',
        rule:{kind:'cron',expression:'0 17 * * 5',timeZone}});
      this.tasks.set('d',{id:'d',title:'发版提醒',prompt:'提醒我检查发版清单',status:'ended',kind:'at',updatedAt:'4',
        lastDelivery:{messageId:'x',deliveredAt:new Date(now-86400000).toISOString(),targetSessionId:'s4'}});
      this.sequence=4;this.listSchedules();
    }
  }
  protected override indicatorState():DeskState{return this.view;}
  override observePassive(fn:()=>void):()=>void{return this.observe(fn);}
  override observe(fn:()=>void):()=>void{
    this.observers.add(fn);fn();return ()=>this.observers.delete(fn);
  }
  override snapshot():DeskState{
    const state=this.view;
    const extra=this.example&&state.sessionId==='s1'?['fork','commands','file-references']:state.sessionId==='s6'?(this.terminalLogs?['permissions','goal','jobs']:['permissions','goal']):state.sessionId==='s4'?['jobs','team']:[];
    const sessionExample=this.terminalLogs&&state.sessionId==='s6';
    const features=sessionExample?['plan'].concat(extra):state.features.concat(extra);
    const server=sessionExample&&state.server?{...state.server,version:'1.1.3'}:state.server;
    return {...state,server,cards:state.sessionId==='s2'?this.suggestions:[],features,rows:state.rows.map(row=>({...row,attention:state.approvals.some(a=>a.sessionId===row.id)||state.questions.some(q=>q.sessionId===row.id)})),
      questions:state.questions.filter(q=>q.sessionId===state.sessionId),approvals:state.approvals.filter(a=>a.sessionId===state.sessionId),items:this.threads.get(state.sessionId)||[]};
  }
  private publish():void{for(const fn of this.observers)fn();}
  override dismissRejectedModel(sessionId:string):void{
    if(this.view.sessionId!==sessionId||!this.view.failure?.chooseModel)return;
    this.view={...this.view,error:'',requestError:'',failure:undefined};this.publish();
  }
  override select(id:string):void{
    this.dismissRejectedModel(this.view.sessionId);
    const row=this.view.rows.find(entry=>entry.id===id);
    this.view={...this.view,sessionId:id,title:row?.title||'',loaded:!!row,running:!!row?.busy,queue:this.inbox.get(id)||[]};
    const parent=this.example&&id==='s1';
    this.view.commands=parent?[{name:'compact',description:'压缩上下文',hint:''}]:[];this.view.workflowLinks=this.example&&id==='s6'?['c8']:[];this.view.hasChildren=parent||this.view.workflowLinks.length>0;this.view.compact=parent;
    this.view.child=this.example&&id==='c9'?this.childExamples()[0]:undefined;
    if(this.example&&id==='c8')this.view.child=this.childExamples().find(c=>c.id==='c8');
    if(this.view.child){this.view.title=this.view.child.title;this.view.loaded=true;}
    const controlsExample=this.terminalLogs&&id==='s6';
    this.view.catalog=controlsExample?readCatalog({
      default:{provider:'deepseek',model:'deepseek-v4-pro'},groups:[{id:'deepseek',name:'DeepSeek',
        models:[{id:'deepseek-v4-pro',name:'DeepSeek V4 Pro',reasoning:{efforts:[{id:'off'},{id:'high'}],defaultEffort:'high'}}]}]
    }):id==='s1'?readCatalog({
      default:{provider:'studio',model:'fast'},groups:[{id:'studio',name:'Studio',models:[
        {id:'fast',name:'Swift'},{id:'deep',name:'Reason',reasoning:{efforts:[{id:'low'},{id:'medium'},{id:'high'}],defaultEffort:'high'}}
      ]}]
    }):readCatalog();
    this.view.model=this.selectedModels.get(id)||null;
    this.view.controls=this.settings.get(id)||emptyControls();
    this.view.usage=parent||controlsExample?usageProjection(emptyUsage(),chatExample):id==='s2'?usageProjection(emptyUsage(),{
      pressure:{pressureTokens:1536,contextWindow:8192},breakdown:{system:512,tools:256,messages:768},
      usage:{uncachedInputTokens:2048,cacheReadTokens:1024,cacheWriteTokens:128,outputTokens:640},
      stats:{turns:1,steps:3,llmMs:2800,toolMs:650}
    }):emptyUsage();
    if(row)void this.mark(id,false);
    else this.publish();
  }
  private childExamples():ChildSession[]{
    if(this.view.sessionId==='s6'||this.view.sessionId==='c8'){
      return childSessions({children:[{id:'c8',label:'补单测',mode:'read-only',running:true}]});
    }
    return childSessions({children:chatExample.subagents});
  }
  override get supportsNotices():boolean{return this.example;}
  override async toggleSessionGroup(key:string):Promise<boolean>{
    this.view.prefs=toggleGroup(this.view.prefs,key);this.publish();return true;
  }
  override async linkOption(option:LinkOption,on:boolean):Promise<LinkResult>{
    if(this.example&&option==='showStatus'&&this.firstStatusWrite){this.firstStatusWrite=false;return 'storage';}
    this.view={...this.view,prefs:changeLinkSetting(this.view.prefs,option,on)};
    if(option==='enabled')this.view.online=on;
    this.publish();return 'saved';
  }
  override async sessionReminder(id:string,on:boolean):Promise<'saved'|'permission'|'storage'>{
    if(id!==this.view.sessionId)return 'storage';
    this.view.prefs=watchSession(this.view.prefs,id,on);this.publish();return 'saved';
  }
  override async childrenOfSession():Promise<ChildSession[]|null>{
    return this.view.hasChildren?this.childExamples():[];
  }
  override async compactSession():Promise<boolean>{
    if(!this.view.compact||this.view.running)return false;
    const thread=this.threads.get(this.view.sessionId)||[];
    this.threads.set(this.view.sessionId,mergeDesktopMessages(thread,[
      {k:'notice',id:'compact',seq:thread.length+1,code:'command',text:'/compact'},
      {k:'notice',id:'compact',seq:thread.length+2,code:'command_done',kind:'success',text:'已压缩上下文'}
    ]));
    this.publish();return true;
  }
  override async actOnCard(card:DeskCard,verb:string,confirmed=false):Promise<CardAnswer|null>{
    const current=this.suggestions.find(c=>c.id===card.id);
    if(this.view.sessionId!=='s2'||!current||!canActCard(current,verb,confirmed))return null;
    const phase=verb==='dismiss'?'dismissed':'restart_required';
    this.suggestions=this.suggestions.map(c=>c.id===card.id?{...c,phase}:c);
    this.publish();return {phase,reason:'',status:'settled'};
  }
  override async branchPrompt(seq:number,edit?:string):Promise<BranchResult|null>{
    if(!this.example||this.view.sessionId!=='s1')return null;
    const point=rewindPoint(this.snapshot().items,seq);
    if(!point)return null;
    const id=await this.create('w1'),text=edit??point.text;
    const rows=this.snapshot().items.filter(row=>row.seq<=(point.at??-1));
    this.threads.set(id,[...rows,itemMessage(rows.length+1,'user',text)]);
    this.view.rows=this.view.rows.map(row=>row.id===id?{...row,title:this.view.title+' (1)',blank:false}:row);
    this.publish();return {id,moved:false,sent:true,hadFiles:false};
  }
  override async fork(atSeq?:number):Promise<string>{
    const source=this.view.rows.find(row=>row.id===this.view.sessionId);
    if(!source||!this.example||source.id!=='s1')return '';
    const rows=this.threads.get(source.id)||[];
    const seq=atSeq??rows.filter(row=>row.kind==='turn_end').pop()?.seq;
    if(seq===undefined||!rows.some(row=>row.seq===seq&&row.kind==='turn_end'))return '';
    const id=await this.create(source.workspaceId||'');
    this.threads.set(id,rows.filter(row=>row.seq<=seq));
    this.view.rows=this.view.rows.map(row=>row.id===id?{...row,title:source.title+' (1)',blank:false}:row);
    this.publish();return id;
  }
  override async pair(code:string):Promise<boolean>{
    if(code)return false;
    this.selectedModels.clear();
    this.threads.clear();this.inbox.clear();this.settings.clear();
    this.tasks.clear();this.reports.clear();this.view=emptyDesk();this.publish();
    return true;
  }
  // Exercise the normal offline action on a lost connection during a refresh.
  // No connection is made; the reconnect action restores this fixture only.
  override async schedules():Promise<void>{
    if(!this.view.online)return;
    this.view={...this.view,online:false,error:'network'};this.publish();
  }
  private listSchedules():void{
    this.view.schedules=Array.from(this.tasks.values()).map(readSchedule);
    this.publish();
  }
  override async saveSchedule(draft:DeskDraft,item?:DeskSchedule):Promise<string>{
    if(!this.view.online)return 'request';
    const checked=checkDraft(draft,item);
    if(checked.problem)return checked.problem;
    const id=item?.id||'task'+(++this.sequence);
    const previous=this.tasks.get(id);
    if(item&&previous?.updatedAt!==item.updatedAt)return 'conflict';
    const fields=checked.fields,rule=object(fields.timing||previous?.rule);
    this.tasks.set(id,{...previous,...fields,id,kind:rule.kind,rule,
      scheduledAt:fields.timing?rule.at:previous?.scheduledAt,updatedAt:String(++this.sequence)});
    this.listSchedules();
    return '';
  }
  override async scheduleAction(item:DeskSchedule,action:string):Promise<boolean>{
    const task=this.tasks.get(item.id);
    if(!this.view.online||!task||task.updatedAt!==item.updatedAt)return false;
    if(action==='delete'){
      this.tasks.delete(item.id);this.reports.delete(item.id);
    }else if(action==='run'){
      const sessionId=item.sessionId||await this.create();
      if(!sessionId)return false;
      const deliveredAt=new Date().toISOString(),thread=this.threads.get(sessionId)||[];
      this.threads.set(sessionId,[...thread,itemMessage(thread.length+1,'user',item.prompt)]);
      this.view.rows=this.view.rows.map(row=>row.id===sessionId?{...row,title:row.title||item.title,blank:false}:row);
      const record={messageId:'delivery'+(++this.sequence),prompt:item.prompt,targetSessionId:sessionId,deliveredAt};
      this.reports.set(item.id,[record,...(this.reports.get(item.id)||[])]);
      this.tasks.set(item.id,{...task,lastDelivery:record});
    }else if(action==='pause'||action==='resume'){
      this.tasks.set(item.id,{...task,status:action==='pause'?'paused':'active',updatedAt:String(++this.sequence)});
    }else return false;
    this.listSchedules();
    return true;
  }
  override async historyPage(id:string):Promise<DeskHistory|null>{
    if(!this.view.online||!this.tasks.has(id))return null;
    // Simulate one failed read before the first successful, empty history.
    if(this.firstHistory){this.firstHistory=false;return null;}
    return readHistory({records:this.reports.get(id)||[]});
  }
  override async refreshList():Promise<void>{
    if(this.workspaceReads<0)return super.refreshList();
    const failed=this.workspaceReads++===0;
    // A second successful refresh models the desktop removing its last workspace.
    if(this.workspaceReads===3)this.view={...this.view,workspaces:[],workPaths:[]};
    this.view={...this.view,listFailed:failed,error:failed?'request':'',requestError:failed?'busy':'',
      failure:failed?desktopFailure('busy','稍后再试'):undefined};
    this.publish();
  }
  override reconnect():void{
    if(!this.view.address)return;
    this.view={...this.view,online:true,error:''};this.publish();
  }
  override async changeSession(id:string,action:SessionChange,title=''):Promise<boolean>{
    const row=this.view.rows.find(item=>item.id===id);
    if(!this.view.online||!row||!canChangeSession(row,this.view.features,action,title))return false;
    const next={...row};
    if(action==='rename')next.title=title.trim();
    else if(action==='pin'||action==='unpin')next.pinned=action==='pin';
    else{next.archived=action==='archive';next.pinned=false;}
    this.view.rows=this.view.rows.map(current=>current.id===id?next:current);
    if(this.view.sessionId===id)this.view.title=next.title;
    this.publish();
    return true;
  }
  override async mark(id:string,unread:boolean):Promise<void>{
    this.view.rows=this.view.rows.map(row=>row.id===id?{...row,unread}:row);this.publish();
  }
  override async searchSessions(query:string):Promise<DesktopReferenceRow[]|null>{
    if(!this.view.online)return null;
    const needle=query.trim().toLowerCase();
    const results:DesktopReferenceRow[]=[];
    for(const row of this.view.rows){
      const thread=this.threads.get(row.id)||[];
      const match=thread.find(item=>(item.text||item.detail).toLowerCase().includes(needle));
      if(match)results.push({...row,snippet:match.text||match.detail});
      else if(row.title.toLowerCase().includes(needle))results.push(row);
    }
    return results;
  }
  override pendingActionCount():number{return this.view.approvals.length+this.view.questions.length;}
  override async answerQuestion(target:DesktopQuestion,answers:DesktopAnswer[]):Promise<QuestionResult>{
    const key=questionKey(target);
    if(!this.view.questions.some(item=>item.sessionId===this.view.sessionId&&questionKey(item)===key))return 'closed';
    if(!validAnswers(target,answers))return 'error';
    this.view.questions=this.view.questions.filter(item=>questionKey(item)!==key);
    const rows=this.threads.get(target.sessionId)||[];
    const text=answers.map(a=>[...a.selected,a.custom].filter(Boolean).join('、')).filter(Boolean).join(' · ');
    if(text)this.threads.set(target.sessionId,rows.concat(itemMessage(rows.length+1,'user',text)));
    this.publish();return 'sent';
  }
  override async answer(id:string,allow:boolean):Promise<void>{
    const session=this.view.sessionId;
    if(!this.view.approvals.some(a=>a.sessionId===session&&a.id===id))return;
    this.view.approvals=this.view.approvals.filter(a=>a.id!==id);
    this.view.running=false;
    this.view.rows=this.view.rows.map(row=>row.id===session?{...row,busy:false}:row);
    this.append('notice',allow?'已允许本次操作。':'已拒绝本次操作。');
  }
  override async agentPresets():Promise<AgentPreset[]>{
    // DesktopScreensRenderTest.kt / presetDialogLight
    return this.example?[
      {id:'standard',name:'standard',description:'',isDefault:true,broken:null},
      {id:'ptc',name:'ptc',description:'',isDefault:false,broken:null},
      {id:'lab',name:'Lab',description:'',isDefault:false,broken:'missing plugin'}]:[];
  }
  override async create(workspaceId='',agentPreset=''):Promise<string>{
    if(agentPreset&&!(await this.agentPresets()).some(p=>p.id===agentPreset&&p.broken===null))return '';
    if(!this.view.online||workspaceId&&!this.view.workspaces.some(w=>w.id===workspaceId))return '';
    const id='new'+(++this.sequence);
    this.view.rows=[...this.view.rows,{id,title:'',workspaceId:workspaceId||null,updatedAt:Date.now(),
      busy:false,blank:true,attention:false,pinned:false,archived:false,subagent:false,unread:false}];
    this.publish();
    return id;
  }
  private projectQueue(rows:DeskQueued[]):void{
    const queue=rows.map(row=>({id:row.id,rpcId:row.rpcId,text:row.text,placement:row.steering?'steering':'queued'}));
    this.view.queue=desktopQueue(this.view.queue,{queue},this.view.running,Date.now());
    this.inbox.set(this.view.sessionId,this.view.queue);
    this.publish();
  }
  override async retryTurn(at:number):Promise<'retry'|'resent'|'failed'>{
    const rows=this.snapshot().items;
    if(!this.view.online||this.view.running||!rows.some(i=>i.seq===at&&!!i.failure))return 'failed';
    this.view.running=true;this.append('turn_start','');return 'retry';
  }
  override async cancel():Promise<void>{
    if(!this.view.running)return;
    this.view.running=false;this.append('turn_end','已停止');
  }
  override async send(text:string):Promise<boolean>{
    const id=this.view.sessionId,value=text.trim();
    if(!this.view.online||!this.view.loaded||!id||!value)return false;
    if(id==='s2'&&value==='finish review'){
      const target=this.view.rows.find(row=>row.id==='s1');
      if(target){
        target.busy=false;
        this.view.approvals=this.view.approvals.filter(row=>row.sessionId!=='s1');
        this.publishCompletion({id:'desktop:s1:53',desktop:true,target:'s1',title:target.title,failed:false});
      }
    }
    if(value==='Atlas'&&this.view.model?.model!=='deep'){
      const code='session/model-unavailable';
      this.view={...this.view,error:'request',requestError:code,
        failure:desktopFailure(code,'pi-ai provider "sample" has no configured model "Atlas"')};
      this.publish();return false;
    }
    if(this.view.compact&&value==='/compact')return this.compactSession();
    if(this.view.running){
      const label=String(++this.sequence);
      this.projectQueue([...this.view.queue,{id:'q'+label,rpcId:'r'+label,text:value,steering:false,echo:false,leaving:0}]);
    }else{
      this.view.rows=this.view.rows.map(row=>row.id===id?
        {...row,title:row.title||value,blank:false,busy:true,updatedAt:Date.now()}:row);
      this.view.title=this.view.title||value;
      this.view.running=true;
      this.append('user',value);
    }
    return true;
  }
  override async queueAction(id:string,steer:boolean):Promise<boolean>{
    const rows=this.view.queue;
    if(!this.view.online||!this.view.loaded||!rows.some(row=>row.id===id&&!row.steering))return false;
    this.projectQueue(steer?rows.map(row=>row.id===id?{...row,steering:true}:row):rows.filter(row=>row.id!==id));
    return true;
  }
  override async completeFiles(id:string,query:string,onError?:(code:string)=>void):Promise<DeskFileCandidate[]|null>{
    if(!this.example||!this.view.online||id!=='s1'||id!==this.view.sessionId)return null;
    query=query.trim();
    if(this.firstReferenceSearch&&query==='README'){
      this.firstReferenceSearch=false;onError?.('refused');return null;
    }
    const entries=[{path:'docs',kind:'directory'},{path:'docs/my notes.md',kind:'file'},{path:'README.md',kind:'file'}];
    return fileCandidates(entries.filter(e=>query?e.path.includes(query):!e.path.includes('/')));
  }
  override async files(path:string,search=''):Promise<DeskDirectory|null>{
    if(!this.view.loaded||!this.view.online)return null;
    if(this.view.sessionId!=='s2')return directory({entries:[]},path,false);
    if(search.trim()==='example')return directory({matches:[{path:'example.txt',type:'file',size:12}]},path,true);
    const files=[{path:'notes/Broken.pdf',type:'file',size:6},{path:'notes/Cache.md',type:'file',size:23},{path:'README.md',type:'file',size:0}];
    if(search.trim()){
      const matches=files.filter(file=>file.path.toLowerCase().includes(search.trim().toLowerCase()));
      return directory({matches},path,true);
    }
    if(!path)return directory({entries:[{name:'notes',type:'directory'},{name:'empty',type:'directory'},
      {name:'README.md',type:'file',size:0}]},path,false);
    if(path==='empty')return directory({entries:[]},path,false);
    // A file disappeared between listing and selection. The user can
    // return to the directory and still open the remaining file.
    return path==='notes'?directory({entries:[{name:'Cache.md',type:'file',size:23},
      {name:'Missing.md',type:'file',size:45},{name:'Broken.pdf',type:'file',size:6}]},path,false):null;
  }
  override async previewFile(path:string,offset=1,read?:DesktopRead):Promise<DeskPreview|null>{
    if(!this.view.online||this.view.sessionId!=='s2')return null;
    // DesktopWaitTest: a hanging second page, then offline, then success.
    if(path==='example.txt'&&read){
      if(offset===1)return workspacePreview({text:'first',offset,lines:1,eof:false},'',offset);
      if(offset!==2)return null;
      this.textPages++;
      if(this.textPages===1)return new Promise<null>(resolve=>read.bind(()=>resolve(null)));
      if(this.textPages===2){read.fail('offline','internal detail');return null;}
      return workspacePreview({text:'second',offset,lines:1,eof:true},'',offset);
    }
    if(path==='notes/Broken.pdf')return workspacePreview({data:'YnJva2Vu'},'pdf',1);
    if(path==='README.md')return workspacePreview({text:'',eof:true},'',1);
    if(path!=='notes/Cache.md'||(offset!==1&&offset!==2))return null;
    return workspacePreview({text:offset===1?'build cache':'cache ready',offset,lines:1,eof:offset===2},'',offset);
  }
  override async ledger(beforeSeq?:number):Promise<DeskLedger|null>{
    if(!this.view.online||!this.view.loaded)return null;
    const turns=this.view.sessionId==='s2'&&beforeSeq===undefined?[{
      seq:4,turn:1,prompt:'整理 CI 缓存',startedAt:1000,endedAt:4700,steps:3,llmMs:2800,toolMs:650,toolCalls:1,
      ttftMs:300,ttftSteps:2,decodeMs:1600,decodeTokens:64,inputTokens:3072,outputTokens:640,
      cacheReadTokens:1024,peakContext:1536
    }]:[];
    return readLedger({turns,hasMore:false});
  }
  private sampleControls(frame:DeskFrame):void{
    this.view.controls=projectControls(this.view.controls,frame);
    this.settings.set(this.view.sessionId,this.view.controls);
    this.publish();
  }
  override async selectModel(sessionId:string,choice:DeskModelSelection):Promise<boolean>{
    if(!this.view.online||!this.view.loaded||sessionId!==this.view.sessionId||!validModelChoice(this.view,choice))return false;
    this.dismissRejectedModel(sessionId);
    this.view.model={...choice};
    this.selectedModels.set(sessionId,this.view.model);
    this.publish();
    return true;
  }
  override async plan(active:boolean):Promise<void>{
    if(this.view.online&&this.view.loaded)this.sampleControls({plan:{active}});
  }
  override async permissions():Promise<void>{
    if(!this.view.online||this.view.sessionId!=='s6')return;
    if(this.terminalLogs&&this.firstPermissionRead){this.firstPermissionRead=false;return;}
    this.view.controls={...this.view.controls,permissions:[{value:'read-only',name:'Read only',description:''}]};
    this.sampleControls({});
  }
  override async permission(value:string):Promise<boolean>{
    if(!this.view.online||this.view.sessionId!=='s6'||!this.view.controls.permissions.some(p=>p.value===value))return false;
    this.sampleControls({permission:{currentValue:value}});
    return true;
  }
  override async goal(action:string,text=''):Promise<boolean>{
    if(!this.view.online||this.view.sessionId!=='s6')return false;
    const goal=this.view.controls.goal;
    if(action==='create'||action==='edit'){
      if(!text.trim())return false;
      this.sampleControls({goal:{objective:text.trim(),phase:action==='edit'?goal?.phase:'active'}});
    }else{
      if(!goal||!['pause','resume','complete','clear'].includes(action))return false;
      const phase=action==='pause'?'paused':action==='resume'?'active':'complete';
      this.sampleControls({goal:action==='clear'?null:{...goal,phase}});
    }
    return true;
  }
  override async jobs():Promise<void>{
    if(this.view.online&&this.view.sessionId==='s4'&&!this.view.controls.jobs.length){
      if(this.terminalLogs)this.sampleControls({jobs:[{id:'term',kind:'terminal',label:'Release log',status:'completed',startedAt:1,exitCode:0}]});
      else this.sampleControls({jobs:[{id:'report',label:'Weekly report',status:'completed',exitCode:0}]});
    }
  }
  override async killJob(id:string):Promise<void>{
    if(!this.view.online||this.view.sessionId!=='s6'||!this.terminalLogs)return;
    this.view.controls={...this.view.controls,jobs:this.view.controls.jobs.map(j=>
      j.id===id&&j.status==='running'?{...j,status:'killed',progress:''}:j)};
    this.sampleControls({});
  }
  override async jobOutput(id:string,from?:number):Promise<DeskJobOutput|null>{
    if(this.view.online&&this.view.sessionId==='s6'&&this.terminalLogs){
      const job=this.view.controls.jobs.find(j=>j.id===id);
      if(!job)return null;
      const text=job.progress;
      return {text:text.slice(from||0),next:text.length,running:job.status==='running',gap:false};
    }
    if(!this.view.online||this.view.sessionId!=='s4')return null;
    if(this.terminalLogs&&id==='term'){
      if(this.firstLogRead){this.firstLogRead=false;return null;}
      return {text:'  ',next:2,running:false,gap:false};
    }
    if(id!=='report')return null;
    return {text:'Report ready',next:12,running:false,gap:false};
  }
  override async team(enabled:boolean):Promise<void>{
    if(!this.view.online||this.view.sessionId!=='s4')return;
    const tasks=enabled?[{id:'draft',subject:'Draft report',status:'in_progress',owner:'PANG'},
      {id:'review',subject:'Review report',status:'pending',blockedBy:['draft']}]:[];
    this.sampleControls({team:{enabled,tasks}});
  }
  private append(kind:string,text:string):void{
    const session=this.view.sessionId,thread=this.threads.get(session)||[];
    this.threads.set(session,[...thread,itemMessage(thread.length+1,kind,text)]);this.publish();
  }
}

export function desktopWorkspacePreview():FoundationController{
  const controller=previewController();
  controller.ports.desktopIntro={seen:()=>true,markSeen:async()=>{}};
  controller.ports.desktop=new LinkedPreview(false,false,true);
  return controller;
}

export function linkedDesktopPreview(exampleSchedules:boolean=false,tools:boolean=false):FoundationController{
  const controller=previewController();
  controller.ports.desktop=new LinkedPreview(exampleSchedules,tools);
  return controller;
}

// The home shell and the real client, with only local storage available.
// The first read fails, the second returns invalid preferences, then the
// settings become readable. No network or external device is involved.
export function desktopReadRecoveryPreview():FoundationController{
  const controller=previewController();
  let attempt=0;
  controller.ports.desktop=new DesktopClient({
    read:async()=>'',save:unavailable,clear:unavailable,tls:unavailable,uuid:unavailable,
    codec:{encode:unavailable,decode:unavailable,base64:unavailable,random:unavailable,sha1:unavailable},
    notices:{
      read:async()=>{
        if(++attempt===1)throw Error('storage unavailable');
        if(attempt===2)return '{"muted":"invalid"}';
        return '';
      },write:unavailable,request:unavailable,show:unavailable,log:stage=>controller.log('storage',stage)
    }
  });
  return controller;
}

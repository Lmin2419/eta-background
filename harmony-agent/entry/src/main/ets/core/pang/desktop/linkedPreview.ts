// Test fixture for PangDesktopLinkedPreview only. No device, socket, credentials,
// files or network. Protocol behavior is exercised separately against dsh-bridge.
import { DesktopClient,DeskMessage,DeskState,emptyDesk } from './desktopClient';
import { desktopReferenceRows,desktopReferenceWorkspaces,DesktopReferenceRow } from './desktopReference';
import { DeskQueued,desktopQueue } from './desktopQueue';
import { previewController } from '../../foundation/previewFixture';
import { FoundationController } from '../../foundation/controller';

function unavailable():never{throw Error('DESKTOP_PREVIEW_OFFLINE');}
function item(seq:number,kind:string,text:string,tool='',detail=''):DeskMessage{
  return {seq,kind,text,tool,detail,images:[],metadata:'',truncated:false,failed:false,omitted:0,signal:''};
}

class LinkedPreview extends DesktopClient {
  private view:DeskState=emptyDesk();
  private observers=new Set<()=>void>();
  private threads=new Map<string,DeskMessage[]>();
  private inbox=new Map<string,DeskQueued[]>();
  private sequence=0;
  constructor(){
    super({read:unavailable,save:unavailable,clear:unavailable,tls:unavailable,uuid:unavailable,
      codec:{encode:unavailable,decode:unavailable,base64:unavailable,random:unavailable,sha1:unavailable}});
    this.threads.set('s1',[item(1,'user','检查登录页的空值处理。'),
      item(2,'tool_result','','read_file','Login.ets · 24'),
      item(3,'assistant','找到了一个没有处理空值的分支。')]);
    this.view={...emptyDesk(),address:'studio.example',latency:18,online:true,
      features:['reading','schedule','plan','queue-by-request'],scheduleReady:true,
      rows:desktopReferenceRows(),workspaces:desktopReferenceWorkspaces(),workPaths:['/example/web'],
      approvals:[{id:'check',sessionId:'s1',tool:'review',reason:'核对登录页面的改动。'}]};
  }
  override observe(fn:()=>void):()=>void{
    this.observers.add(fn);fn();return ()=>this.observers.delete(fn);
  }
  override snapshot():DeskState{
    const state=this.view;
    return {...state,rows:state.rows.map(row=>({...row,attention:state.approvals.some(a=>a.sessionId===row.id)})),
      approvals:state.approvals.filter(a=>a.sessionId===state.sessionId),items:this.threads.get(state.sessionId)||[]};
  }
  private publish():void{for(const fn of this.observers)fn();}
  override select(id:string):void{
    const row=this.view.rows.find(entry=>entry.id===id);
    this.view={...this.view,sessionId:id,title:row?.title||'',loaded:!!row,running:!!row?.busy,queue:this.inbox.get(id)||[]};
    if(row)void this.mark(id,false);
    else this.publish();
  }
  override async pair(code:string):Promise<boolean>{
    if(code)return false;
    this.threads.clear();this.inbox.clear();this.view=emptyDesk();this.publish();
    return true;
  }
  // Exercise the normal offline action on a lost connection during a refresh.
  // No connection is made; the reconnect action restores this fixture only.
  override async schedules():Promise<void>{
    if(!this.view.online)return;
    this.view={...this.view,online:false,error:'network'};this.publish();
  }
  override reconnect():void{
    if(!this.view.address)return;
    this.view={...this.view,online:true,error:''};this.publish();
  }
  override async mark(id:string,unread:boolean):Promise<void>{
    this.view.rows=this.view.rows.map(row=>row.id===id?{...row,unread}:row);this.publish();
  }
  override async search(query:string):Promise<DesktopReferenceRow[]>{
    return this.view.rows.filter(row=>row.title.toLowerCase().includes(query.toLowerCase()));
  }
  override async answer(id:string,allow:boolean):Promise<void>{
    const session=this.view.sessionId;
    if(!this.view.approvals.some(a=>a.sessionId===session&&a.id===id))return;
    this.view.approvals=this.view.approvals.filter(a=>a.id!==id);
    this.view.running=false;
    this.view.rows=this.view.rows.map(row=>row.id===session?{...row,busy:false}:row);
    this.append('notice',allow?'已允许本次操作。':'已拒绝本次操作。');
  }
  override async create(workspaceId=''):Promise<string>{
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
  override async send(text:string):Promise<boolean>{
    const id=this.view.sessionId,value=text.trim();
    if(!this.view.online||!this.view.loaded||!id||!value)return false;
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
  override async plan(active:boolean):Promise<void>{
    this.view.controls={...this.view.controls,plan:active};this.publish();
  }
  private append(kind:string,text:string):void{
    const session=this.view.sessionId,thread=this.threads.get(session)||[];
    this.threads.set(session,[...thread,item(thread.length+1,kind,text)]);this.publish();
  }
}

export function linkedDesktopPreview():FoundationController{
  const controller=previewController();
  controller.ports.desktop=new LinkedPreview();
  return controller;
}

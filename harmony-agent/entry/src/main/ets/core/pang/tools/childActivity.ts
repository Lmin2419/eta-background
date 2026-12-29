// Port of agent/subagent/SubagentExecutor.kt, SubagentActivitySnapshot.kt and
// ui/components/SubagentActivitySheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { RunControl } from '../../types';
import { TokenUsage,usageOf } from '../../usage';

export type ChildStatus='queued'|'running'|'completed'|'cancelled'|'failed';
export interface ChildStep {
  id:string;
  kind:'tool'|'thinking';
  tool:string;
  title:string;
  detail:string;
  status:'running'|'completed'|'failed'|'cancelled';
}
export interface ChildActivity {
  chat:string;
  id:string;
  name:string;
  model:string;
  description:string;
  prompt:string;
  status:ChildStatus;
  error:string;
  readonly:boolean;
  forked:boolean;
  resumed:boolean;
  started:number;
  ended?:number;
  output:string;
  steps:ChildStep[];
  count:number;
  omitted:number;
  usage?:TokenUsage;
}
export function clipText(text:string,length:number,last=false):string{
  if(text.length<=length)return text;
  return last?text.slice(-length).replace(/^[\udc00-\udfff]/,''):text.slice(0,length).replace(/[\ud800-\udbff]$/,'');
}
export function appendStep(activity:ChildActivity,step:ChildStep):void{
  if(step.kind==='tool')activity.count++;
  if(activity.steps.length>=256){activity.omitted++;activity.steps.shift();}
  activity.steps.push(step);
}
export function viewChild(item:ChildActivity,full=false):ChildActivity{
  const dropped=full?0:Math.max(0,item.steps.length-48);
  return {...item,steps:item.steps.slice(dropped).map(s=>({...s})),omitted:item.omitted+dropped,
    output:clipText(item.output,full?64000:12000,item.status==='running'),usage:item.usage?{...item.usage}:undefined};
}
export function childActive(item:ChildActivity):boolean{return item.status==='running'||item.status==='queued';}
export function loadActivity(item:ChildActivity):ChildActivity{
  if(!item||!item.chat||!item.id||!item.name||!Number.isSafeInteger(item.started)||
    ![item.chat,item.id,item.name,item.model,item.description,item.prompt,item.error,item.output].every(v=>typeof v==='string')||
    ![item.readonly,item.forked,item.resumed].every(v=>typeof v==='boolean')||
    ![item.count,item.omitted].every(v=>Number.isSafeInteger(v)&&v>=0)||
    !['queued','running','failed','cancelled','completed'].includes(item.status)||!Array.isArray(item.steps)||
    !item.steps.every(s=>!!s&&[s.id,s.tool,s.title,s.detail].every(v=>typeof v==='string')&&
      ['tool','thinking'].includes(s.kind)&&['running','completed','failed','cancelled'].includes(s.status)))
    throw Error('INVALID_SUBAGENT_ACTIVITY');
  const loaded=viewChild(item,true);
  loaded.usage=usageOf(item.usage);
  if(childActive(loaded))loaded.status='cancelled';
  for(const step of loaded.steps)if(step.status==='running')step.status='cancelled';
  return loaded;
}
export type ChildListener=(state:ChildActivity|undefined)=>void;
interface LiveChild {activity:ChildActivity;control:RunControl}
interface Permit {control:RunControl;ready:(accepted:boolean)=>void}

export class ChildActivityFeed {
  private listeners=new Map<string,Set<ChildListener>>();
  private live=new Map<string,LiveChild>();
  private waiting:Permit[]=[];
  private active=0;
  constructor(private stored:()=>ChildActivity[],private maximum:()=>number){}
  private key(chat:string,id:string):string{return JSON.stringify([chat,id]);}
  get(chat:string,id:string,full=false):ChildActivity|undefined{
    const item=this.live.get(this.key(chat,id))?.activity||this.stored().find(a=>a.chat===chat&&a.id===id);
    return item?viewChild(item,full&&!childActive(item)):undefined;
  }
  subscribe(chat:string,id:string,listener:ChildListener):()=>void{
    const key=this.key(chat,id);
    const group=this.listeners.get(key)||new Set<ChildListener>();
    this.listeners.set(key,group);group.add(listener);
    listener(this.get(chat,id));
    return ()=>{group.delete(listener);if(!group.size)this.listeners.delete(key);};
  }
  publish(activity:ChildActivity):void{
    const group=this.listeners.get(this.key(activity.chat,activity.id));
    if(!group)return;
    const view=viewChild(activity);
    for(const listener of group){try{listener(view);}catch(_){/* Detached views cannot stop the parent run. */}}
  }
  begin(activity:ChildActivity,control:RunControl):void{
    this.live.set(this.key(activity.chat,activity.id),{activity,control});this.publish(activity);
  }
  owns(activity:ChildActivity):boolean{
    return this.live.get(this.key(activity.chat,activity.id))?.activity===activity;
  }
  finish(activity:ChildActivity):void{
    if(!this.owns(activity))return;
    this.publish(activity);
    this.live.delete(this.key(activity.chat,activity.id));
  }
  stop(chat:string,id:string):boolean{
    const child=this.live.get(this.key(chat,id));
    if(!child||!childActive(child.activity)||child.control.cancelled)return false;
    child.control.stop();
    return true;
  }
  clear(chat?:string):void{
    for(const [key,child] of this.live){
      if(chat!==undefined&&child.activity.chat!==chat)continue;
      child.control.stop();this.live.delete(key);
      this.listeners.get(key)?.forEach(listener=>listener(undefined));
    }
  }
  /** Android SubagentExecutor uses a FIFO queue with a live, adjustable limit.
   * A queued cancellation must neither consume a slot nor stop a sibling. */
  drain():void{
    while(this.waiting.length&&this.active<this.maximum()){
      const next=this.waiting.shift()!;
      if(next.control.cancelled){next.ready(false);continue;}
      this.active++;
      next.ready(true);
    }
  }
  async acquire(control:RunControl):Promise<boolean>{
    if(control.cancelled)return false;
    return new Promise<boolean>(resolve=>{
      const slot:Permit={control,ready:accepted=>{unsubscribe();resolve(accepted);}};
      const unsubscribe=control.onStop(()=>{
        const index=this.waiting.indexOf(slot);
        if(index>=0){this.waiting.splice(index,1);resolve(false);}
      });
      this.waiting.push(slot);this.drain();
    });
  }
  release():void{this.active--;this.drain();}
}

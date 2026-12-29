// Ported from data/repository/CommonTaskRepository.kt and TaskParameters.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {ProfileStorage} from '../../profiles';

export const savedTaskLimit=64;
export const savedTaskNameLength=60;
export const savedTaskInstructionLength=8000;
const maxFileBytes=2*1024*1024;
export interface TaskTemplate {name:string;instruction:string;parameterized:boolean;}
export interface SavedTask extends TaskTemplate {homeOrder?:number;id:string;revision:number;parameters:string[];}
export interface SavedTaskSnapshot {loaded:boolean;failed:boolean;busy:boolean;items:SavedTask[];}
export function emptySavedTasks():SavedTaskSnapshot{return {loaded:false,failed:false,busy:false,items:[]};}
export function blankTemplate():TaskTemplate{return {name:'',instruction:'',parameterized:false};}
function placeholders():RegExp{return /\{\{([\p{L}\p{N}_][\p{L}\p{N}_ -]{0,39})\}\}/gu;}
export function templateNames(instruction:string):string[]{
  const pattern=placeholders(),names=new Set<string>();
  let match:RegExpExecArray|null;
  while((match=pattern.exec(instruction))!==null)names.add(match[1].trimEnd());
  return Array.from(names);
}
export function renderTemplate(task:TaskTemplate,values:string[]):string|null{
  if(task.instruction.length>savedTaskInstructionLength)return null;
  if(!task.parameterized)return task.instruction;
  const pattern=placeholders(),names=templateNames(task.instruction);
  let match:RegExpExecArray|null,start=0,result='';
  while((match=pattern.exec(task.instruction))!==null){
    const value=values[names.indexOf(match[1].trimEnd())];
    if(!value?.trim()||result.length+match.index-start+value.length>savedTaskInstructionLength)return null;
    result+=task.instruction.slice(start,match.index)+value;
    start=match.index+match[0].length;
  }
  if(result.length+task.instruction.length-start>savedTaskInstructionLength)return null;
  return result+task.instruction.slice(start);
}
export function validTemplate(task:TaskTemplate):boolean{
  return !!task.name.trim()&&!!task.instruction.trim()&&task.name.trim().length<=savedTaskNameLength&&
    task.instruction.trim().length<=savedTaskInstructionLength&&typeof task.parameterized==='boolean';
}
function saved(task:TaskTemplate,id:string,revision:number):SavedTask{
  if(!validTemplate(task)||typeof id!=='string'||!id.trim()||!Number.isSafeInteger(revision)||revision<1)throw Error('invalid');
  const instruction=task.instruction.trim();
  return {id,name:task.name.trim(),instruction,parameterized:task.parameterized,
    parameters:task.parameterized?templateNames(instruction):[],revision};
}
function utf8Length(text:string):number{
  let count=0;
  for(const c of text){
    const cp=c.codePointAt(0)!;
    count+=cp<128?1:cp<2048?2:cp<65536?3:4;
  }
  return count;
}
export class SavedTasks {
  private state=emptySavedTasks();
  private listeners=new Set<()=>void>();
  constructor(private store:ProfileStorage,private uuid:()=>string){}
  snapshot():SavedTaskSnapshot{return {...this.state,items:this.state.items.map(t=>({...t,parameters:t.parameters.slice()}))};}
  observe(fn:()=>void):()=>void{this.listeners.add(fn);fn();return ()=>{this.listeners.delete(fn);};}
  private changed():void{for(const listener of this.listeners)listener();}
  async load():Promise<void>{
    if(this.state.busy)return;
    this.state.busy=true;this.changed();
    try{
      const raw=await this.store.read();
      if(utf8Length(raw)>maxFileBytes)throw Error('too-large');
      const tasks:SavedTask[]=raw?JSON.parse(raw):[];
      if(!Array.isArray(tasks)||tasks.length>savedTaskLimit||new Set(tasks.map(t=>t.id)).size!==tasks.length)throw Error('invalid');
      this.state={items:tasks.map(t=>{
        const task=saved(t,t.id,t.revision);
        if(Number.isInteger(t.homeOrder)&&t.homeOrder!==undefined&&t.homeOrder>=1&&t.homeOrder<=20)task.homeOrder=t.homeOrder;
        return task;
      }),loaded:true,failed:false,busy:false};
    }catch(_){this.state={...emptySavedTasks(),failed:true};}
    finally{this.changed();}
  }
  private async persist(tasks:SavedTask[]):Promise<void>{
    if(!this.state.loaded||this.state.busy||tasks.length>savedTaskLimit)throw Error('busy');
    this.state.busy=true;this.changed();
    try{
      const raw=JSON.stringify(tasks.map(t=>({id:t.id,name:t.name,instruction:t.instruction,revision:t.revision,parameterized:t.parameterized,...(t.homeOrder?{homeOrder:t.homeOrder}:{})})));
      if(utf8Length(raw)>maxFileBytes)throw Error('too-large');
      await this.store.write(raw);this.state.items=tasks;
    }finally{this.state.busy=false;this.changed();}
  }
  private index(id:string,revision:number):number{
    const index=this.state.items.findIndex(t=>t.id===id&&t.revision===revision);
    if(index===-1)throw Error('conflict');
    return index;
  }
  async save(task:TaskTemplate,id='',revision=0):Promise<string>{
    const items=this.state.items.slice();
    const index=id?this.index(id,revision):items.length;
    const next=saved(task,id||this.uuid(),id?revision+1:1);
    if(!id&&items.some(row=>row.id===next.id))throw Error('conflict');
    if(id&&items[index].homeOrder)next.homeOrder=items[index].homeOrder;
    items[index]=next;await this.persist(items);return next.id;
  }
  async remove(id:string,revision:number):Promise<void>{
    const items=this.state.items.slice();
    items.splice(this.index(id,revision),1);await this.persist(items);
  }
  // AgentAppRoot.recentTaskIds keeps twenty entries. Store only the relative
  // rank with the task so deletion and restore cannot leave identifiers behind.
  async markRun(id:string,revision:number):Promise<void>{
    const items=this.snapshot().items;
    const selected=items[this.index(id,revision)];
    const recent=items.filter(t=>t.id!==id&&t.homeOrder).sort((a,b)=>(a.homeOrder||0)-(b.homeOrder||0));
    for(const task of items)delete task.homeOrder;
    [selected,...recent].slice(0,20).forEach((task,index)=>{task.homeOrder=index+1;});
    await this.persist(items);
  }
  instruction(id:string,revision:number,values:string[]):string|null{
    if(!this.state.loaded||this.state.busy)return null;
    const item=this.state.items.find(task=>task.id===id&&task.revision===revision);
    return item?renderTemplate(item,values):null;
  }
}

// CommonTaskShortcuts.kt. Local quick links resolve an opaque id against the latest committed
// repository, never cached instructions. Undefined means wait or already consumed, null means gone.
export class SavedTaskLink {
  private consumed=false;
  resolve(id:string,view:SavedTaskSnapshot):SavedTask|null|undefined{
    if(!id||this.consumed||view.busy||view.failed||!view.loaded)return undefined;
    this.consumed=true;
    return view.items.find(task=>task.id===id)??null;
  }
}

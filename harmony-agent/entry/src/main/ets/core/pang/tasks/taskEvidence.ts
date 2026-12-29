// Ported from agent/runtime/TaskEvidence.kt and TaskEvidenceContent.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ActivityRef, SavedActivity, WorkspaceActivity, activitySnapshot, currentToolStep, isFileOperation, readReceipt, validActivity } from '../chat/fileActivity';
import type {ProfileStorage} from '../../profiles';
import type {ChatTools} from '../../foundation/chatTools';
import type {ImageEntry} from '../media/imageGen';
import {utf8Size} from '../../eta/searchSuggestionsBudget';
import {safeWorkspaceName} from '../../workspace';
import {safeMarkdownWebUrl} from '../chat/markdownWebLink';
import {cleanupOwned} from './taskStorage';

// Keep the Android store's budget, 24 recent outputs per kind, and 2 MiB snapshots.
const quota=200*1024*1024;
const perRun=24;
export const evidenceBytes=2*1024*1024;
export interface EvidenceDoc {name:string;copy:string;bytes:number;}
export interface EvidenceSource {title:string;url:string;}
export interface Evidence {
  owner:string;turn:string;photo:string;photoBytes:number;documents:EvidenceDoc[];
  generated:string[];opened:string;sources:EvidenceSource[];activity?:SavedActivity[];
}
export function emptyEvidence(owner='',turn=''):Evidence{
  return {owner,turn,photo:'',photoBytes:0,documents:[],generated:[],opened:'',sources:[]};
}
export interface EvidenceDevice {
  select():Promise<Uint8Array|undefined>;
  write(id:string,content:string|Uint8Array):Promise<void>;
  discard(id:string):Promise<void>;
  read(id:string):Promise<string>;
  photo(id:string):Promise<string>;
  open(doc:EvidenceDoc):Promise<'opened'|'choose'|'unavailable'>;
}
function files(row:Evidence):string[]{
  return [row.photo,...row.documents.map(doc=>doc.copy),...(row.activity||[]).map(item=>item.copy)].filter(Boolean);
}
function documentName(name:unknown):string{
  if(typeof name!=='string'||/^MEMORY(?:-role-.*)?\.md$/i.test(name))return '';
  try{return safeWorkspaceName(name);}catch(_){return '';}
}
export function evidenceLink(url:unknown):string{
  return typeof url==='string'&&!/[?#]/.test(url)&&url.length<=2048?safeMarkdownWebUrl(url)||'':'';
}
function verified(rows:Evidence[]):Evidence[]{
  if(!Array.isArray(rows))throw Error('Evidence index unavailable');
  const seen=new Set<string>();
  for(const row of rows){
    if(typeof row.owner!=='string'||!row.owner||typeof row.turn!=='string'||!row.turn||
      typeof row.photo!=='string'||typeof row.opened!=='string'||row.opened!==evidenceLink(row.opened)||
      !Array.isArray(row.documents)||!Array.isArray(row.sources)||!Array.isArray(row.generated)||
      row.generated.some(id=>typeof id!=='string')||!Number.isSafeInteger(row.photoBytes)||row.photoBytes<0||
      row.sources.some(item=>typeof item.title!=='string'||!item.url||evidenceLink(item.url)!==item.url)||
      (row.activity!==undefined&&(!Array.isArray(row.activity)||row.activity.some(item=>
        !item||typeof item.copy!=='string'||!item.copy||typeof item.step!=='string'||!/^step_\d+_\d+$/.test(item.step)||
        !isFileOperation(item.kind)||!Number.isSafeInteger(item.bytes)||item.bytes<=0||item.bytes>evidenceBytes)))||
      row.documents.some(doc=>!documentName(doc.name)||typeof doc.copy!=='string'||!Number.isSafeInteger(doc.bytes)||doc.bytes<0))
      throw Error('Invalid evidence');
    for(const id of files(row)){
      if(seen.has(id)||!cleanupOwned('evidence',id))throw Error('Invalid evidence copy');
      seen.add(id);
    }
  }
  return rows;
}
function bytes(row:Evidence):number{
  return utf8Size(JSON.stringify(row))+row.photoBytes+row.documents.reduce((n,doc)=>n+doc.bytes,0)+(row.activity||[]).reduce((n,item)=>n+item.bytes,0);
}
function sources(data:unknown):EvidenceSource[]{
  const result:EvidenceSource[]=[];
  if(Array.isArray(data))for(const item of data){
    if(!item||typeof item!=='object')continue;
    const url=evidenceLink(item.url);
    if(url&&!result.some(s=>s.url===url))result.push({url,title:typeof item.title==='string'?item.title:''});
  }
  return result;
}
export class TaskEvidence {
  private epoch=0;
  private index?:Evidence[];
  private queue:Promise<void>=Promise.resolve();
  private listeners=new Set<()=>void>();
  constructor(private store:ProfileStorage,private device:EvidenceDevice,private uuid:()=>string){}
  observe(fn:()=>void):()=>void{this.listeners.add(fn);fn();return ()=>{this.listeners.delete(fn);};}
  private changed():void{for(const fn of this.listeners)fn();}
  private serialize<T>(action:()=>Promise<T>):Promise<T>{
    const pending=this.queue.then(action);
    this.queue=pending.then(()=>{},()=>{});
    return pending;
  }
  private async all():Promise<Evidence[]>{
    if(!this.index){
      const raw=await this.store.read();
      this.index=raw?verified(JSON.parse(raw)):[];
    }
    return this.index;
  }
  async list(owner:string,turn:string):Promise<Evidence>{
    return this.serialize(async()=>{
      const row=(await this.all()).find(r=>r.owner===owner&&r.turn===turn);
      return row?JSON.parse(JSON.stringify(row)) as Evidence:emptyEvidence(owner,turn);
    });
  }
  async usage():Promise<{items:number;bytes:number}>{
    return this.serialize(async()=>{
      const rows=await this.all();
      return {items:rows.reduce((n,r)=>n+Number(!!r.photo)+r.documents.length+r.generated.length+Number(!!r.opened)+r.sources.length+(r.activity?.length||0),0),
        bytes:rows.length?utf8Size(JSON.stringify(rows)):0};
    });
  }
  async clear(erase:()=>Promise<void>):Promise<void>{
    ++this.epoch;
    return this.serialize(async()=>{
      try{await this.store.write('[]');this.index=[];await erase();}
      finally{this.changed();}
    });
  }
  private save(owner:string,turn:string,epoch:number,edit:(row:Evidence,id:string)=>void,
      content?:string|Uint8Array):Promise<boolean>{
    return this.serialize(async()=>{
      if(!owner||!turn||epoch!==this.epoch)return false;
      const all=(await this.all()).slice(),old=all.flatMap(files),slot=all.findIndex(row=>row.owner===owner&&row.turn===turn);
      const row=slot<0?emptyEvidence(owner,turn):JSON.parse(JSON.stringify(all.splice(slot,1)[0])) as Evidence;
      const id=content===undefined?'':this.uuid()+(typeof content==='string'?'.bin':'.jpg');
      edit(row,id);all.push(row);verified(all);
      let size=all.reduce((n,item)=>n+bytes(item),0);
      while(all.length&&size>quota)size-=bytes(all.shift()!);
      if(!all.length)throw Error('Evidence over budget');
      if(content!==undefined)await this.device.write(id,content);
      try{
        if(epoch!==this.epoch){if(id)await this.device.discard(id);return false;}
        await this.store.write(JSON.stringify(all));this.index=all;
      }catch(error){if(id)await this.device.discard(id);throw error;}
      this.changed();
      const keep=new Set(all.flatMap(files));
      for(const key of old)if(!keep.has(key))await this.device.discard(key);
      return true;
    });
  }
  async select(owner:string,turn:string,stillVisible:()=>boolean=()=>true):Promise<boolean>{
    const epoch=this.epoch,photo=await this.device.select();
    if(!photo||!stillVisible())return false;
    if(!photo.length||photo.length>evidenceBytes)throw Error('Invalid screenshot size');
    return this.save(owner,turn,epoch,(row,id)=>{row.photo=id;row.photoBytes=photo.length;},photo);
  }
  async photo(row:Evidence):Promise<string>{
    const current=await this.list(row.owner,row.turn);
    if(!row.photo||row.photo!==current.photo)throw Error('Screenshot no longer available');
    return this.device.photo(row.photo);
  }
  private async verify(row:Evidence,doc:EvidenceDoc):Promise<void>{
    const latest=await this.list(row.owner,row.turn);
    if(!latest.documents.some(item=>item.name===doc.name&&item.copy===doc.copy&&item.bytes===doc.bytes))
      throw Error('File no longer available');
  }
  async text(row:Evidence,doc:EvidenceDoc):Promise<string>{
    await this.verify(row,doc);
    const text=await this.device.read(doc.copy);
    if(!doc.copy||utf8Size(text)!==doc.bytes)throw Error('Incomplete snapshot');
    return text;
  }
  async activity(ref:ActivityRef):Promise<WorkspaceActivity|undefined>{
    const epoch=this.epoch;
    const find=async()=> (await this.list(ref.owner,ref.turn)).activity?.find(item=>item.step===ref.step);
    const item=await find();if(!item)return undefined;
    const raw=await this.device.read(item.copy);
    if(utf8Size(raw)!==item.bytes||epoch!==this.epoch||(await find())?.copy!==item.copy)return undefined;
    const body=JSON.parse(raw) as WorkspaceActivity;
    if(!validActivity(body)||body.kind!==item.kind||epoch!==this.epoch)return undefined;
    return body;
  }
  async open(row:Evidence,doc:EvidenceDoc):Promise<'opened'|'choose'|'unavailable'>{
    await this.verify(row,doc);return this.device.open(doc);
  }
  // Retain only successful, explicitly approved workspace writes and the matching
  // image IDs. Never infer file paths or URLs from model prose or a replayed step.
  attach(tools:ChatTools,owner:string,active:()=>string,images:()=>ImageEntry[],failure:()=>void):ChatTools{
    return {definitions:tools.definitions,device:{
      invalidate:()=>tools.device.invalidate(),
      execute:async(name,args,control)=>{
        const epoch=this.epoch,turn=active();
        const result=await tools.device.execute(name,args,control);
        if(!result.ok||!turn||epoch!==this.epoch||turn!==active()||result.data?.sensitive===true)return result;
        try{
          if(name==='file_write'||name==='file_edit'){
            const file=documentName(args.name);
            if(!file)return result;
            const body=name==='file_write'&&!args.append&&typeof args.text==='string'&&utf8Size(args.text)<=evidenceBytes?args.text:undefined;
            await this.save(owner,turn,epoch,(row,id)=>{
              const docs=row.documents.filter(doc=>doc.name!==file);
              row.documents=docs.concat({name:file,copy:id,bytes:body===undefined?0:utf8Size(body)}).slice(-perRun);
            },body);
          }else if(name==='generate_image'){
            const generated=images().filter(i=>i.owner===owner&&i.turn===turn).map(i=>i.id);
            if(generated.length)await this.save(owner,turn,epoch,row=>{row.generated=[...new Set(generated)].slice(-perRun);});
          }else if(name==='browser_open'){
            const url=evidenceLink(args.url);
            if(url)await this.save(owner,turn,epoch,row=>{row.opened=url;});
          }else if(name==='web_search'){
            const links=sources(result.data?.results);
            if(links.length)await this.save(owner,turn,epoch,row=>{
              for(const item of links)if(!row.sources.some(old=>old.url===item.url))row.sources.push(item);
            });
          }
          // Only a verified local executor result may supply an activity.
          // Its content lives alongside private evidence, never in tool summaries.
          const receipt=readReceipt(result),step=currentToolStep(args);
          if(receipt&&/^step_\d+_\d+$/.test(step)){
            const encoded=activitySnapshot(receipt,evidenceBytes);
            await this.save(owner,turn,epoch,(row,id)=>{
              const activity=(row.activity||[]).filter(item=>item.step!==step);
              row.activity=activity.concat({step,copy:id,bytes:utf8Size(encoded),kind:receipt.kind});
            },encoded);
          }
        }catch(_){failure();}
        return result;
      }
    }};
  }
}

export interface EvidenceItem {
  kind:'photo'|'doc'|'image'|'link';
  id:string;
  index:number;
  document?:EvidenceDoc;
}
export function evidenceItems(row:Evidence):EvidenceItem[]{
  const result:EvidenceItem[]=[];
  if(row.photo)result.push({kind:'photo',id:row.photo,index:0});
  for(const doc of row.documents)result.push({kind:'doc',id:doc.name,index:0,document:doc});
  row.generated.forEach((id,index)=>result.push({kind:'image',id,index:index+1}));
  if(row.opened)result.push({kind:'link',id:row.opened,index:0});
  return result;
}

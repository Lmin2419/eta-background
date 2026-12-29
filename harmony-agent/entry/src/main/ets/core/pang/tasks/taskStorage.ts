// Ported from agent/runtime/AppStorage.kt, ui/DataHeadline.kt and TaskEvidenceStorageScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type CleanupKind='evidence'|'temporary'|'generated'|'logs'|'crashes';
export const cleanupKinds:CleanupKind[]=['evidence','temporary','generated','logs','crashes'];
export interface StorageUsage {items:number;bytes:number;}
export interface CleanupOwner {
  usage(kind:CleanupKind):Promise<StorageUsage>;
  clear(kind:CleanupKind):Promise<void>;
}
export interface StorageRow {kind:CleanupKind;usage?:StorageUsage;readFailed:boolean;}
export interface CleanupSnapshot {rows:StorageRow[];clearing?:CleanupKind;failed?:CleanupKind;}
export function emptyCleanup():CleanupSnapshot{
  return {rows:cleanupKinds.map((kind):StorageRow=>({kind,readFailed:false}))};
}
export interface UsageBreakdown {total:number;largest?:CleanupKind;leading:number;partial:boolean;loading:boolean;}
export function breakdown(rows:StorageRow[]):UsageBreakdown{
  const result:UsageBreakdown={total:0,leading:0,partial:false,loading:false};
  for(const row of rows){
    if(row.readFailed)result.partial=true;
    if(!row.usage){result.loading=true;continue;}
    result.total+=row.usage.bytes;
    if(row.usage.bytes>result.leading){
      result.leading=row.usage.bytes;
      result.largest=row.kind;
    }
  }
  if(result.loading){result.largest=undefined;result.leading=0;result.total=0;}
  return result;
}
/** Android Formatter.formatShortFileSize uses decimal units and changes units above 900. */
export function cleanupSize(bytes:number):string{
  const suffix=['B','kB','MB','GB','TB','PB'];
  let unit=0;
  while(bytes>900&&unit<suffix.length-1){bytes/=1000;unit++;}
  return bytes.toFixed(unit===0||bytes>=10?0:bytes<1?2:1)+' '+suffix[unit];
}
export function canClear(row:StorageRow):boolean{
  return !!row.usage&&(row.usage.items>0||row.usage.bytes>0);
}
export class StorageCleanup {
  private view=emptyCleanup();
  private observers=new Set<()=>void>();
  private generation=0;
  constructor(private owner:CleanupOwner){}
  snapshot():CleanupSnapshot{return {...this.view,rows:this.view.rows.map(row=>({...row,usage:row.usage?{...row.usage}:undefined}))};}
  private notify():void{for(const fn of this.observers)fn();}
  observe(fn:()=>void):()=>void{this.observers.add(fn);fn();return ()=>{this.observers.delete(fn);};}
  private async measure():Promise<StorageRow[]>{
    return Promise.all(cleanupKinds.map(async (kind):Promise<StorageRow>=>{
      try{
        const usage=await this.owner.usage(kind);
        if(!Number.isSafeInteger(usage.items)||usage.items<0||!Number.isSafeInteger(usage.bytes)||usage.bytes<0)throw Error('Invalid usage');
        return {kind,usage,readFailed:false};
      }catch(_){return {kind,readFailed:true};}
    }));
  }
  async refresh():Promise<void>{
    if(this.view.clearing)return;
    const generation=++this.generation;
    const rows=await this.measure();
    if(generation!==this.generation)return;
    this.view={rows};this.notify();
  }
  async clear(kind:CleanupKind):Promise<void>{
    const row=this.view.rows.find(item=>item.kind===kind);
    if(this.view.clearing||!row||!canClear(row))return;
    this.generation++;
    this.view={rows:this.view.rows,clearing:kind};this.notify();
    let failed:CleanupKind|undefined;
    try{await this.owner.clear(kind);}
    catch(_){failed=kind;}
    this.view={rows:await this.measure(),failed};
    this.notify();
  }
}
export type CleanupDirectory='camera'|'share'|'generated'|'evidence';
export interface CleanupFile {name:string;bytes:number;mtime:number;}
export interface CleanupDisk {
  names(group:CleanupDirectory):Promise<string[]>;
  file(group:CleanupDirectory,name:string):Promise<CleanupFile|undefined>;
  remove(group:CleanupDirectory,name:string):Promise<void>;
}
const uuid='[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}';
const camera=new RegExp('^'+uuid+'\\.jpg$');
const share=new RegExp('^[0-9]{13}-'+uuid+'\\.png$');
const evidence=new RegExp('^'+uuid+'\\.(png|jpg|bin)$');
export function cleanupOwned(group:CleanupDirectory,name:string):boolean{
  switch(group){
    case 'camera':return camera.test(name);
    case 'share':return share.test(name);
    case 'evidence':return evidence.test(name);
    case 'generated':return /^[A-Za-z0-9_-]{1,80}\.png$/.test(name);
  }
}
export const transferExpiry=6*60*60*1000;
export async function cleanupFiles(disk:CleanupDisk,group:CleanupDirectory,now:number):Promise<CleanupFile[]>{
  const files:CleanupFile[]=[];
  for(const name of await disk.names(group)){
    if(!cleanupOwned(group,name))continue;
    const file=await disk.file(group,name);
    if(!file||file.name!==name)continue;
    if((group==='share'||group==='camera')&&!(now-file.mtime>transferExpiry))continue;
    files.push(file);
  }
  return files;
}
export async function eraseFiles(disk:CleanupDisk,group:CleanupDirectory,files:CleanupFile[]):Promise<void>{
  let failed=false;
  for(const file of files){
    if(!cleanupOwned(group,file.name))throw Error('Unexpected file');
    try{
      const current=await disk.file(group,file.name);
      if(!current)continue;
      if(current.mtime!==file.mtime||current.bytes!==file.bytes){failed=true;continue;}
      await disk.remove(group,file.name);
    }catch(_){failed=true;}
  }
  if(failed)throw Error('Incomplete cleanup');
}

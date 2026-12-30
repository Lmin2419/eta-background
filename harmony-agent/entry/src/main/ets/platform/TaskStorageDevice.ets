// Ported from agent/runtime/AppStorage.kt, agent/runtime/TaskEvidence.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { DiagnosticLog } from '../core/diagnostics';
import { ImageStudio } from '../core/pang/media/imageGen';
import { CleanupFile,CleanupKind,CleanupDirectory,CleanupDisk,CleanupOwner,StorageCleanup,StorageUsage,
  cleanupOwned,cleanupFiles,eraseFiles } from '../core/pang/tasks/taskStorage';
import { TaskEvidence } from '../core/pang/tasks/taskEvidence';
import { RuntimeHealth } from './RuntimeHealth';
import { utf8Bytes } from './Utf8';

async function localStat(path:string):Promise<fs.Stat|undefined>{
  try{
    const stat=await fs.lstat(path);
    if(!stat)throw Error('Missing file metadata');
    return stat;
  }
  catch(e){
    if((e as BusinessError|undefined)?.code===13900002)return undefined;
    throw Error('Cannot inspect private file');
  }
}
class PrivateCopies implements CleanupDisk {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private root(group:CleanupDirectory):string{
    const root=group==='camera'||group==='share'?this.context.cacheDir:this.context.filesDir;
    if(!root?.trim())throw Error('Private directory unavailable');
    switch(group){
      case 'camera':return root;
      case 'share':return root+'/long-images';
      case 'generated':return root+'/generated-images';
      default:return root+'/evidence';
    }
  }
  private async directory(group:CleanupDirectory):Promise<string>{
    const path=this.root(group),stat=await localStat(path);
    if(!stat)return '';
    if(stat.isSymbolicLink()||!stat.isDirectory())throw Error('Invalid private directory');
    return path;
  }
  async names(group:CleanupDirectory):Promise<string[]>{
    const root=await this.directory(group);
    return root?fs.listFile(root,{recursion:false}):[];
  }
  async file(group:CleanupDirectory,name:string):Promise<CleanupFile|undefined>{
    if(!cleanupOwned(group,name))throw Error('Unrecognised file');
    const root=await this.directory(group);
    if(!root)return undefined;
    const stat=await localStat(root+'/'+name);
    if(!stat)return undefined;
    if(!stat.isFile()||stat.isSymbolicLink()||!Number.isSafeInteger(stat.size)||stat.size<0||
      !Number.isFinite(stat.mtime))throw Error('Invalid private file');
    return {name,bytes:stat.size,mtime:stat.mtime*1000};
  }
  async remove(group:CleanupDirectory,name:string):Promise<void>{
    const root=await this.directory(group);
    if(!root||!cleanupOwned(group,name))throw Error('Unexpected file');
    await fs.unlink(root+'/'+name);
  }
}
function filesUsage(files:CleanupFile[]):StorageUsage{
  return {items:files.length,bytes:files.reduce((sum:number,file:CleanupFile)=>sum+file.bytes,0)};
}
function recordsUsage(items:number,json:string):StorageUsage{
  return {items,bytes:items?utf8Bytes(json).byteLength:0};
}
class AppStorage implements CleanupOwner {
  private context:common.UIAbilityContext;
  private images:ImageStudio;
  private log:DiagnosticLog;
  private disk:PrivateCopies;
  private evidence:TaskEvidence;
  constructor(context:common.UIAbilityContext,images:ImageStudio,log:DiagnosticLog,evidence:TaskEvidence){
    this.evidence=evidence;
    this.context=context;this.images=images;this.log=log;this.disk=new PrivateCopies(context);
  }
  async usage(kind:CleanupKind):Promise<StorageUsage>{
    const now=Date.now();
    if(kind==='logs'){
      const events=this.log.events();
      return recordsUsage(events.length,JSON.stringify(events));
    }
    if(kind==='crashes'){
      const incidents=RuntimeHealth.history(this.context).read().incidents;
      return recordsUsage(incidents.length,JSON.stringify(incidents));
    }
    if(kind==='temporary'){
      const camera=await cleanupFiles(this.disk,'camera',now),share=await cleanupFiles(this.disk,'share',now);
      return filesUsage(camera.concat(share));
    }
    if(kind==='generated'){
      const files=await cleanupFiles(this.disk,'generated',now);
      const state=this.images.snapshot();
      if(!state.loaded)throw Error('Gallery is not available');
      const names=new Set<string>(files.map((file:CleanupFile)=>file.name));
      state.gallery.forEach(entry=>{names.add(entry.id+'.png');});
      return {items:names.size,bytes:filesUsage(files).bytes};
    }
    const index=await this.evidence.usage();
    const files=filesUsage(await cleanupFiles(this.disk,'evidence',now));
    return {items:Math.max(index.items,files.items),bytes:index.bytes+files.bytes};
  }
  async clear(kind:CleanupKind):Promise<void>{
    const now=Date.now();
    if(kind==='logs'){await this.log.clearStored();return;}
    if(kind==='crashes'){RuntimeHealth.history(this.context).clear(now);return;}
    if(kind==='generated'){
      await this.images.clearGenerated(async():Promise<()=>Promise<void>>=>{
        const files=await cleanupFiles(this.disk,'generated',now);
        return ():Promise<void>=>eraseFiles(this.disk,'generated',files);
      });
      return;
    }
    if(kind==='temporary'){
      // Finish inspecting both directories before deleting anything. A
      // dismissed permission prompt or unreadable share directory must not
      // leave temporary camera copies partially cleared during preflight.
      const camera=await cleanupFiles(this.disk,'camera',now),share=await cleanupFiles(this.disk,'share',now);
      await eraseFiles(this.disk,'camera',camera);
      await eraseFiles(this.disk,'share',share);
      return;
    }
    await this.evidence.clear(async():Promise<void>=>{
      await eraseFiles(this.disk,'evidence',await cleanupFiles(this.disk,'evidence',now));
    });
  }
}
export function storageCleanup(context:common.UIAbilityContext,images:ImageStudio,log:DiagnosticLog,evidence:TaskEvidence):StorageCleanup{
  return new StorageCleanup(new AppStorage(context,images,log,evidence));
}

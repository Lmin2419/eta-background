// Ported from DesktopBridge.kt loadCachedSessions and saveCachedSessions @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {object,list,str,seq} from './desktopControls';
import {DesktopNoticePort,DesktopReminders} from './desktopReminders';
import {DesktopReferenceRow,DesktopReferenceWorkspace} from './desktopReference';

export interface DesktopRegistryPort {
  read():Promise<string>;
  write(value:string):Promise<void>;
  clear():Promise<void>;
}
interface RegistryView {rows:DesktopReferenceRow[];workspaces:DesktopReferenceWorkspace[]}

function decode(raw:string,tag:string):RegistryView|undefined{
  if(!raw)return undefined;
  const saved=object(JSON.parse(raw));
  if(saved.tag!==tag||!Array.isArray(saved.rows)||!Array.isArray(saved.workspaces))return undefined;
  const rows:DesktopReferenceRow[]=list(saved.rows).map(item=>({
    id:str(item.id),title:str(item.title),workspaceId:str(item.workspaceId)||null,updatedAt:seq(item.updatedAt),
    pinned:item.pinned===true,archived:item.archived===true,
    busy:false,attention:false,unread:false,blank:false,subagent:false
  }));
  const workspaces=list(saved.workspaces).map(item=>({id:str(item.id),title:str(item.title)}));
  if(!rows.length||rows.some(row=>!row.id.trim())||workspaces.some(workspace=>!workspace.id.trim()))return undefined;
  return {rows,workspaces};
}

// Only labels and ordering survive process death. The local tag is independent
// of pairing data and is discarded when the user changes computers.
export class DesktopRegistry {
  private pending:Promise<void>=Promise.resolve();
  constructor(private files:DesktopRegistryPort|undefined,private prefs:DesktopReminders,
    private notices:DesktopNoticePort|undefined,private allocate:()=>string){}
  async read():Promise<RegistryView|undefined>{
    await this.pending;
    const tag=this.prefs.current.registryTag;
    if(!this.files||!tag)return undefined;
    try{return decode(await this.files.read(),tag);}
    catch(_){this.notices?.log('desktop.registry.read');return undefined;}
  }
  save(view:RegistryView):void{
    const files=this.files;
    if(!files||!this.notices)return;
    const rows=view.rows.filter(row=>!row.blank&&!row.subagent).map(row=>({
      id:row.id,title:row.title,workspaceId:row.workspaceId,updatedAt:row.updatedAt,pinned:row.pinned,archived:row.archived
    }));
    const workspaces=view.workspaces.map(workspace=>({id:workspace.id,title:workspace.title}));
    this.pending=this.pending.then(async()=>{
      if(!rows.length){await this.discard();return;}
      let tag=this.prefs.current.registryTag;
      if(!tag){
        tag=this.allocate();
        if(!tag||await this.prefs.save(p=>({...p,registryTag:tag}))!=='saved')throw Error('registry');
      }
      await files.write(JSON.stringify({tag,rows,workspaces}));
    }).catch(async()=>{
      this.notices?.log('desktop.registry.write');
      await this.discard();
    });
  }
  private async discard():Promise<boolean>{
    if(!this.files)return true;
    try{await this.files.clear();return true;}
    catch(_){
      this.notices?.log('desktop.registry.clear');
      // An undeletable cache must not be shown after re-pairing.
      return await this.prefs.save(p=>p.registryTag?{...p,registryTag:undefined}:p)==='saved';
    }
  }
  async reset():Promise<boolean>{
    await this.pending;
    return this.discard();
  }
}

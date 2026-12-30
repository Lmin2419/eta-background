// FinishedUnseen.kt, HomeBackgroundTasks.kt and AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { HomeCompletion } from '../shell/homeCompletion';

export type LocalUnseen='Done'|'Failed';
export type UnseenLevel=LocalUnseen|'Attention';

/** Process-only markers. A stopped turn has no HomeCompletion event. Never
 * store a title, response, failure message or credential in an indicator. */
export class FinishedUnseen {
  private readonly notices=new Map<string,{turn:string;level:LocalUnseen}>();
  private revision=-1;
  record(item:HomeCompletion,showing:string):boolean{
    if(!item.target||!item.id||item.desktop||item.target===showing)return false;
    this.notices.set(item.target,{turn:item.id,level:item.failed?'Failed':'Done'});
    return true;
  }
  // A replacement database can reuse both ids for a different reply.
  afterRestore():void{this.notices.clear();this.revision=-1;}
  acknowledge(id:string):boolean{return this.notices.delete(id);}
  reconcile(revision:number,exists:(chat:string,turn:string)=>boolean):void{
    if(this.revision===revision)return;
    this.revision=revision;
    for(const [id,item] of this.notices)if(!exists(id,item.turn))this.notices.delete(id);
  }
  level(id:string):LocalUnseen|undefined{return this.notices.get(id)?.level;}
  summary(current:string,desktopUnread:boolean,desktopNeedsYou:boolean):UnseenLevel|undefined{
    if(desktopNeedsYou)return 'Attention';
    let done=desktopUnread;
    for(const [id,item] of this.notices){
      if(id===current)continue;
      if(item.level==='Failed')return 'Failed';
      done=true;
    }
    return done?'Done':undefined;
  }
}

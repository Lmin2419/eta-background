// Ported from DesktopLinkSettings.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { LinkResult } from './desktopLink';
import {toggleDesktopReferenceGroup} from './desktopReference';
import {DeskFrame,num,object,str} from './desktopControls';

export type DesktopNoticeKind='completed'|'approval'|'question'|'error';
export interface DesktopLinkPrefs {
  enabled:boolean;showStatus:boolean;quiet:boolean;sound:boolean;completed:boolean;approval:boolean;question:boolean;error:boolean;
  registryTag?:string;
  all:boolean;watched:string[];muted:string[];toggledGroups:string[];
}
export interface DesktopNoticePort {
  read():Promise<string>;write(raw:string):Promise<void>;
  request():Promise<boolean>;
  show(kind:DesktopNoticeKind,sessionId:string,sound:boolean):Promise<void>;
  connection?(online:boolean,quiet:boolean,refresh:boolean):Promise<void>;
  log(stage:string):void;
}
export function linkPrefs(raw=''):DesktopLinkPrefs{
  const decoded:unknown=raw?JSON.parse(raw):{};
  if(!decoded||typeof decoded!=='object'||Array.isArray(decoded))throw Error('Invalid desktop preferences');
  const value=object(decoded);
  // Missing fields are allowed for older stores. A malformed consent or mute
  // setting must not acquire the default value and be written over later.
  for(const key of ['enabled','showStatus','quiet','sound','completed','approval','question','error','all']){
    if(value[key]!==undefined&&typeof value[key]!=='boolean')throw Error('Invalid reminder setting');
  }
  for(const key of ['watched','muted']){
    const entries=value[key];
    if(entries!==undefined&&(!Array.isArray(entries)||entries.some(id=>typeof id!=='string'||!id.trim())))
      throw Error('Invalid reminder scope');
  }
  if(value.toggledGroups!==undefined&&!Array.isArray(value.toggledGroups))throw Error('Invalid session groups');
  const ids=(items:unknown):string[]=>Array.isArray(items)?Array.from(new Set(items.map(str).filter(Boolean))):[];
  return {registryTag:str(value.registryTag).trim()||undefined,enabled:value.enabled!==false,showStatus:value.showStatus!==false,quiet:value.quiet!==false,sound:value.sound===true,
    completed:value.completed!==false,approval:value.approval!==false,question:value.question!==false,error:value.error!==false,
    all:value.all===true,watched:ids(value.watched),muted:ids(value.muted),
    toggledGroups:ids(value.toggledGroups).filter(persistentGroup)};
}
// The archived section uses page state in DesktopSessionsScreen.kt. Only
// groups listed in DesktopLinkSettings.kt survive navigation and relaunch.
export function persistentGroup(key:string):boolean{
  return key==='recent'||key==='other'||key.startsWith('workspace:')&&key.length>'workspace:'.length;
}
export function toggleGroup(prefs:DesktopLinkPrefs,key:string):DesktopLinkPrefs{
  if(!persistentGroup(key))return prefs;
  return {...prefs,toggledGroups:toggleDesktopReferenceGroup(prefs.toggledGroups,key)};
}
export function reminds(options:DesktopLinkPrefs,sessionId:string):boolean{
  return !!sessionId&&!options.muted.includes(sessionId)&&(options.all||options.watched.includes(sessionId));
}
export function watchSession(options:DesktopLinkPrefs,id:string,on:boolean):DesktopLinkPrefs{
  const watched=options.watched.filter(item=>item!==id),muted=options.muted.filter(item=>item!==id);
  if(id)(on?watched:muted).push(id);
  return {...options,watched,muted};
}
export class DesktopReminders {
  private queue:Promise<void>=Promise.resolve();
  private state:DesktopLinkPrefs=linkPrefs();
  private loaded=false;
  constructor(private port:DesktopNoticePort|undefined,private changed:(state:DesktopLinkPrefs)=>void){}
  async load():Promise<void>{
    if(this.loaded)return;
    try{
      const raw=this.port?await this.port.read():'';
      if(typeof raw!=='string')throw Error('Missing desktop preferences');
      this.state=linkPrefs(raw);
      this.loaded=true;this.changed(this.state);
    }catch(e){this.port?.log('desktop.notifications.load');throw e;}
  }
  async save(update:(current:DesktopLinkPrefs)=>DesktopLinkPrefs,request=false):Promise<LinkResult>{
    let result:LinkResult='storage';
    const write=async()=>{
      await this.load();
      if(request){
        try{
          const granted=await this.port?.request();
          if(typeof granted!=='boolean')throw Error('unavailable');
          if(!granted){result='permission';this.port?.log('desktop.notifications.disabled');return;}
        }catch(cause){
          const code=(cause as {code?:number}|undefined)?.code;
          result=code===201||code===1600004?'permission':'service';
          this.port?.log('desktop.notifications.request');return;
        }
      }
      const next=update(this.state);
      if(next===this.state){result='saved';return;}
      await this.port?.write(JSON.stringify(next));
      this.state=next;this.changed(next);result='saved';
    };
    this.queue=this.queue.then(write).catch(()=>{this.port?.log('desktop.notifications.save');});
    await this.queue;
    return result;
  }
  get current():DesktopLinkPrefs{return this.state;}
  async sent(id:string):Promise<void>{
    if(!id||!this.port)return;
    await this.save(options=>options.muted.includes(id)||options.watched.includes(id)?options:watchSession(options,id,true));
  }
  async event(frame:DeskFrame,visible:string):Promise<void>{
    const id=str(frame.sessionId);
    if(!id||id===visible)return;
    if(frame.t==='turn'){
      if(frame.reason==='aborted'||frame.reason==='cancelled')return;
      if(frame.reason==='completed'){
        if(!num(frame.subagentsRunning))await this.notify('completed',id);
      }else await this.notify('error',id);
    }else if(frame.t==='approval'||frame.t==='question')await this.notify(frame.t,id);
  }
  async notify(kind:DesktopNoticeKind,id:string):Promise<void>{
    if(!this.port||!this.state.enabled||!this.state[kind]||!reminds(this.state,id))return;
    try{await this.port.show(kind,id,this.state.sound);}
    catch(_){this.port.log('desktop.notifications.publish.'+kind);}
  }
}

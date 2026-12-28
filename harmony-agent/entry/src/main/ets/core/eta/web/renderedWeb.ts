// Ported from agent/web/{WebFetchUpgrade,AgentWebTools,ScraplingRuntime}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Harmony uses an explicitly enabled chat browser. It never launches a worker, follows a challenge,
// changes fingerprints, navigates a tab, or opens the private page in a second browser.
import {RunControl} from '../../types';
import {utf8Size} from '../searchSuggestionsBudget';
import {WEB_MAX_BYTES} from './webResponseDecoder';
import {webUrl} from './webUrl';

export interface RenderRequest {
  url:string;reason:string;timeoutMillis:number;active:()=>boolean;
}
export interface RenderedPage {
  finalUrl:string;text:string;title:string;truncated:boolean;challengeDetected:boolean;
}
export type RenderPage=(request:RenderRequest)=>Promise<RenderedPage>;
export interface ReadPanel {
  available:()=>boolean;currentUrl:()=>string;
  approve:(url:string)=>Promise<boolean>;script:(code:string)=>Promise<string>;
}
const protocolError='SCRAPLING_PROTOCOL_ERROR';
export function safeRenderError(code:unknown):string{
  return typeof code==='string'&&['WEB_TIMEOUT','WEB_CANCELLED','WEB_CHALLENGE','WEB_ACCESS_DENIED','WEB_LOGIN_REQUIRED',
    'WEB_ENHANCEMENT_UNAVAILABLE','WEB_ENHANCEMENT_FAILED','WEB_EMPTY_CONTENT','DENIED'].includes(code)?code:protocolError;
}
export function readRenderLine(raw:string):string{
  if(raw.length>WEB_MAX_BYTES+1||raw.indexOf('\n')!==raw.length-1||!raw.endsWith('\n'))throw Error(protocolError);
  const line=raw.slice(0,-1);
  if(utf8Size(line)>WEB_MAX_BYTES)throw Error(protocolError);
  return line;
}
export function decodeRenderedPage(line:string,requestId:string):RenderedPage{
  let message:Record<string,unknown>;
  try{message=JSON.parse(line);}catch{throw Error(protocolError);}
  if(!message||message.protocol!==1||message.request_id!==requestId)throw Error(protocolError);
  if(message.ok!==true)throw Error(safeRenderError(message.code));
  if(typeof message.content!=='string'||typeof message.challenge_detected!=='boolean'||typeof message.url!=='string'||
    typeof message.title!=='string'||typeof message.truncated!=='boolean')throw Error(protocolError);
  return {text:message.content,title:message.title,finalUrl:webUrl(message.url),
    truncated:message.truncated,challengeDetected:message.challenge_detected};
}
let serial=0;
function renderScript(id:string):string{
  return `(()=>{const text=document.body?.innerText||'';
    const challenge=Boolean(document.querySelector('#challenge-running,#challenge-stage,#cf-challenge-running,#challenge-form'));
    const login=Boolean(document.querySelector('input[type="password"]'));
    const restricted=challenge||login;
    return JSON.stringify({protocol:1,request_id:${JSON.stringify(id)},ok:!restricted,
      code:challenge?'WEB_CHALLENGE':login?'WEB_LOGIN_REQUIRED':'',
      url:location.href,title:document.title.slice(0,513),content:restricted?'':text.slice(0,512000),
      challenge_detected:challenge,truncated:text.length>512000})+'\\n';
  })()`;
}
export function panelRenderer(panel:ReadPanel):RenderPage{
  return async request=>{
    const check=()=>{
      if(!request.active())throw Error('WEB_CANCELLED');
      if(!panel.available()||webUrl(panel.currentUrl())!==request.url)throw Error('WEB_ENHANCEMENT_UNAVAILABLE');
    };
    check();
    if(request.reason!=='WEB_JAVASCRIPT_REQUIRED')throw Error('WEB_ENHANCEMENT_UNAVAILABLE');
    if(!await panel.approve(request.url))throw Error('DENIED');
    check();
    const id='web-read-'+ ++serial;
    let raw=await panel.script(renderScript(id));
    check();
    if(raw.startsWith('"')){
      try{raw=JSON.parse(raw);}catch{throw Error(protocolError);}
      if(typeof raw!=='string')throw Error(protocolError);
    }
    const result=decodeRenderedPage(readRenderLine(raw),id);
    if(result.finalUrl!==request.url)throw Error('WEB_ENHANCEMENT_UNAVAILABLE');
    return result;
  };
}
export class RenderedRoutes {
  private seen=new Map<string,number>();
  private read:RenderPage;
  private now:()=>number;
  constructor(read:RenderPage,now:()=>number){this.read=read;this.now=now;}
  proven(url:string):boolean{
    if((this.seen.get(url)||0)>this.now())return true;
    this.seen.delete(url);return false;
  }
  remember(url:string):void{
    this.seen.set(url,this.now()+5*60000);
    while(this.seen.size>16)this.seen.delete(this.seen.keys().next().value as string);
  }
  async render(url:string,started:number,control:RunControl,open:()=>boolean):Promise<RenderedPage>{
    this.seen.delete(url);
    const timeoutMillis=Math.min(35000,started+45000-this.now());
    if(timeoutMillis<=0)throw Error('WEB_TIMEOUT');
    if(control.cancelled||!open())throw Error('WEB_CANCELLED');
    const deadline=this.now()+timeoutMillis;
    let current=true,timer:ReturnType<typeof setTimeout>|undefined;
    const active=()=>current&&!control.cancelled&&open()&&this.now()<=deadline;
    let unsubscribe=()=>{};
    try{
      const timeout=new Promise<never>((_,reject)=>{
        timer=setTimeout(()=>reject(Error('WEB_TIMEOUT')),timeoutMillis);
        unsubscribe=control.onStop(()=>reject(Error('WEB_CANCELLED')));
      });
      const page=await Promise.race([this.read({url,active,timeoutMillis,reason:'WEB_JAVASCRIPT_REQUIRED'}),timeout]);
      if(control.cancelled||!open())throw Error('WEB_CANCELLED');
      if(this.now()>deadline)throw Error('WEB_TIMEOUT');
      if(page.finalUrl!==url)throw Error('WEB_ENHANCEMENT_UNAVAILABLE');
      return page;
    }finally{current=false;clearTimeout(timer);unsubscribe();}
  }
}

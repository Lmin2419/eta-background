// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/BrowserReceiptStrip.kt,
// agent/browser/AgentBrowserSession.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ChatTools } from '../../foundation/chatTools';
import type { ToolResult } from '../../types';
import type { AgentChatMessageUi } from '../model/conversation';

export interface BrowserReceipt {
  id:string;
  action:string;
  sensitive:boolean;
  preview?:string;
  x?:number;
  y?:number;
}
export interface BrowserReceiptOwner {
  read:(id:string)=>BrowserReceipt[];
  open:(id:string)=>void;
  watch?:(update:()=>void)=>()=>void;
}

export function browserReceiptAction(tool:string):string {
  switch(tool){
    case 'browser_open':case 'navigate':return 'open';
    case 'browser_back':return 'back';
    case 'browser_click':case 'click':return 'click';
    case 'browser_input':case 'fill':case 'type':return 'input';
    case 'browser_scroll':case 'scroll':return 'scroll';
    case 'browser_snapshot':case 'screenshot':return 'snapshot';
    case 'browser_readable':case 'browser_read':case 'get_readable':case 'get_text':case 'get_page_info':return 'read';
    case 'browser_use':case 'browser_batch':return 'batch';
    default:return '';
  }
}

// Use the existing journal after a restart. Never reinterpret summaries,
// page text, arguments or paths as display labels or actionable URLs.
export function recordedBrowserReceipts(messages:AgentChatMessageUi[],ownerId:string):BrowserReceipt[]{
  const items:BrowserReceipt[]=[];
  let belongs=false;
  for(const message of messages){
    if(message.kind!=='tool'||message.status!=='Success')continue;
    const action=browserReceiptAction(message.toolName);
    if(!action)continue;
    if(message.id===ownerId)belongs=true;
    items.push({id:message.id,action,sensitive:action==='input'||action==='batch'});
  }
  return belongs?items.slice(-16):[];
}

function asObject(value:unknown):Record<string,unknown> {
  return value&&typeof value==='object'&&!Array.isArray(value)?value as Record<string,unknown>:{};
}

// Session-local thumbnails come only from an existing requested page snapshot.
// Discard all imagery on input, never acquire another screenshot for this strip,
// and release the whole in-memory strip with its page.
export class BrowserReceiptHistory {
  private items:BrowserReceipt[]=[];
  private serial=0;
  private privatePage=false;
  private viewers=new Set<()=>void>();
  watch(update:()=>void):()=>void{
    this.viewers.add(update);return ()=>{this.viewers.delete(update);};
  }
  private changed():void{this.viewers.forEach(update=>update());}
  clear():void{this.items=[];this.privatePage=false;this.changed();this.viewers.clear();}
  protect():void{
    if(this.privatePage)return;
    this.privatePage=true;
    for(const item of this.items)delete item.preview;
    this.changed();
  }
  read():BrowserReceipt[]{return this.items.map(item=>({...item}));}
  record(tool:string,result:ToolResult):void{
    const batch=tool==='browser_batch'&&Array.isArray(result.data?.steps);
    const steps:Record<string,unknown>[]=batch?(result.data!.steps as unknown[]).map(asObject):[{action:tool,ok:result.ok}];
    for(const step of steps){
      const action=browserReceiptAction(String(step.action));
      if(!action)continue;
      if(action==='input'||action==='batch'){
        this.protect();
      }
      if(step.ok!==true)continue;
      const row:BrowserReceipt={id:'receipt-'+(++this.serial),action,sensitive:action==='input'||action==='batch'||(action==='snapshot'&&this.privatePage)};
      if(action==='snapshot'&&!batch&&!this.privatePage){
        const image=result.images?.find(part=>part.type==='image_url')?.image_url?.url;
        if(image&&/^data:image\/(?:png|jpeg|webp);base64,[a-zA-Z0-9+/]+=*$/.test(image))row.preview=image;
      }
      if(action==='click'||action==='snapshot'){
        const point=asObject(batch?step.focusPoint:result.data?.focusPoint);
        if(typeof point.x==='number'&&typeof point.y==='number'&&point.x>=0&&point.y>=0&&point.x<=1&&point.y<=1){
          row.x=point.x;row.y=point.y;
        }
        if(action==='click'&&!this.privatePage&&this.items.length){
          const previous=this.items[this.items.length-1];
          if(previous.action==='snapshot'&&previous.preview)row.preview=previous.preview;
        }
      }
      this.items.push(row);
      if(this.items.length>16)this.items.shift();
    }
    this.changed();
  }
  observe(source:ChatTools,visible:()=>boolean):ChatTools{
    return {definitions:source.definitions,device:{
      invalidate:()=>source.device.invalidate(),
      execute:async(name,args,control)=>{
        const result=await source.device.execute(name,args,control);
        if(!control.cancelled&&visible())this.record(name,result);
        return result;
      }
    }};
  }
}

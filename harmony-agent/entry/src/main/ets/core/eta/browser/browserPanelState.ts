// Ported from agent/browser/{BrowserSessionRegistry,BrowserCaptureReadiness}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { sameDocumentUrl } from './browserWire';
// Only the visible panel can be used by chat. A late callback from a released panel
// must not detach the replacement, including when the same chat is reopened.
export class BrowserPanels<T> {
  private active?:{panel:T;owner:string;invalidate:()=>void};
  get current():T|undefined{return this.active?.panel;}
  attach(panel:T,owner:string,invalidate:()=>void):void{
    const old=this.active;
    if(!owner)throw Error('BROWSER_CLOSED');
    if(old?.panel===panel&&old.owner===owner)return;
    this.active={panel,owner,invalidate};
    old?.invalidate();
  }
  owns(panel:T,owner:string):boolean{return !!this.active&&this.active.owner===owner&&this.active.panel===panel;}
  release(panel:T,owner:string):void{
    if(!this.owns(panel,owner))return;
    const old=this.active;this.active=undefined;old?.invalidate();
  }
}
export class BrowserNavigation {
  private page={url:'',loading:false,interrupted:false,progress:0};
  get loading():boolean{return this.page.loading;}
  get progress():number{return this.page.progress;}
  begin(url:string):void{
    this.page={url,loading:true,interrupted:false,progress:0};
  }
  progressChanged(value:number):void{
    // Progress can reach 100 before onPageEnd and regress after a redirect.
    // Only main-document callbacks and the user's stop button own loading.
    if(this.loading&&Number.isFinite(value))this.page.progress=Math.max(0,Math.min(100,Math.round(value)));
  }
  stopFromUser(stop:()=>void):void{
    if(!this.loading)return;
    const page=this.page;
    page.loading=false;
    page.interrupted=true;
    try{stop();}
    catch(_){
      // A native stop may synchronously publish a new page or an end event.
      if(this.page===page){page.loading=true;page.interrupted=false;}
      throw Error('BROWSER_STOP_FAILED');
    }
  }
  fail(url:string,mainFrame:boolean):boolean{
    if(!mainFrame||!url||!this.loading||!sameDocumentUrl(url,this.page.url))return false;
    this.page.loading=false;
    this.page.interrupted=true;
    return true;
  }
  end(url:string,current:string):boolean{
    // ArkWeb can report onPageEnd for an error document or a cancelled load.
    // Neither should be remembered as a successful visit.
    if(!url||this.page.interrupted||!current||!sameDocumentUrl(url,current)||this.loading&&this.page.url&&!sameDocumentUrl(url,this.page.url))return false;
    this.page.loading=false;
    return true;
  }
}
// Inspect every pixel. Skipping the corner or a single glyph could incorrectly classify real content as blank.
export function uniformBlank(pixels:Uint8Array,width:number,height:number,stride:number,alphaFirst=false):boolean{
  if(!width||!height||stride<4*width||pixels.length<(height-1)*stride+4*width)return false;
  const offset=alphaFirst?1:0,alpha=pixels[alphaFirst?0:3];
  const channels=[pixels[offset],pixels[offset+1],pixels[offset+2]];
  if(alpha!==0&&!channels.every(value=>value<=7)&&!channels.every(value=>value>=248))return false;
  for(let y=0;y<height;y++){
    for(let x=0;x<width;x++){
      const at=y*stride+4*x;
      if(pixels[at]!==pixels[0]||pixels[at+1]!==pixels[1]||pixels[at+2]!==pixels[2]||pixels[at+3]!==pixels[3])return false;
    }
  }
  return true;
}
export async function captureVisiblePage(read:()=>Promise<string|null>,available:()=>boolean):Promise<string>{
  for(let attempt=0;attempt<2;attempt++){
    if(!available())throw Error('浏览器已被关闭');
    const result=await read();
    if(!available())throw Error('截图期间网页已变化，请重新观察');
    if(result!==null)return result;
    if(attempt===0)await new Promise<void>(done=>setTimeout(done,100));
  }
  throw Error('网页仍为空白，请等页面加载后再读取');
}

// Android AgentBrowserSession.BrowserChrome @ bc970716. A JS confirm belongs to
// this visible panel and the exact document that raised it. It is never a tool.
export interface PageConfirmation {
  readonly kind:'confirm';
  readonly origin:string;
  readonly message:string;
}
export class BrowserPageConfirmation {
  private request?:PageConfirmation;
  private reply?:(accepted:boolean)=>void;
  get pending():PageConfirmation|undefined{return this.request;}
  get needsUserAttention():boolean{return !!this.request;}
  ask(url:string,message:string,current:()=>boolean,result:(accepted:boolean)=>void):PageConfirmation|undefined{
    if(this.request||!url.startsWith('https://')||!this.available(current)){
      result(false);
      return undefined;
    }
    this.request={kind:'confirm',origin:url.split('/').slice(0,3).join('/'),message};
    this.reply=(accepted:boolean)=>result(accepted&&this.available(current));
    return this.request;
  }
  private available(current:()=>boolean):boolean{
    try{return current();}catch(_){return false;}
  }
  resolveFromUser(request:PageConfirmation,accepted:boolean):boolean{
    if(this.request!==request)return false;
    const reply=this.reply;
    // Detach before notifying ArkWeb. Its reply can synchronously raise the next dialog.
    this.request=undefined;
    this.reply=undefined;
    reply?.(accepted);
    return true;
  }
  dismiss():void{
    if(this.request)this.resolveFromUser(this.request,false);
  }
}

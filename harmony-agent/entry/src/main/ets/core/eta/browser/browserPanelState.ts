// Ported from agent/browser/{BrowserSessionRegistry,BrowserCaptureReadiness}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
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
  private pending='';
  private failed='';
  begin(url:string):void{this.pending=url;this.failed='';}
  fail(url:string,mainFrame:boolean):boolean{
    if(!mainFrame||!url||url!==this.pending)return false;
    this.pending='';
    this.failed=url;
    return true;
  }
  end(url:string,current:string):boolean{
    // ArkWeb can report onPageEnd for an error document. Never record it as
    // a successful visit or let an earlier page replace the failed address.
    if(!url||this.failed||url!==current||this.pending&&url!==this.pending)return false;
    this.pending='';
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

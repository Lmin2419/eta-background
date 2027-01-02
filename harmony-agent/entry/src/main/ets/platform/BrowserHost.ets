import { image } from '@kit.ImageKit';
import { util } from '@kit.ArkTS';
import { webview } from '@kit.ArkWeb';
import { BrowserReceiptHistory } from '../core/eta/browser/browserStrip';
import { BrowserPort, BrowserTools } from '../core/browser';
import { BrowserPanels, captureVisiblePage, uniformBlank } from '../core/eta/browser/browserPanelState';

export class BrowserHost implements BrowserPort {
  private static panels:BrowserPanels<BrowserHost>=new BrowserPanels<BrowserHost>();
  static get current():BrowserHost|undefined{return BrowserHost.panels.current;}
  controller:webview.WebviewController=new webview.WebviewController();
  constructor(){try{webview.WebviewController.enableWholeWebPageDrawing();}catch(_){}}
  attached=false;
  private paused=false;
  onAgentUse?:()=>void;
  setPaused(value:boolean):void{
    if(this.paused===value)return;
    if(value)this.receipts.protect();
    this.paused=value;this.invalidate();
  }
  frameReady():boolean{return this.attached&&this.visible()&&BrowserHost.panels.owns(this,this.owner);}
  private agentOperation():void{
    if(!this.ready())return;
    this.onAgentUse?.();
  }
  readonly receipts:BrowserReceiptHistory=new BrowserReceiptHistory();
  owner='';
  tools:BrowserTools=new BrowserTools(this);
  private revision=0;
  private visible:()=>boolean=()=>true;
  private width=1280;
  private height=800;
  setVisibleCheck(check:()=>boolean):void{this.visible=check;}
  setViewport(width:number,height:number):void{
    if(!(width>0&&height>0&&Number.isFinite(width)&&Number.isFinite(height)))return;
    const x=Math.round(width),y=Math.round(height);
    if(x<1||y<1||x===this.width&&y===this.height)return;
    this.width=x;this.height=y;this.invalidate();
  }
  activate(id:string,onDetach?:()=>void):void{
    this.receipts.clear();this.owner=id;this.paused=false;this.visible=()=>true;
    BrowserHost.panels.attach(this,id,()=>{this.invalidate();onDetach?.();});
  }
  ready():boolean{return !this.paused&&this.frameReady();}
  release(id:string):void{
    BrowserHost.panels.release(this,id);
    if(this.owner===id){this.receipts.clear();this.attached=false;this.owner='';this.visible=()=>false;}
  }
  invalidate():void{this.revision++;this.tools.invalidate();}
  async navigate(url:string):Promise<void>{
    if(!this.ready())throw new Error('浏览器已关闭');
    this.agentOperation();this.invalidate();
    try{this.controller.loadUrl(url);}
    catch(_){throw new Error('BROWSER_NAVIGATION_FAILED');}
  }
  async snapshot():Promise<string>{
    this.agentOperation();const expected=this.revision;
    return captureVisiblePage(()=>this.capture(),()=>this.ready()&&this.revision===expected);
  }
  private async releasePixel(pixel?:image.PixelMap):Promise<void>{
    if(!pixel)return;
    try{await pixel.release();}
    catch(_){/* Late callbacks can refer to a pixel map already released by ArkWeb. */}
  }
  private async capture():Promise<string|null>{
    const pixel=await new Promise<image.PixelMap>((resolve,reject)=>{
      let settled=false;
      const timer=setTimeout(()=>{settled=true;reject(new Error('网页截图超时'));},10000);
      try{
        this.controller.webPageSnapshot({id:util.generateRandomUUID(),size:{width:this.width+'px',height:this.height+'px'}},(error,result)=>{
          clearTimeout(timer);
          if(settled){void this.releasePixel(result?.imagePixelMap);return;}
          settled=true;
          if(error||!result?.status||!result.imagePixelMap){void this.releasePixel(result?.imagePixelMap);reject(new Error('网页截图不可用'));}
          else resolve(result.imagePixelMap);
        });
      }catch(_){clearTimeout(timer);settled=true;reject(new Error('BROWSER_CAPTURE_FAILED'));}
    });
    try{
      const info=await pixel.getImageInfo();
      if(info.pixelFormat===image.PixelMapFormat.BGRA_8888||info.pixelFormat===image.PixelMapFormat.RGBA_8888||
        info.pixelFormat===image.PixelMapFormat.ARGB_8888){
        const bytes=new ArrayBuffer(pixel.getPixelBytesNumber());
        await pixel.readPixelsToBuffer(bytes);
        if(uniformBlank(new Uint8Array(bytes),info.size.width,info.size.height,pixel.getBytesNumberPerRow(),
          info.pixelFormat===image.PixelMapFormat.ARGB_8888))return null;
      }
      const packer=image.createImagePacker();
      try{
        const bytes=await packer.packToData(pixel,{format:'image/png',quality:90});
        if(!bytes?.byteLength)throw Error('BROWSER_CAPTURE_FAILED');
        const encoded=await new util.Base64Helper().encodeToString(new Uint8Array(bytes));
        if(!encoded?.trim())throw Error('BROWSER_CAPTURE_FAILED');
        return 'data:image/png;base64,'+encoded;
      }finally{await packer.release();}
    }catch(_){
      throw new Error('BROWSER_CAPTURE_FAILED');
    }finally{await this.releasePixel(pixel);}
  }
  async script(code:string):Promise<string>{
    if(!this.ready())throw new Error('浏览器不可用');
    this.agentOperation();const revision=this.revision;
    let result:string;
    try{result=await this.controller.runJavaScript(code);}
    catch(_){
      // ArkWeb may include script arguments or page text in an exception.
      // A failed action is never replayed by the host.
      throw new Error('BROWSER_ACTION_FAILED');
    }
    if(!this.ready()||revision!==this.revision)throw new Error('浏览器已关闭或网页已变化');
    return result;
  }
}

// Ported from ui/components/{ChatImageCache,ChatMessageItem}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { image } from '@kit.ImageKit';
import { chatImagePixels,decodeChatImage,releaseChatPixels } from '../../../platform/pang/media/ChatImagePixels';
import { THUMBNAIL_PX,DisplayImage } from '../../../core/pang/media/chatImageCache';

@Component
export struct ChatImagePixels {
  @Prop @Watch('reset') source:string='';
  @Prop controlId:string='';
  @Prop label:ResourceStr='';
  @Prop description:ResourceStr='';
  @Prop limit:number=THUMBNAIL_PX;
  @Prop fit:ImageFit=ImageFit.Cover;
  onFailed?:()=>void;
  onAspect?:(aspect:number)=>void;
  @State private pixels:image.PixelMap|undefined=undefined;
  @State private fallback:boolean=false;
  private retained?:DisplayImage<image.PixelMap>;
  private generation:number=0;
  private visible:boolean=false;
  aboutToDisappear():void{this.visible=false;this.drop();}
  private drop():void{
    this.generation++;
    const old=this.retained;
    this.retained=undefined;this.pixels=undefined;this.fallback=false;
    if(old&&!old.shared)void releaseChatPixels(old.pixels);
  }
  private reset():void{
    this.drop();
    if(this.visible)this.show();
  }
  private show():void{
    const source=this.source,limit=this.limit;
    const current=chatImagePixels.get(source,limit);
    if(current){this.retained=current;this.pixels=current.pixels;return;}
    void this.load(source,limit,++this.generation);
  }
  private async load(source:string,limit:number,generation:number):Promise<void>{
    const active=():boolean=>this.visible&&generation===this.generation&&this.source===source;
    try{
      const frame=await chatImagePixels.open(source,limit,active,()=>decodeChatImage(source,limit,active));
      if(!frame)return;
      if(!active()){if(!frame.shared)await releaseChatPixels(frame.pixels);return;}
      this.retained=frame;this.pixels=frame.pixels;
    }catch(_){
      // Some hosts expose only the native Image node. Preserve its original
      // error and accessible retry path, including an unavailable local file.
      if(active())this.fallback=true;
    }
  }
  private accessible(value:ResourceStr):string{
    if(typeof value==='string')return value;
    try{return this.getUIContext().getHostContext()?.resourceManager.getStringSync(value.id)||'';}
    catch(_){return '';}
  }
  build(){
    Stack(){
      if(this.pixels||this.fallback){
        Image(this.pixels??this.source).width('100%').height('100%').objectFit(this.fit).id(this.controlId)
          .accessibilityText(this.accessible(this.label)).accessibilityDescription(this.accessible(this.description))
          .onComplete(event=>{if(event&&event.height>0)this.onAspect?.(event.width/event.height);})
          .onError(()=>{this.onFailed?.();})
      }
    }.width('100%').height('100%').onVisibleAreaChange([0],(visible:boolean,ratio:number)=>{
      const next=visible&&ratio>0;
      if(this.visible===next)return;
      this.visible=next;
      if(next)this.show();else this.drop();
    })
  }
}

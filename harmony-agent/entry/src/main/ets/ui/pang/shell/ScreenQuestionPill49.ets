// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/ScreenQuestion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { curves, window } from '@kit.ArkUI';
import { ScreenQuestionSettings, pickQuestionImage } from '../../../platform/ScreenQuestionSettings';
import { ScreenQuestion49, ScreenQuestionPreferences, ShotPrompt, shotPreferences } from '../../../core/pang/shell/screenQuestion49';
import { FoundationController } from '../../../core/foundation/controller';
import { PangMotion as M, PangShapes as R, PangSpacing as G, PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct ScreenQuestionPill49 {
  controller:FoundationController|undefined=undefined;
  @Prop preview:boolean=false;
  @Prop @Watch('checkReady') eligible:boolean=false;
  @StorageLink('pangShotEnabled49') @Watch('toggle') private shotEnabled:boolean=true;
  @State private prompt:ShotPrompt='';
  private settings:ScreenQuestionPreferences=shotPreferences();
  private model?:ScreenQuestion49;
  private prefs?:ScreenQuestionSettings;
  private epoch:number=0;
  private win?:window.Window;
  private mounted:boolean=false;
  private active:boolean=true;
  private picking:boolean=false;
  private pendingError:Resource|undefined=undefined;
  private notifyError(message:Resource):void{
    if(!this.active){this.pendingError=message;return;}
    try{this.getUIContext().getPromptAction().showToast({message,duration:2000});}
    catch(_){this.controller?.log('app','capture.toast','unavailable');}
  }

  private event=(event:window.WindowEventType):void=>{
    this.active=event===window.WindowEventType.WINDOW_ACTIVE;
    if(!this.active)this.model?.dismiss();
    else if(this.pendingError){
      const message=this.pendingError;
      this.pendingError=undefined;
      this.notifyError(message);
    }
  };
  private captured=():void=>{
    if(!this.mounted||!this.eligible||this.picking||!this.active||!this.shotEnabled)return;
    // 正在操作手机时，截图是 PANG 自己看屏幕用的，不是用户截的。
    const phone=this.controller?.ports.phone;
    if(phone&&(phone.state.phase!=='idle'||phone.link.state.phase==='checking'))return;
    this.model?.show(true);
  };
  private checkReady():void{if(!this.eligible)this.model?.dismiss();}
  private toggle():void{
    if(this.model&&this.settings.enabled!==this.shotEnabled)this.model.configure(this.shotEnabled);
  }
  private persist(next:ScreenQuestionPreferences):boolean{
    try{
      if(!this.preview){
        if(!this.prefs)throw Error('missing capture settings');
        this.prefs.save(next);
      }
    }catch(_){
      this.shotEnabled=this.settings.enabled;
      this.controller?.log('app','capture.preference','write');
      this.notifyError($r('app.string.page_save_failed_40525a'));
      return false;
    }
    this.settings=next;
    if(this.shotEnabled!==next.enabled)this.shotEnabled=next.enabled;
    return true;
  }
  aboutToAppear():void{
    const epoch=++this.epoch;
    this.mounted=true;this.picking=false;this.active=true;
    const ctx=this.getUIContext().getHostContext() as common.UIAbilityContext;
    if(!this.preview){
      try{
        this.prefs=new ScreenQuestionSettings(ctx);
        this.settings=this.prefs.read();
      }catch(_){
        this.controller?.log('app','capture.preference','read');
        this.settings=shotPreferences(false);
      }
    }else{this.settings=shotPreferences(this.shotEnabled);}
    this.shotEnabled=this.settings.enabled;
    this.model=new ScreenQuestion49(this.settings,(next:ScreenQuestionPreferences)=>this.persist(next),
      (value:ShotPrompt)=>{this.prompt=value;});
    if(this.preview)return;
    window.getLastWindow(ctx).then((main:window.Window)=>{
      if(!this.mounted||this.epoch!==epoch)return;
      this.win=main;
      main.on('windowEvent',this.event);
      main.on('screenshot',this.captured);
    }).catch(()=>{
      if(!this.mounted||this.epoch!==epoch)return;
      this.unsubscribe();
      this.controller?.log('app','capture.listener','unavailable');
    });
  }
  aboutToDisappear():void{
    this.mounted=false;this.epoch++;this.pendingError=undefined;
    this.model?.dismiss();
    this.model=undefined;this.prefs=undefined;
    this.unsubscribe();
  }
  private unsubscribe():void{
    try{this.win?.off('screenshot',this.captured);}catch(_){}
    try{this.win?.off('windowEvent',this.event);}catch(_){}
    this.win=undefined;
  }
  private async choose():Promise<void>{
    if(!this.eligible||!this.active||this.picking||!this.model?.accept())return;
    const epoch=this.epoch;
    this.picking=true;
    try{
      const uri=await pickQuestionImage();
      if(!uri||!this.mounted||this.epoch!==epoch||!this.eligible||!this.shotEnabled)return;
      const ctx=this.getUIContext().getHostContext() as common.UIAbilityContext;
      await this.controller?.askShared([{uri,type:'general.image'}],ctx.applicationInfo.name);
    }catch(_){
      if(this.mounted&&this.epoch===epoch){
        this.controller?.log('app','capture.image','unavailable');
        this.notifyError($r('app.string.ask_unreadable'));
      }
    }finally{if(this.epoch===epoch)this.picking=false;}
  }
  // 安卓把它放在屏幕右边中间（Gravity.END | CENTER_VERTICAL，离边 12dp）。组件只有胶囊自己那么大：
  // 以前放在顶上，正好盖住右上角的「…」，点「…」会误开系统选图。
  build(){
    if(this.prompt){
      Button({type:ButtonType.Normal}){
        Text(this.prompt==='hint'?$r('app.string.ask_capture_hint'):$r('app.string.ask_capture'))
          .fontSize(T.Subhead).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_on_primary_button'))
          .textAlign(TextAlign.Center)
      }.padding({top:G.Md,bottom:G.Md,left:G.Lg,right:G.Lg}).margin({left:G.Md,right:G.Md})
        .constraintSize({minHeight:48}).borderRadius(R.Md)
        .id('ask-shot').backgroundColor($r('app.color.pang_primary_button')).onClick(()=>{void this.choose();})
        .transition(TransitionEffect.asymmetric(
          this.pose(M.Short,M.Standard),this.pose(Math.trunc(M.Short*0.7),M.Accelerate)))
    }
  }
  private pose(duration:number,ease:number[]):TransitionEffect{
    return TransitionEffect.opacity(0).combine(TransitionEffect.scale({x:M.PressScale,y:M.PressScale}))
      .animation({duration,curve:curves.cubicBezierCurve(ease[0],ease[1],ease[2],ease[3])});
  }
}

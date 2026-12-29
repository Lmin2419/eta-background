// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/ScreenQuestion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';
import { preferences } from '@kit.ArkData';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { ScreenQuestion49, ScreenQuestionPreferences, ShotPrompt, shotPreferences } from '../../../core/pang/shell/screenQuestion49';
import { FoundationController } from '../../../core/foundation/controller';
import { PangSpacing as G, PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct ScreenQuestionPill49 {
  controller:FoundationController|undefined=undefined;
  @Prop preview:boolean=false;
  @Prop @Watch('checkReady') eligible:boolean=false;
  @StorageLink('pangShotEnabled49') @Watch('toggle') private shotEnabled:boolean=true;
  @State private prompt:ShotPrompt='';
  private settings:ScreenQuestionPreferences=shotPreferences();
  private model?:ScreenQuestion49;
  private prefs?:preferences.Preferences;
  private win?:window.Window;
  private mounted:boolean=false;
  private active:boolean=true;
  private picking:boolean=false;

  private event=(event:window.WindowEventType):void=>{
    this.active=event===window.WindowEventType.WINDOW_ACTIVE;
    if(!this.active)this.model?.dismiss();
  };
  private captured=():void=>{
    if(!this.mounted||!this.eligible||this.picking||!this.active||!this.shotEnabled)return;
    this.model?.show(true);
  };
  private checkReady():void{if(!this.eligible)this.model?.dismiss();}
  private toggle():void{
    if(this.model&&this.settings.enabled!==this.shotEnabled)this.model.configure(this.shotEnabled);
  }
  private persist(next:ScreenQuestionPreferences):void{
    try{
      if(this.prefs){
        this.prefs.putSync('enabled',next.enabled);
        this.prefs.putSync('ignored',next.ignored);
        this.prefs.putSync('hint',next.hinted);
        this.prefs.flushSync();
      }
    }catch(_){
      this.controller?.log('app','capture.preference','write');
      this.getUIContext().getPromptAction().showToast({message:$r('app.string.page_save_failed_40525a')});
    }
    this.settings=next;
    if(this.shotEnabled!==next.enabled)this.shotEnabled=next.enabled;
  }
  aboutToAppear():void{
    this.mounted=true;
    const ctx=this.getUIContext().getHostContext() as common.UIAbilityContext;
    if(!this.preview){
      try{
        this.prefs=preferences.getPreferencesSync(ctx,{name:'screen_question'});
        this.settings=shotPreferences(this.prefs.getSync('enabled',true)===true,
          Number(this.prefs.getSync('ignored',0)),this.prefs.getSync('hint',false)===true);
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
      if(!this.mounted)return;
      this.win=main;
      main.on('windowEvent',this.event);
      main.on('screenshot',this.captured);
    }).catch(()=>{this.controller?.log('app','capture.listener','unavailable');});
  }
  aboutToDisappear():void{
    this.mounted=false;
    this.model?.dismiss();
    this.model=undefined;
    try{this.win?.off('screenshot',this.captured);}catch(_){}
    try{this.win?.off('windowEvent',this.event);}catch(_){}
    this.win=undefined;
  }
  private async choose():Promise<void>{
    if(!this.eligible||!this.active||this.picking||!this.model?.accept())return;
    this.picking=true;
    try{
      const options=new photoAccessHelper.PhotoSelectOptions();
      options.MIMEType=photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
      options.maxSelectNumber=1;
      const selected=await new photoAccessHelper.PhotoViewPicker().select(options);
      const uri=selected.photoUris[0];
      if(!uri||!this.mounted)return;
      const ctx=this.getUIContext().getHostContext() as common.UIAbilityContext;
      await this.controller?.askShared([{uri,type:'general.image'}],ctx.applicationInfo.name);
    }catch(_){
      if(this.mounted)this.getUIContext().getPromptAction().showToast({message:$r('app.string.ask_unreadable')});
    }finally{this.picking=false;}
  }
  build(){
    if(this.prompt){
      Row(){
        Blank().hitTestBehavior(HitTestMode.None)
        Button({type:ButtonType.Capsule}){
          Text(this.prompt==='hint'?$r('app.string.ask_capture_hint'):$r('app.string.ask_capture'))
            .fontSize(T.Subhead).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_on_primary_button'))
            .textAlign(TextAlign.Center)
        }.padding({top:G.Sm,bottom:G.Sm,left:G.Lg,right:G.Lg}).constraintSize({minHeight:48,maxWidth:'90%'})
          .id('ask-shot').backgroundColor($r('app.color.pang_primary_button')).onClick(()=>{void this.choose();})
      }.width('100%').padding({right:G.Md}).hitTestBehavior(HitTestMode.Transparent)
    }
  }
}

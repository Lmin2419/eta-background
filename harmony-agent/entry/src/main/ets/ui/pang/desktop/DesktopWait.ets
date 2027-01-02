// Ported from DesktopWait.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DESKTOP_WAIT_MS } from '../../../core/pang/desktop/desktopRead';
import { PangTypography as T, PangSpacing as S } from '../../../core/eta/pangTokens';

@Component
export struct DesktopWait {
  @Prop @Watch('reset') request:number=0;
  onCancel:()=>void=()=>{};
  @State private delayed:boolean=false;
  private timer:number=-1;
  private reset():void{
    clearTimeout(this.timer);this.delayed=false;
    const current=this.request;
    this.timer=setTimeout(()=>{if(current===this.request)this.delayed=true;},DESKTOP_WAIT_MS);
  }
  aboutToAppear():void{this.reset();}
  aboutToDisappear():void{clearTimeout(this.timer);}
  build(){
    Column(){
      if(this.delayed){
        Text($r('app.string.desktop_loading')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
        Button($r('app.string.action_cancel')).id('desktop-read-cancel').constraintSize({minHeight:S.MinTouchTarget})
          .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary')).onClick(this.onCancel)
      }else{
        LoadingProgress().width(32).height(32).id('desktop-read-progress')
      }
    }.width('100%').padding(16)
  }
}

// Ported from DesktopFailureHint.kt and DesktopInlineCards.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DesktopFailure} from '../../../core/pang/desktop/desktopFailure';
import {PangTypography as T,PangSpacing as S,PangShapes as R} from '../../../core/eta/pangTokens';
import {copyEtaText} from '../../../platform/EtaTextActions';

export function failureLabel(failure:DesktopFailure,turn:boolean):Resource{
  switch(failure.hint){
    case 'key':return $r('app.string.desk37_need_key');
    case 'model':return $r('app.string.desk37_model');
    case 'workspace':return $r('app.string.desk37_workspace');
    case 'preset':return $r('app.string.desk37_preset');
    case 'search':return $r('app.string.desk37_search');
    case 'plugin':return $r('app.string.desktop_error_old_plugin');
    case 'login':return $r('app.string.desk39_login');
    case 'ready':return $r('app.string.desk39_host_ready');
    case 'duplicate':return $r('app.string.desk39_duplicate_host');
    case 'identity':return $r('app.string.desk39_missing_session');
    case 'moved':return $r('app.string.desk39_workspace_moved_unconfirmed');
    case 'rate':return $r('app.string.desk39_rate_limit');
    default:return turn?$r('app.string.desktop_retry_title'):$r('app.string.desktop_err_request_failed');
  }
}

@Component
export struct DesktopFailureDetails{
  @Prop @Watch('reset') failure:DesktopFailure={hint:'',detail:'',chooseModel:false};
  @Prop turn:boolean=false;
  @Prop canChoose:boolean=false;
  choose:()=>void=()=>{};
  @Prop retryable:boolean=false;
  @Prop busy:boolean=false;
  retry:()=>void=()=>{};
  @State private details:boolean=false;
  @State private copied:boolean=false;
  @State private copyError:boolean=false;
  private reset():void{this.details=false;this.copied=false;this.copyError=false;}
  private async copy():Promise<void>{
    const text=this.failure.detail;
    if(!text)return;
    this.copyError=false;
    try{await copyEtaText(text);if(text===this.failure.detail)this.copied=true;}
    catch(_){if(text===this.failure.detail)this.copyError=true;}
  }
  @Builder private sheet(){
    Scroll(){
      Column({space:S.Md}){
        Text(failureLabel(this.failure,this.turn)).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        Text(this.failure.detail).id('desktop-failure-text').width('100%').fontSize(T.Caption)
          .fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.LocalDevice)
        Button(this.copied?$r('app.string.copy_copied'):$r('app.string.desk37_copy'))
          .id('desktop-failure-copy').constraintSize({minHeight:S.MinTouchTarget})
          .backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary'))
          .onClick(()=>{void this.copy();})
        if(this.copyError){
          Text($r('app.string.pang_trial_copy_failed')).fontSize(T.Caption).fontColor($r('app.color.pang_danger'))
        }
      }.width('100%').padding(S.Lg)
    }.width('100%').constraintSize({maxHeight:620})
  }
  build(){
    Column({space:10}){
      Row({space:8}){
        Circle().width(16).height(16).fill(Color.Transparent).stroke($r('app.color.pang_attention')).strokeWidth(2)
        Text(failureLabel(this.failure,this.turn)).layoutWeight(1).fontSize(T.Subhead).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).id('desktop-failure-title')
      }.width('100%')
      if(this.failure.detail){
        Text($r('app.string.desk37_details')).id('desktop-failure-details').fontSize(T.Caption)
          .fontColor($r('app.color.pang_accent')).padding({top:2,bottom:2})
          .onClick(()=>{this.copied=false;this.copyError=false;this.details=true;})
      }
      if(this.retryable||this.failure.chooseModel&&this.canChoose){
        Row({space:8}){
          if(this.failure.chooseModel&&this.canChoose){
            Button($r('app.string.desk37_choose')).id('desktop-failure-model').constraintSize({minHeight:S.MinTouchTarget})
              .layoutWeight(1).backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary')).onClick(this.choose)
          }
          if(this.retryable){
            Button($r('app.string.desktop_retry_action')).id('desktop-failure-retry').constraintSize({minHeight:S.MinTouchTarget})
              .layoutWeight(1).backgroundColor($r('app.color.pang_accent')).fontColor($r('app.color.pang_on_accent')).onClick(this.retry)
          }
        }.width('100%').enabled(!this.busy)
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(14).borderRadius(R.Lg)
      .backgroundColor($r('app.color.pang_surface_raised'))
      .bindSheet($$this.details,this.sheet,{height:SheetSize.FIT_CONTENT,title:{title:$r('app.string.desk37_details')}})
  }
}

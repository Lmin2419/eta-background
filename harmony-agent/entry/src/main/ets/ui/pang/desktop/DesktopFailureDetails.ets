// Ported from DesktopFailureHint.kt and DesktopInlineCards.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DesktopFailure} from '../../../core/pang/desktop/desktopFailure';
import {PangTypography as T,PangSpacing as S,PangShapes as R} from '../../../core/eta/pangTokens';
import {copyEtaText} from '../../../platform/EtaTextActions';

export function desktopErrorLabel(code:string):Resource{
  switch(code){
    case 'not-queued':return $r('app.string.desktop_error_not_queued');
    case 'busy':return $r('app.string.desktop_error_busy');
    case 'not-live':return $r('app.string.desktop_error_not_live');
    case 'bad-request':
    case 'unknown-op':return $r('app.string.desktop_error_old_plugin');
    case 'fork-unavailable':return $r('app.string.desktop_error_fork_unavailable');
    case 'not-retryable':return $r('app.string.desktop_error_not_retryable');
    case 'unsupported':return $r('app.string.desktop_error_unsupported');
    case 'not-found':return $r('app.string.desktop_error_not_found');
    case 'conflict':return $r('app.string.desktop_error_conflict');
    case 'archived':return $r('app.string.desktop_error_archived');
    case 'invalid':
    case 'refused':return $r('app.string.desktop_error_refused');
    case 'unavailable':return $r('app.string.desktop_error_unavailable');
    case 'offline':return $r('app.string.desktop_error_offline');
    case 'timeout':return $r('app.string.desktop_connection_timeout');
    default:return $r('app.string.desktop_connection_diagnose');
  }
}

export function failureLabel(failure:DesktopFailure,turn:boolean,code:string=''):Resource{
  switch(failure.hint){
    case 'key':return $r('app.string.desktop_failure_need_key');
    case 'model':return failure.detail.toLowerCase().includes('no configured model')?
      $r('app.string.desktop_model_not_configured'):$r('app.string.desktop_failure_model');
    case 'image':return $r('app.string.desktop_model_no_images');
    case 'effort':return $r('app.string.desktop_model_no_effort');
    case 'workspace':return $r('app.string.desktop_failure_workspace');
    case 'preset':return $r('app.string.desktop_failure_preset');
    case 'search':return $r('app.string.desktop_failure_search');
    case 'plugin':return $r('app.string.desktop_failure_plugin');
    case 'login':return $r('app.string.desktop_connection_login');
    case 'ready':return $r('app.string.desktop_connection_host_ready');
    case 'duplicate':return $r('app.string.desktop_connection_duplicate_host');
    case 'identity':return $r('app.string.desktop_connection_missing_session');
    case 'moved':return $r('app.string.desktop_connection_workspace_moved_unconfirmed');
    case 'rate':return $r('app.string.desktop_connection_rate_limit');
    default:return turn?$r('app.string.desktop_retry_title'):desktopErrorLabel(code);
  }
}

@Component
export struct DesktopFailureDetails{
  @Prop @Watch('reset') failure:DesktopFailure={hint:'',detail:'',chooseModel:false};
  @Prop turn:boolean=false;
  @Prop code:string='';
  @Prop canChoose:boolean=false;
  choose:()=>void=()=>{};
  dismiss:()=>void=()=>{};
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
        Text(failureLabel(this.failure,this.turn,this.code)).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        Text(this.failure.detail).id('desktop-failure-text').width('100%').fontSize(T.Caption)
          .fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.LocalDevice)
        Button(this.copied?$r('app.string.copy_copied'):$r('app.string.desktop_failure_copy'))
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
    Column({space:9}){
      Row({space:8}){
        Stack(){
          Circle().width(16).height(16).fill($r('app.color.pang_attention'))
          Text('!').fontSize(12).fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_on_accent'))
        }.width(16).height(16).accessibilityLevel('no')
        Text(failureLabel(this.failure,this.turn,this.code)).layoutWeight(1).fontSize(T.Subhead).lineHeight(20)
          .fontColor($r('app.color.pang_text_primary')).id('desktop-failure-title')
      }.width('100%')
      if(this.failure.detail){
        Text($r('app.string.desktop_failure_details')).id('desktop-failure-details').fontSize(T.Caption)
          .fontColor($r('app.color.pang_text_secondary')).lineHeight(14)
          .onClick(()=>{this.copied=false;this.copyError=false;this.details=true;})
      }
      if(this.retryable||this.failure.chooseModel&&this.canChoose){
        Row({space:8}){
          if(this.failure.chooseModel&&this.canChoose){
            if(!this.turn){
              Button($r('app.string.action_close')).id('desktop-failure-dismiss').constraintSize({minHeight:S.MinTouchTarget})
                .layoutWeight(1).backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary')).onClick(this.dismiss)
            }
            Button($r('app.string.desktop_failure_choose')).id('desktop-failure-model').constraintSize({minHeight:S.MinTouchTarget})
              .layoutWeight(1).backgroundColor(this.turn?$r('app.color.pang_control_fill'):$r('app.color.pang_primary_button'))
              .fontColor(this.turn?$r('app.color.pang_text_primary'):$r('app.color.pang_on_primary_button')).onClick(this.choose)
          }
          if(this.retryable){
            Button($r('app.string.desktop_retry_action')).id('desktop-failure-retry').constraintSize({minHeight:44}).responseRegion({x:0,y:-2,width:'100%',height:S.MinTouchTarget})
              .layoutWeight(1).backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button')).onClick(this.retry)
          }
        }.width('100%').enabled(!this.busy)
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding({left:10,right:10,top:14,bottom:14}).borderRadius(R.Lg)
      .backgroundColor($r('app.color.pang_surface_raised'))
      .bindSheet($$this.details,this.sheet,{height:SheetSize.FIT_CONTENT,title:{title:$r('app.string.desktop_failure_details')}})
  }
}

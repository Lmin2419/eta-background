// Ported from ui/screens/permissions/PermissionHealthScreen.kt and ui/app/hub/OnboardingScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup } from '../../eta/components/EtaPreferenceStyle';
import { EtaArrowPreference,EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { readSettingsPermissions,openTaskNotificationSettings,watchSettingsReturn } from '../../../platform/SettingsPermissions';
import { microphoneAction } from '../../../core/pang/shell/permissionStatus';
import { abilityAccessCtrl } from '@kit.AbilityKit';
import { common } from '@kit.AbilityKit';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';

@Component
export struct ShellPages {
  @Prop @Watch('refresh') state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  name:string='';
  argument:string='';
  @State private allowed:boolean=false;
  @State private sending:boolean=false;
  @State private pending:boolean=false;
  @State private failed:boolean=false;
  @State private noticeFailed:boolean=false;
  @State private noticeBusy:boolean=false;
  @State private microphone:boolean=false;
  @State private grantedOpen:boolean=false;
  @State private notificationKnown:boolean=false;
  @State private micKnown:boolean=false;
  @State private micDeclined:boolean=false;
  @State private readFailed:boolean=false;
  private mounted:boolean=false;
  @State private micFailed:boolean=false;
  private async requestMic():Promise<void>{
    if(this.pending||this.microphone)return;
    this.pending=true;this.micFailed=false;
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      const access=this.controller?.ports.settingsAccess;
      const result=await microphoneAction(this.micDeclined,
        async():Promise<number[]> => {
          if(access)return access.requestMicrophone();
          const reply=await abilityAccessCtrl.createAtManager().requestPermissionsFromUser(context,['ohos.permission.MICROPHONE']);
          if(reply.permissions.length!==1||reply.permissions[0]!=='ohos.permission.MICROPHONE')return [];
          return reply.authResults;
        },
        async():Promise<number[]> => access?access.openMicrophone():await abilityAccessCtrl.createAtManager().requestPermissionOnSetting(context,['ohos.permission.MICROPHONE']));
      if(!this.mounted)return;
      if(result!=='unknown')this.micDeclined=result==='denied';
      this.micFailed=result==='unknown';
    }catch(_){
      if(this.mounted)this.micFailed=true;
      this.controller?.log('app','settings.microphone','Request failed');
    }finally{if(this.mounted){this.pending=false;this.refresh();}}
  }
  private unwatch?:()=>void;
  aboutToAppear():void{
    this.mounted=true;this.refresh();
    if(this.name==='Permissions'){
      this.unwatch=watchSettingsReturn(this.getUIContext().getHostContext() as common.UIAbilityContext,()=>this.refresh());
    }
  }
  aboutToDisappear():void{this.mounted=false;this.unwatch?.();}
  private refresh():void{
    // A denied permission leaves enabled=false. The error must be observed
    // independently of the switch value, including after the page reopens.
    const notices=this.controller?.ports.chatNotifications;
    this.sending=notices?.enabled===true;
    this.noticeFailed=notices?.failed===true;
    this.noticeBusy=notices?.busy===true;
    const access=readSettingsPermissions(this.controller?.ports.settingsAccess);
    this.notificationKnown=access.notificationKnown;
    this.micKnown=access.microphoneKnown;
    this.allowed=access.notifications;
    this.microphone=access.microphone;
    if(!this.microphone&&!this.allowed)this.grantedOpen=false;
    if(this.microphone){this.micDeclined=false;this.micFailed=false;}
    this.readFailed=access.missing<0;
  }
  private async changeNotices(on:boolean):Promise<void>{
    const notices=this.controller?.ports.chatNotifications;
    if(!notices||this.pending||notices.busy||on===notices.enabled)return;
    this.pending=true;this.failed=false;
    try{await notices.toggle();}
    catch(_){this.failed=true;}
    finally{if(this.mounted){this.pending=false;this.refresh();}}
  }
  private async manage():Promise<void>{
    if(this.pending)return;
    this.failed=false;this.pending=true;
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      const access=this.controller?.ports.settingsAccess;
      if(access)await access.openNotifications();
      else await openTaskNotificationSettings(context);
    }catch(_){this.failed=true;this.controller?.log('app','settings.notifications.open','');}
    finally{if(this.mounted){this.pending=false;this.refresh();}}
  }
  private granted():number{return Number(this.allowed)+Number(this.microphone);}
  @Builder private coverage(){
    if(!this.readFailed){
      Text(this.granted()===2?$r('app.string.eta_permissions_ready'):$r('app.string.permission_group_missing',2-this.granted()))
        .fontColor($r('app.color.pang_text_primary')).fontWeight(FontWeight.Bold).fontSize(T.Title2)
        .lineHeight(T.Title2LineHeight+'fp').width('100%').id('permission-coverage').padding({bottom:12})
      Row({space:2}){
        if(this.granted()>0){
          Row().layoutWeight(this.granted()).height(8).borderRadius(4).backgroundColor($r('app.color.pang_text_primary'))
        }
        if(this.granted()<2){
          Row().layoutWeight(2-this.granted()).height(8).borderRadius(4).backgroundColor($r('app.color.pang_outline'))
        }
      }.width('100%').margin({bottom:16}).accessibilityLevel('no')
    }
  }
  @Builder private notificationPermission(){
      EtaArrowPreference({title:$r('app.string.background_notifications_title'),controlId:'permission-notifications',
        summary:!this.notificationKnown?$r('app.string.pang49_unknown_permission'):this.allowed?$r('app.string.background_notifications_enabled'):$r('app.string.background_notifications_disabled'),
        isEnabled:!this.pending,onAction:()=>{void this.manage();}})
  }
  @Builder private microphonePurpose(){
    Text($r('app.string.microphone_reason')).id('permission-microphone-purpose')
      .fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
      .fontColor($r('app.color.pang_text_secondary')).width('100%')
  }
  @Builder private microphonePermission(){
      EtaArrowPreference({controlId:'permission-microphone',title:$r('app.string.pang49_microphone'),
        summary:this.micDeclined?$r('app.string.pang_task_mic_declined'):!this.micKnown?$r('app.string.pang49_unknown_permission'):
          this.microphone?$r('app.string.pang49_allowed'):$r('app.string.pang49_denied'),
        hasBottom:!this.microphone&&!this.micDeclined,bottomAction:()=>{this.microphonePurpose()},
        isEnabled:!this.pending&&!this.microphone,onAction:()=>{void this.requestMic();}})
  }
  @Builder private disclosure(){
    Image($r('app.media.ic_rounded_expand_more')).width(20).height(20)
      .rotate({angle:this.grantedOpen?180:0}).fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
  }
  @Builder private permissions(){
    Column(){
      if(!this.allowed){this.notificationPermission()}
      if(!this.microphone){this.microphonePermission()}
      if(this.granted()>0){
        EtaPreferenceRow({controlId:'permission-granted',title:$r('app.string.permission_group_granted',this.granted()),
          hasActions:true,endActions:()=>{this.disclosure()},onAction:()=>{this.grantedOpen=!this.grantedOpen;}})
        if(this.grantedOpen){
          if(this.allowed){this.notificationPermission()}
          if(this.microphone){this.microphonePermission()}
        }
      }
      if(this.controller?.ports.chatNotifications){
        EtaSwitchPreference({title:$r('app.string.pang_local_notice_title'),checked:this.sending,
          controlId:'permission-chat-notifications',isEnabled:!this.pending&&!this.noticeBusy,
          summary:this.sending?$r('app.string.pang_chat_notice_preference_on'):$r('app.string.pang_chat_notice_preference_off'),
          onCheckedChange:(on:boolean)=>{void this.changeNotices(on);}})
      }
      if(this.readFailed||this.micFailed){
        Text(this.micFailed?$r('app.string.pang49_permission_manage_failed'):$r('app.string.pang49_unknown_permission'))
          .fontColor($r('app.color.miuix_error')).padding(S.Dp12).id('permission-status-message')
        EtaTextButton({text:$r('app.string.action_retry'),controlId:'permission-status-retry',
          onAction:()=>{this.micFailed=false;this.refresh();}})
      }
      if(this.failed||this.noticeFailed){
        Text($r('app.string.pang_local_notice_failed')).fontColor($r('app.color.miuix_error')).padding(S.Dp12)
      }
    }
  }
  @Builder private setup(){
    Column(){
      EtaArrowPreference({title:$r('app.string.onboarding_step_model_title'),summary:$r('app.string.onboarding_step_model_summary'),
        controlId:'onboarding-provider',onAction:()=>this.controller?.navigate('providers')})
      EtaArrowPreference({title:$r('app.string.onboarding_step_permissions_title'),controlId:'onboarding-permissions',
        summary:!this.notificationKnown?$r('app.string.pang49_unknown_permission'):this.allowed?$r('app.string.onboarding_done_step'):$r('app.string.background_notifications_disabled'),
        onAction:()=>{this.controller?.openLinePage('Permissions');}})
    }
  }
  @Builder private body(){
    Column(){
      if(this.name==='Permissions'){
        this.coverage()
        EtaPreferenceGroup({content:()=>{this.permissions();}})
      }else{
        EtaPreferenceGroup({content:()=>{this.setup();}})
        EtaTextButton({text:$r('app.string.onboarding_finish'),primary:true,controlId:'onboarding-finish',
          onAction:()=>this.controller?.navigate('chat')}).padding(S.Dp16)
      }
    }.width('100%')
  }
  build(){
    MiuixScaffoldPage({title:this.name==='Permissions'?$r('app.string.ui_permission_health_3048bb'):$r('app.string.onboarding_title'),
      content:()=>{this.body();},onBack:()=>{this.controller?.back();}})
  }
}

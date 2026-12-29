// Ported from ui/screens/permissions/PermissionHealthScreen.kt and ui/app/hub/OnboardingScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup } from '../../eta/components/EtaPreferenceStyle';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { readSettingsPermissions,openTaskNotificationSettings,watchSettingsReturn } from '../../../platform/SettingsPermissions';
import { abilityAccessCtrl } from '@kit.AbilityKit';
import { common } from '@kit.AbilityKit';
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
  @State private readFailed:boolean=false;
  @State private micFailed:boolean=false;
  private async requestMic():Promise<void>{
    if(this.pending||this.microphone)return;
    this.pending=true;this.micFailed=false;
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      const result=await abilityAccessCtrl.createAtManager().requestPermissionsFromUser(context,['ohos.permission.MICROPHONE']);
      this.micFailed=result.authResults[0]!==0;
    }catch(_){this.micFailed=true;this.controller?.log('app','settings.microphone','Request failed');}
    finally{this.pending=false;this.refresh();}
  }
  private unwatch?:()=>void;
  aboutToAppear():void{
    this.refresh();
    if(this.name==='Permissions'){
      this.unwatch=watchSettingsReturn(this.getUIContext().getHostContext() as common.UIAbilityContext,()=>this.refresh());
    }
  }
  aboutToDisappear():void{this.unwatch?.();}
  private refresh():void{
    // A denied permission leaves enabled=false. The error must be observed
    // independently of the switch value, including after the page reopens.
    const notices=this.controller?.ports.chatNotifications;
    this.sending=notices?.enabled===true;
    this.noticeFailed=notices?.failed===true;
    this.noticeBusy=notices?.busy===true;
    const access=readSettingsPermissions();
    this.allowed=access.notifications;
    this.microphone=access.microphone;
    this.readFailed=access.missing<0;
  }
  private async changeNotices(on:boolean):Promise<void>{
    const notices=this.controller?.ports.chatNotifications;
    if(!notices||this.pending||notices.busy||on===notices.enabled)return;
    this.pending=true;this.failed=false;
    try{await notices.toggle();}
    catch(_){this.failed=true;}
    finally{this.pending=false;this.refresh();}
  }
  private async manage():Promise<void>{
    if(this.pending)return;
    this.failed=false;this.pending=true;
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      await openTaskNotificationSettings(context);
    }catch(_){this.failed=true;this.controller?.log('app','settings.notifications.open','');}
    finally{this.pending=false;this.refresh();}
  }
  @Builder private permissions(){
    Column(){
      EtaArrowPreference({title:$r('app.string.background_notifications_title'),controlId:'permission-notifications',
        summary:this.allowed?$r('app.string.background_notifications_enabled'):$r('app.string.background_notifications_disabled'),
        isEnabled:!this.pending,onAction:()=>{void this.manage();}})
      if(this.controller?.ports.chatNotifications){
        EtaSwitchPreference({title:$r('app.string.pang_local_notice_title'),checked:this.sending,
          controlId:'permission-chat-notifications',isEnabled:!this.pending&&!this.noticeBusy,
          summary:this.sending?$r('app.string.pang_chat_notice_preference_on'):$r('app.string.pang_chat_notice_preference_off'),
          onCheckedChange:(on:boolean)=>{void this.changeNotices(on);}})
      }
      EtaArrowPreference({controlId:'permission-microphone',title:$r('app.string.pang49_microphone'),
        summary:this.microphone?$r('app.string.pang49_allowed'):$r('app.string.pang49_denied'),
        isEnabled:!this.pending&&!this.microphone,onAction:()=>{void this.requestMic();}})
      if(this.readFailed||this.micFailed){
        Text(this.micFailed?$r('app.string.pang49_permission_manage_failed'):$r('app.string.pang49_unknown_permission'))
          .fontColor($r('app.color.miuix_error')).padding(S.Dp12)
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
        summary:this.allowed?$r('app.string.onboarding_done_step'):$r('app.string.background_notifications_disabled'),
        onAction:()=>{this.controller?.openLinePage('Permissions');}})
    }
  }
  @Builder private body(){
    Column(){
      if(this.name==='Permissions'){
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

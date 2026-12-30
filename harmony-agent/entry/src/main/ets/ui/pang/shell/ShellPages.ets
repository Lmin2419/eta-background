// Ported from ui/screens/permissions/PermissionHealthScreen.kt and ui/app/hub/OnboardingScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AssistantOverlaySettings49 } from './AssistantOverlaySettings49';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { homeSpacing, homeTextLength } from '../../../core/pang/shell/homeType50';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup } from '../../eta/components/EtaPreferenceStyle';
import { onboardingModelReady } from '../../../core/pang/shell/onboarding49';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { notificationManager } from '@kit.NotificationKit';
import { readSettingsPermissions, requestMicrophoneAccess } from '../../../platform/SettingsPermissions';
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
  @State private notificationKnown:boolean=false;
  @State private microphoneKnown:boolean=false;
  @State private micFailed:boolean=false;
  private async requestMic():Promise<void>{
    if(this.pending||this.microphone)return;
    this.pending=true;this.micFailed=false;
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      this.micFailed=!(await requestMicrophoneAccess(context));
    }catch(_){this.micFailed=true;this.controller?.log('app','settings.microphone','Request failed');}
    finally{this.pending=false;this.refresh();}
  }
  aboutToAppear():void{this.refresh();}
  private refresh():void{
    // A denied permission leaves enabled=false. The error must be observed
    // independently of the switch value, including after the page reopens.
    const notices=this.controller?.ports.chatNotifications;
    this.sending=notices?.enabled===true;
    this.noticeFailed=notices?.failed===true;
    this.noticeBusy=notices?.busy===true;
    const access=readSettingsPermissions();
    this.notificationKnown=access.notificationsKnown;
    this.microphoneKnown=access.microphoneKnown;
    this.allowed=access.notifications;
    this.microphone=access.microphone;
    if(this.microphone)this.micFailed=false;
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
      await notificationManager.openNotificationSettingsWithResult(context);
    }catch(_){this.failed=true;}
    finally{this.pending=false;this.refresh();}
  }
  @Builder private permissions(){
    Column(){
      EtaArrowPreference({title:$r('app.string.background_notifications_title'),controlId:'permission-notifications',
        summary:!this.notificationKnown?$r('app.string.pang49_unknown_permission'):
          this.allowed?$r('app.string.background_notifications_enabled'):$r('app.string.background_notifications_disabled'),
        isEnabled:!this.pending,onAction:()=>{void this.manage();}})
      if(this.controller?.ports.chatNotifications){
        EtaSwitchPreference({title:$r('app.string.pang_local_notice_title'),checked:this.sending,
          controlId:'permission-chat-notifications',isEnabled:!this.pending&&!this.noticeBusy,
          summary:this.sending?$r('app.string.pang_chat_notice_preference_on'):$r('app.string.pang_chat_notice_preference_off'),
          onCheckedChange:(on:boolean)=>{void this.changeNotices(on);}})
      }
      EtaArrowPreference({controlId:'permission-microphone',title:$r('app.string.pang49_microphone'),
        summary:!this.microphoneKnown?$r('app.string.pang49_unknown_permission'):
          this.microphone?$r('app.string.pang49_allowed'):$r('app.string.pang49_denied'),
        isEnabled:!this.pending&&!this.microphone,onAction:()=>{void this.requestMic();}})
      if(this.micFailed&&!this.microphone){
        Text($r('app.string.pang49_permission_manage_failed'))
          .fontColor($r('app.color.miuix_error')).padding(S.Dp12)
      }
      if(this.failed||this.noticeFailed){
        Text($r('app.string.pang_local_notice_failed')).fontColor($r('app.color.miuix_error')).padding(S.Dp12)
      }
    }
  }
  private guideScale():number{
    const ui=this.getUIContext();
    return ui.px2vp(ui.fp2px(16))/16;
  }
  private guideLength(base:number,style:number):string{
    return homeTextLength(base,style,this.guideScale());
  }
  private circle():number{
    const ui=this.getUIContext();
    const height=this.guideLength(20,15);
    return Math.max(30,(height.endsWith('vp')?parseFloat(height):ui.px2vp(ui.fp2px(20)))+6);
  }
  private modelReady():boolean{
    return onboardingModelReady(this.controller?.ports.profiles.document.profiles||this.state.providers);
  }
  private done(model:boolean):boolean{return model?this.modelReady():!this.readFailed&&this.allowed&&this.microphone;}
  @Builder private step(model:boolean){
    Row({space:12}){
      Stack(){
        if(this.done(model)){
          Image($r('app.media.ic_rounded_check')).width(this.circle()-12).height(this.circle()-12)
            .fillColor($r('app.color.pang_on_primary_button')).accessibilityText($r('app.string.onboarding_done_step'))
        }else{
          Text(model?'1':'2').fontSize(this.guideLength(15,15)).fontWeight(600).fontColor($r('app.color.pang_text_primary'))
        }
      }.width(this.circle()).height(this.circle()).borderRadius(this.circle()/2)
        .backgroundColor(this.done(model)?$r('app.color.pang_success'):$r('app.color.pang_surface_sunken'))
      Column({space:2}){
        Text(model?$r('app.string.onboarding_step_model_title'):$r('app.string.onboarding_step_permissions_title'))
          .fontSize(this.guideLength(17,17)).lineHeight(this.guideLength(22,17)).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        Text(model?$r('app.string.onboarding_step_model_summary'):$r('app.string.onboarding_step_permissions_harmony_summary'))
          .fontSize(this.guideLength(13,13)).lineHeight(this.guideLength(18,13)).fontColor($r('app.color.pang_text_secondary'))
      }.alignItems(HorizontalAlign.Start).layoutWeight(1)
      Button({type:ButtonType.Capsule}){
        Text(this.done(model)?$r('app.string.onboarding_done_step'):model?$r('app.string.onboarding_action_setup'):$r('app.string.onboarding_action_open'))
          .fontSize(this.guideLength(16,16)).textAlign(TextAlign.Center).fontColor($r('app.color.pang_accent'))
      }.backgroundColor(this.done(model)?$r('app.color.eta_transparent'):$r('app.color.pang_control_fill'))
        .constraintSize({minHeight:44,maxWidth:'39%'}).padding({left:14,right:14,top:8,bottom:8})
        .id(model?'onboarding-provider':'onboarding-permissions')
        .onClick(()=>{if(model)this.controller?.navigate('providers');else this.controller?.openLinePage('Permissions');})
    }.width('100%').padding(14).margin({top:5,bottom:5}).backgroundColor($r('app.color.pang_surface')).borderRadius(20)
  }
  @Builder private setup(){
    Column(){
      Text($r('app.string.onboarding_intro')).fontSize(this.guideLength(15,15)).lineHeight(this.guideLength(20,15)).fontColor($r('app.color.pang_text_secondary'))
        .width('100%').padding({left:16,right:16,top:6-2*homeSpacing(this.guideScale()),bottom:8}).id('onboarding-intro')
      this.step(true)
      this.step(false)
      Button($r('app.string.onboarding_finish')).id('onboarding-finish').fontSize(this.guideLength(17,17))
        .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
        .width('100%').constraintSize({minHeight:50}).borderRadius(25).margin({top:16,bottom:16})
        .onClick(()=>{this.controller?.navigate('chat');})
    }.width('100%').padding({left:16,right:16})
  }
  @Builder private body(){
    Column(){
      if(this.name==='Permissions'){
        EtaPreferenceGroup({content:()=>{this.permissions();}})
      }else{
        this.setup()
      }
    }.width('100%')
  }
  build(){
    if(this.name==='AssistantOverlaySettings'){
      AssistantOverlaySettings49({state:this.state,controller:this.controller})
    }else{
    MiuixScaffoldPage({settingsInsets:true,tightTitle:true,tightTitleBottom:2,capLargeHeading:true,chevronBack:true,
      title:this.name==='Permissions'?$r('app.string.ui_permission_health_3048bb'):$r('app.string.onboarding_title'),
      content:()=>{this.body();},onBack:()=>{this.controller?.back();}})
    }
  }
}

// Ported from ui/screens/permissions/PermissionHealthScreen.kt and ui/app/hub/OnboardingScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AssistantOverlaySettings49 } from './AssistantOverlaySettings49';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { homeSpacing, homeTextLength } from '../../../core/pang/shell/homeType50';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup } from '../../eta/components/EtaPreferenceStyle';
import { productProvidesModel } from '../../../platform/ChatProduct';
import { onboardingModelReady } from '../../../core/pang/shell/onboarding49';
import { EtaArrowPreference,EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { readSettingsPermissions,requestMicrophoneAccess,openTaskNotificationSettings,watchSettingsReturn } from '../../../platform/SettingsPermissions';
import { PhoneLinkCard } from '../phone/PhoneLinkCard';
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
          const allowed=await requestMicrophoneAccess(context);
          return [allowed?abilityAccessCtrl.GrantStatus.PERMISSION_GRANTED:abilityAccessCtrl.GrantStatus.PERMISSION_DENIED];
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
        .lineHeight(T.Title2LineHeight+'fp').width('100%').id('permission-coverage').padding({left:16,right:16,bottom:8})
      Row({space:2}){
        if(this.granted()>0){
          Row().layoutWeight(this.granted()).height(8).borderRadius(4).backgroundColor($r('app.color.pang_success'))
        }
        if(this.granted()<2){
          Row().layoutWeight(2-this.granted()).height(8).borderRadius(4).backgroundColor($r('app.color.pang_outline'))
        }
      }.width('100%').padding({left:16,right:16}).margin({bottom:16}).accessibilityLevel('no')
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
        summary:!this.micKnown?$r('app.string.pang49_unknown_permission'):this.micDeclined?$r('app.string.pang_task_mic_declined'):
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
    return productProvidesModel(this.state)||onboardingModelReady(this.controller?.ports.profiles.document.profiles||this.state.providers);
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
        this.coverage()
        if(this.controller?.ports.phone){PhoneLinkCard({work:this.controller.ports.phone})}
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

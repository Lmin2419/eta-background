// Ported from SettingsScreen.kt and KeepScreenOnMode.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';
import { openTaskNotificationSettings, watchSettingsReturn } from '../../../platform/SettingsPermissions';
import { NotificationStatusReader } from '../../../core/pang/tasks/taskNotificationAccess';
import { TaskScreen,KeepScreenMode,keepScreenModes } from '../../../core/pang/tasks/taskScreen';
import { EtaDropdownPreference,EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct TaskScreenPreference {
  screen?:TaskScreen;
  @State private mode:KeepScreenMode='foreground';
  @State private pending:boolean=false;
  @State private failed:boolean=false;
  private release?:()=>void;
  @Builder private taskLightbulbIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_lightbulb'),color:$r('app.color.eta_preference_blue')})
  }
  aboutToAppear():void{
    const service=this.screen;
    if(service)this.release=service.observe(()=>{
      this.mode=service.mode;this.pending=service.busy;this.failed=service.failed;
    });
  }
  aboutToDisappear():void{this.release?.();}
  private summary():Resource{
    return this.mode==='off'?$r('app.string.keep_screen_on_mode_off_summary'):this.mode==='foreground'?
      $r('app.string.layout_keep_screen_on_mode_foreground_summary'):$r('app.string.layout_keep_screen_on_mode_all_summary');
  }
  build(){
    Column(){
      EtaDropdownPreference({controlId:'task-screen-mode',title:$r('app.string.settings_keep_screen_on'),
        summary:this.summary(),isEnabled:!this.pending,hasLeading:true,separateValue:this.getUIContext().fp2px(1)>this.getUIContext().vp2px(1)*1.3,
        startAction:()=>{this.taskLightbulbIcon();},
        items:[new EtaDropdownItem('off',$r('app.string.keep_screen_on_mode_off')),
          new EtaDropdownItem('foreground',$r('app.string.keep_screen_on_mode_foreground')),
          new EtaDropdownItem('all',$r('app.string.keep_screen_on_mode_all'))],
        selectedIndex:keepScreenModes.indexOf(this.mode),onSelectedIndexChange:(index:number)=>{
          if(keepScreenModes[index])void this.screen?.choose(keepScreenModes[index]);
        }})
      if(this.mode!=='off'){
        Text($r('app.string.pang_task_screen_window')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .width('100%').padding({left:16,right:16,bottom:12})
      }
      if(this.failed){
        Text($r('app.string.settings_write_failed')).fontSize(T.Footnote).fontColor($r('app.color.miuix_error')).padding(12)
      }
    }.width('100%')
  }
}

@Component
export struct SystemNotificationPreference {
  report:(stage:string)=>void=()=>{};
  @State private pending:boolean=false;
  @State private allowed:boolean=false;
  @State private unknown:boolean=true;
  private mounted:boolean=false;
  private statusReader:NotificationStatusReader=new NotificationStatusReader();
  @State private failed:boolean=false;
  private unwatch?:()=>void;
  @Builder private taskNotificationsIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_notifications'),color:$r('app.color.eta_preference_blue')})
  }
  aboutToAppear():void{
    this.mounted=true;this.read();
    this.unwatch=watchSettingsReturn(this.getUIContext().getHostContext() as common.UIAbilityContext,()=>this.read());
  }
  aboutToDisappear():void{
    this.mounted=false;this.statusReader.close();this.unwatch?.();
  }
  private read():void{
    if(!this.mounted)return;
    void this.statusReader.read(()=>notificationManager.isNotificationEnabled(),(status:boolean|undefined)=>{
      this.unknown=status===undefined;
      if(status===undefined)this.report('settings.notifications.read');
      else this.allowed=status;
    });
  }
  private async manage():Promise<void>{
    if(this.pending)return;
    this.pending=true;this.failed=false;
    try{await openTaskNotificationSettings(this.getUIContext().getHostContext() as common.UIAbilityContext);}
    catch(_){this.failed=true;this.report('settings.notifications.open');}
    finally{this.pending=false;this.read();}
  }
  build(){
    Column(){
      EtaArrowPreference({controlId:'task-system-notifications',title:$r('app.string.background_notifications_title'),
        summary:this.unknown?$r('app.string.pang49_unknown_permission'):this.allowed?
          $r('app.string.background_notifications_enabled'):$r('app.string.background_notifications_disabled'),
        hasLeading:true,startAction:()=>{this.taskNotificationsIcon();},
        isEnabled:!this.pending,onAction:()=>{void this.manage();}})
      if(this.failed){
        Text($r('app.string.pang49_permission_manage_failed')).fontSize(T.Footnote).fontColor($r('app.color.miuix_error')).padding(12)
      }
    }.width('100%').onVisibleAreaChange([0,1],(visible:boolean)=>{if(visible)this.read();})
  }
}

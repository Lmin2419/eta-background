// Ported from ui/notifications/TaskLockScreenSettings.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatNotifications } from '../../../core/notices/chatNotifications';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct TaskLockScreenPreference {
  notices?:ChatNotifications;
  @State private allowed:boolean=false;
  @State private pending:boolean=false;
  @State private failed:boolean=false;
  aboutToAppear():void{this.allowed=this.notices?.showOnLockScreen===true;}
  private async change(allowed:boolean):Promise<void>{
    if(this.pending||!this.notices)return;
    this.pending=true;
    try{
      await this.notices.setShowOnLockScreen(allowed);
      this.allowed=this.notices.showOnLockScreen;
      this.failed=this.allowed!==allowed||this.notices.failed;
    }finally{this.pending=false;}
  }
  build(){
    Column(){
      EtaSwitchPreference({title:$r('app.string.task37_show_locked'),summary:$r('app.string.task37_locked_summary'),
        checked:this.allowed,isEnabled:!this.pending,controlId:this.allowed?'task-lock-details-on':'task-lock-details-off',
        onCheckedChange:(value:boolean)=>{void this.change(value);}})
      if(this.failed){
        Text($r('app.string.pang_local_notice_failed')).fontColor($r('app.color.miuix_error'))
          .fontSize(T.Footnote).padding(12)
      }
    }.width('100%')
  }
}

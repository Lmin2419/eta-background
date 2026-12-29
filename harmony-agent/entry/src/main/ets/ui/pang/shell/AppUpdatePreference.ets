// Ported from SettingsScreen.kt (checkForUpdate, availableUpdate) @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { AppUpdateSource, checkForUpdate } from '../../../core/pang/shell/appUpdate';
import { openEtaLink } from '../../../platform/EtaTextActions';
import { EtaDialogContent, MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';

@CustomDialog
struct UpdateDialog {
  controller?:CustomDialogController;
  current:string='';
  latest:string='';
  proceed:()=>void=()=>{};
  @Builder private actions(){
    MiuixDialogActions({confirmId:'update-confirm',cancelId:'update-cancel',confirmText:$r('app.string.ui_update_go_download'),
      onCancel:()=>{this.controller?.close();},onConfirm:()=>{this.controller?.close();this.proceed();}})
  }
  build(){
    EtaDialogContent({title:$r('app.string.ui_update_available_title'),
      summary:$r('app.string.ui_update_available_message',this.latest,this.current),content:()=>{this.actions();}}).margin(16)
  }
}

@Component
export struct AppUpdatePreference {
  source?:AppUpdateSource;
  report:(stage:string)=>void=()=>{};
  @State private checking:boolean=false;
  @State private feedback:ResourceStr='';
  private sequence:number=0;
  private dialog?:CustomDialogController;
  aboutToDisappear():void{this.sequence++;this.dialog?.close();}
  private async open(url:string):Promise<void>{
    try{await openEtaLink(this.getUIContext().getHostContext() as common.UIAbilityContext,url);}
    catch(_){this.report('update.open');this.feedback=$r('app.string.task49_update_open_failed');}
  }
  private async check():Promise<void>{
    if(!this.source||this.checking)return;
    const sequence=++this.sequence;
    this.checking=true;this.feedback='';
    try{
      const result=await checkForUpdate(this.source);
      if(this.sequence!==sequence)return;
      if(result.kind==='available'&&result.release){
        const release=result.release;
        this.dialog=new CustomDialogController({customStyle:true,builder:UpdateDialog({
          current:String(result.current),latest:String(release.versionCode),proceed:()=>{void this.open(release.url);}
        })});
        this.dialog.open();
      }else{
        this.feedback=result.kind==='latest'?$r('app.string.ui_update_already_latest'):$r('app.string.task49_no_harmony_package');
      }
    }catch(_){
      if(this.sequence!==sequence)return;
      this.report('update.check');this.feedback=$r('app.string.ui_update_check_failed');
    }finally{if(this.sequence===sequence)this.checking=false;}
  }
  @Builder private icon(){
    EtaPreferenceIcon({icon:$r('app.media.task49_system_update'),color:$r('app.color.task49_slate'),isEnabled:!this.checking})
  }
  build(){
    EtaArrowPreference({controlId:'settings-check-update',title:$r('app.string.ui_about_update_title'),
      summary:this.checking?$r('app.string.ui_about_update_checking'):this.feedback,
      hasLeading:true,startAction:()=>{this.icon();},isEnabled:!!this.source&&!this.checking,
      onAction:()=>{void this.check();}})
  }
}

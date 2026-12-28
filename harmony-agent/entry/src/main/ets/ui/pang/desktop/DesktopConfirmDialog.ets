// Desktop confirmations share the same native dialog above a page or settings sheet.
import { PangSpacing as S } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaDialogContent } from '../../eta/components/EtaDialogs';

@CustomDialog
export struct DesktopConfirmDialog {
  controller?:CustomDialogController;
  title:ResourceStr='';
  summary:ResourceStr='';
  action:ResourceStr='';
  prefix:string='';
  confirm:()=>void=()=>{};
  @Builder private actions(){
    Column({space:S.Sm}){
      EtaTextButton({text:this.action,controlId:this.prefix+'-confirm',destructive:true,fill:true,
        onAction:():void=>{this.controller?.close();this.confirm();}})
      EtaTextButton({text:$r('app.string.action_cancel'),controlId:this.prefix+'-cancel',fill:true,
        onAction:():void=>{this.controller?.close();}})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:this.title,summary:this.summary,content:()=>{this.actions();}}).margin(S.Lg)
  }
}

// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/imagegen/ImageGenGalleryScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaDialogContent, MiuixDialogActions } from '../../eta/components/EtaDialogs';

@CustomDialog
export struct ImageConfirmation {
  controller?:CustomDialogController;
  title:Resource=$r('app.string.action_confirm');
  summary:ResourceStr='';
  accept:Resource=$r('app.string.action_confirm');
  destructive:boolean=false;
  onAccept:()=>void=()=>{};
  @Builder private actions(){
    MiuixDialogActions({confirmText:this.accept,destructive:this.destructive,confirmId:'gallery-confirm',cancelId:'gallery-cancel',
      onCancel:():void=>{this.controller?.close();},onConfirm:():void=>{this.controller?.close();this.onAccept();}})
  }
  build(){
    EtaDialogContent({title:this.title,summary:this.summary,content:()=>{this.actions();}}).margin(16)
  }
}

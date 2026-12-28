// Ported from ui/app/ChatDeleteSelection.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeleteSelectedResult } from '../../../core/pang/data/selectedMessageDeletion';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaDialogContent, MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { EtaTextButton } from '../../eta/components/EtaControls';

@CustomDialog
export struct ChatMessageDeletionDialog {
  controller?:CustomDialogController;
  @Prop count:number=0;
  @State private result:string='';
  @State private saving:boolean=false;
  private mounted:boolean=false;
  onCancel:()=>void=()=>{};
  onSave:()=>Promise<DeleteSelectedResult>=async():Promise<DeleteSelectedResult>=>'Changed';

  aboutToAppear():void{this.mounted=true;}
  aboutToDisappear():void{this.mounted=false;}
  private summary():ResourceStr {
    if(this.result==='Changed')return $r('app.string.chat_delete_changed');
    if(this.result==='Unmapped')return $r('app.string.chat_delete_unmapped');
    if(this.result==='WriteFailed')return $r('app.string.chat_delete_write_failed');
    return $r('app.plural.chat_delete_count',this.count,this.count);
  }
  private async save():Promise<void>{
    if(!this.mounted||this.saving||this.result&&this.result!=='WriteFailed')return;
    this.saving=true;
    const result=await this.onSave();
    if(!this.mounted||result==='Saved')return;
    // Keep one panel mounted. The retry always uses the original selection.
    this.result=result;
    this.saving=false;
  }
  @Builder private body(){
    Scroll(){
      Stack(){
        // A shorter error must not move the retry action under a different
        // finger position. Let the actual font and width measure both labels.
        Text(this.result?$r('app.plural.chat_delete_count',this.count,this.count):$r('app.string.chat_delete_write_failed'))
          .width('100%').fontSize(F.Body2).textAlign(TextAlign.Center)
          .visibility(Visibility.Hidden).accessibilityLevel('no').hitTestBehavior(HitTestMode.None)
        Text(this.summary()).id('pang-selection-delete-summary').width('100%')
          .textAlign(TextAlign.Center).fontSize(F.Body2)
          .fontColor($r('app.color.miuix_on_surface_secondary'))
      }.width('100%')
    }.width('100%').constraintSize({maxHeight:S.Dp248}).scrollBar(BarState.Auto)
    if(this.result==='Changed'||this.result==='Unmapped'){
      EtaTextButton({controlId:'pang-selection-delete-close',text:$r('app.string.action_confirm'),
        fill:true,onAction:this.onCancel}).margin({top:S.Dp16})
    }else{
      MiuixDialogActions({confirmId:'pang-selection-delete-confirm',cancelId:'pang-selection-delete-cancel',
        confirmText:this.result==='WriteFailed'?$r('app.string.action_retry'):$r('app.string.action_delete'),
        destructive:true,cancelEnabled:!this.saving,confirmEnabled:!this.saving,
        onCancel:this.onCancel,onConfirm:()=>{void this.save();}}).margin({top:S.Dp16})
    }
  }
  build(){
    EtaDialogContent({title:$r('app.string.chat_delete_selected'),content:()=>{this.body();}}).margin(S.Dp24)
  }
}

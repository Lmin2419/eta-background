// Ported from ui/screens/imagegen/ImageGenGalleryScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { accessibility } from '@kit.AccessibilityKit';
import { UIContext } from '@kit.ArkUI';
import { ImageEntry, ImageStudio } from '../../../core/pang/media/imageGen';
import { PangShapes as R, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';

export function stageImageDeletion(studio:ImageStudio|undefined,item:ImageEntry,ui:UIContext):void{
  let timeout=4000;
  try{if(accessibility.isScreenReaderOpenSync())timeout=10000;}catch(_){}
  const failed=():void=>{
    try{ui.getPromptAction().showToast({message:$r('app.string.imagegen_gallery_delete_failed')});}catch(_){}
  };
  if(!studio||!item){failed();return;}
  studio.stageRemoval(item.id,timeout,failed,item.uri);
}

// The application shell owns the action, so leaving a gallery or a chat card
// doesn't dismiss the short undo window.
@Component
export struct ImageUndoToast {
  studio?:ImageStudio;
  @State private pending:string[]=[];
  private unsubscribe?:()=>void;
  aboutToAppear():void{
    const images=this.studio;
    if(images)this.unsubscribe=images.observe(()=>{
      const ids=images.undoableRemovals();
      if(ids.length||this.pending.length)this.pending=ids;
    });
  }
  aboutToDisappear():void{this.unsubscribe?.();this.unsubscribe=undefined;}
  build(){
    Column({space:6}){
      ForEach(this.pending,(id:string,index:number)=>{
        Row({space:12}){
          Text($r('app.string.imagegen_gallery_deleted')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
          EtaTextButton({text:$r('app.string.eta_undo'),controlId:'gallery-undo-'+String(index),
            onAction:()=>{this.studio?.undoRemoval(id);}})
        }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_raised')).padding({left:16,right:8,top:4,bottom:4})
      },(id:string,index:number)=>String(index)+':'+id)
    }.width('100%').constraintSize({maxWidth:420}).padding(16).visibility(this.pending.length?Visibility.Visible:Visibility.None)
  }
}

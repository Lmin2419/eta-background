// Port of LongImagePreviewSheet @ bc970716. Only the current user-selected text is rendered.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { FoundationController } from '../../../core/foundation/controller';
import { PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { LongImageBitmap,outputLongImage } from '../../../core/pang/data/longImageOutput';
import { projectSelectedLongImageText } from '../../../core/pang/data/selectedLongImageText';
import { imageOutputPort } from '../../../platform/ShareDevice';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { PangLongImageMemoryPreview,LongImagePaletteInput } from './PangLongImageMemoryPreview';

@Component
export struct ChatLongImagePreviewPage {
  @Prop conversationId:string='';
  @Prop session:number=0;
  controller:FoundationController|undefined=undefined;
  readPreviewFixturePalette:()=>LongImagePaletteInput|null=()=>null;
  private mountedId:string='';
  private mountedSession:number=0;
  private source:string='';
  private bitmap:LongImageBitmap|undefined=undefined;
  @State private ready:boolean=false;
  @State private busy:boolean=false;
  @State private status:ResourceStr='';
  aboutToAppear():void{
    this.mountedId=this.conversationId;this.mountedSession=this.session;
    this.source=this.selectionSignature();this.ready=false;this.busy=false;this.status='';
  }
  aboutToDisappear():void{this.bitmap=undefined;this.source='';}
  private selectionSignature():string{
    const selection=this.controller?.readSelectedLongImage(this.mountedId,this.mountedSession);
    const conversation=this.controller?.readSelectedLongImageConversation(this.mountedId,this.mountedSession);
    const blocks=selection?projectSelectedLongImageText(conversation??null,selection):null;
    return blocks?JSON.stringify(selection)+JSON.stringify(blocks):'';
  }
  private async output(share:boolean):Promise<void>{
    if(!this.bitmap||!this.ready||this.busy)return;
    const bitmap=this.bitmap;
    this.busy=true;this.status=share?'':$r('app.string.longimage39_gallery_saving');
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      const result=await outputLongImage(bitmap,share,()=>this.bitmap===bitmap&&!!this.source&&this.selectionSignature()===this.source,imageOutputPort(context));
      if(this.bitmap!==bitmap)return;
      if(result==='saved')this.status=$r('app.string.artifact_saved');
      else if(result==='cancelled')this.status=$r('app.string.longimage39_gallery_cancelled');
      else if(result==='stale')this.status=$r('app.string.longimage39_selection_changed');
      else if(result==='failed')this.status=share?$r('app.string.ui_misc_share_failed'):$r('app.string.longimage39_gallery_failed');
      else this.status='';
    }catch(_){
      if(this.bitmap===bitmap)this.status=share?$r('app.string.ui_misc_share_failed'):$r('app.string.longimage39_gallery_failed');
    }finally{if(this.bitmap===bitmap)this.busy=false;}
  }
  build(){
    Column({space:S.Sm}){
      Column(){
        PangLongImageMemoryPreview({
          readConversation:()=>this.controller?.readSelectedLongImageConversation(this.mountedId,this.mountedSession)??null,
          readSelection:()=>this.controller?.readSelectedLongImage(this.mountedId,this.mountedSession)??null,
          readPreviewFixturePalette:this.readPreviewFixturePalette,
          onBitmap:(bitmap:LongImageBitmap)=>{this.bitmap=bitmap;this.ready=true;},
          onClose:()=>this.controller?.closeSelectedLongImage(this.mountedId,this.mountedSession)
        })
      }.width('100%').layoutWeight(1)
      if(this.status){
        Text(this.status).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).id('pang-long-image-output-status')
      }
      Row({space:S.Sm}){
        EtaTextButton({controlId:'pang-long-image-share',text:$r('app.string.ui_misc_share'),isEnabled:this.ready&&!this.busy,
          onAction:()=>{this.output(true);}})
        EtaTextButton({controlId:'pang-long-image-save',text:$r('app.string.longimage39_gallery_action'),primary:true,isEnabled:this.ready&&!this.busy,
          onAction:()=>{this.output(false);}})
      }.width('100%').justifyContent(FlexAlign.Center).padding({bottom:S.Lg})
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_grouped_canvas'))
  }
}

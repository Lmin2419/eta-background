// Port of LongImagePreviewSheet @ bc970716. Only the current user-selected text is rendered.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { FoundationController } from '../../../core/foundation/controller';
import { PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { LongImageArticle } from '../../../core/pang/data/longImageMemoryLayout';
import { LongImageBitmap,outputLongImage } from '../../../core/pang/data/longImageOutput';
import { projectSelectedLongImageText } from '../../../core/pang/data/selectedLongImageText';
import { ReadArticlePage,GalleryReceipt,saveArticle } from '../../../core/pang/data/gallerySave49';
import { imageOutputPort,articleAlbum } from '../../../platform/ShareDevice';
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
  private article:LongImageArticle=new LongImageArticle();
  private bitmap:LongImageBitmap|undefined=undefined;
  @State private pageIndex:number=0;
  @State private total:number=1;
  @State private ready:boolean=false;
  @State private busy:boolean=false;
  @State private saving:boolean=false;
  @State private saved:boolean=false;
  @State private cancelRequested:boolean=false;
  @State private needsCheck:boolean=false;
  private readPage:ReadArticlePage|undefined=undefined;
  private disposed:boolean=false;
  private savingEpoch:number=0;
  @State private status:ResourceStr='';
  aboutToAppear():void{
    this.disposed=false;this.saving=false;this.saved=false;this.cancelRequested=false;this.needsCheck=false;
    this.mountedId=this.conversationId;this.mountedSession=this.session;
    this.pageIndex=0;this.total=1;this.source=this.selectionSignature();this.ready=false;this.busy=false;this.status='';
  }
  aboutToDisappear():void{this.disposed=true;this.savingEpoch++;this.readPage=undefined;this.article.clear();this.bitmap=undefined;this.source='';}
  private selectionSignature():string{
    const selection=this.controller?.readSelectedLongImage(this.mountedId,this.mountedSession);
    const conversation=this.controller?.readSelectedLongImageConversation(this.mountedId,this.mountedSession);
    const blocks=selection?projectSelectedLongImageText(conversation??null,selection):null;
    return blocks?JSON.stringify(selection)+JSON.stringify(blocks):'';
  }
  private turnPage(next:number):void{
    if(this.busy||next<0||next>=this.total||next===this.pageIndex)return;
    this.ready=false;this.bitmap=undefined;this.readPage=undefined;if(!this.saved&&!this.needsCheck)this.status='';this.pageIndex=next;
  }
  private receiptText(result:GalleryReceipt):ResourceStr{
    if(result.state==='saved')return $r('app.plural.longimage39_gallery_saved',result.pages,result.pages);
    if(result.state==='cancelled')return $r('app.string.longimage39_gallery_cancelled');
    if(result.state==='stale')return $r('app.string.longimage39_selection_changed');
    return $r('app.string.longimage39_gallery_failed');
  }
  private async saveAll():Promise<void>{
    if(!this.ready||!this.readPage||this.busy||this.saved||this.needsCheck)return;
    const epoch=++this.savingEpoch;
    const ui=this.getUIContext();
    const read=this.readPage;
    const context=ui.getHostContext() as common.UIAbilityContext;
    this.saving=true;this.busy=true;this.status=$r('app.string.longimage39_gallery_saving');this.cancelRequested=false;
    try{
      const result=await saveArticle(this.total,read,articleAlbum(context),
        ()=>this.readPage===read&&!!this.source&&this.selectionSignature()===this.source,
        ()=>this.cancelRequested||this.disposed||this.savingEpoch!==epoch);
      if(this.disposed||this.savingEpoch!==epoch){
        if(!result.cleanupComplete||result.state!=='cancelled'){
          ui.getPromptAction().showToast({message:result.cleanupComplete?this.receiptText(result):$r('app.string.longimage39_gallery_cleanup_incomplete')});
        }
        return;
      }
      this.needsCheck=!result.cleanupComplete;this.saved=result.state==='saved';this.status=this.receiptText(result);
    }catch(_){
      if(this.savingEpoch===epoch)this.status=$r('app.string.longimage39_gallery_failed');
    }finally{
      if(this.savingEpoch===epoch){this.busy=false;this.saving=false;}
    }
  }
  private async sharePage():Promise<void>{
    if(!this.bitmap||!this.ready||this.busy)return;
    const bitmap=this.bitmap;
    this.busy=true;
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      const result=await outputLongImage(bitmap,true,()=>this.bitmap===bitmap&&!!this.source&&this.selectionSignature()===this.source,imageOutputPort(context));
      if(this.bitmap!==bitmap)return;
      if(result==='stale')this.status=$r('app.string.longimage39_selection_changed');
      else if(result==='failed')this.status=$r('app.string.ui_misc_share_failed');
      else if(!this.saved&&!this.needsCheck)this.status='';
    }catch(_){
      if(this.bitmap===bitmap)this.status=$r('app.string.ui_misc_share_failed');
    }finally{if(this.bitmap===bitmap)this.busy=false;}
  }
  build(){
    Column({space:S.Sm}){
      Column(){
        ForEach([this.pageIndex],(page:number)=>{
          PangLongImageMemoryPreview({
            pageIndex:page,article:this.article,
            readConversation:()=>this.controller?.readSelectedLongImageConversation(this.mountedId,this.mountedSession)??null,
            readSelection:()=>this.controller?.readSelectedLongImage(this.mountedId,this.mountedSession)??null,
            readPreviewFixturePalette:this.readPreviewFixturePalette,
            onBitmap:(bitmap:LongImageBitmap,total:number,read:ReadArticlePage)=>{
              if(this.pageIndex===page&&this.source&&this.source===this.selectionSignature()){
                this.total=total;this.readPage=read;this.bitmap=bitmap;this.ready=true;
              }
            },
            onClose:()=>this.controller?.closeSelectedLongImage(this.mountedId,this.mountedSession)
          })
        },(page:number)=>String(page))
      }.width('100%').layoutWeight(1)
      if(this.total>1){
        Row({space:S.Sm}){
          EtaTextButton({controlId:'pang-long-image-previous',text:$r('app.string.longimage39_previous'),
            isEnabled:!this.busy&&this.pageIndex>0,onAction:()=>this.turnPage(this.pageIndex-1)})
          Text($r('app.string.longimage39_page',this.pageIndex+1,this.total)).fontSize(T.Footnote)
            .fontColor($r('app.color.pang_text_secondary')).id('pang-long-image-page')
          EtaTextButton({controlId:'pang-long-image-next',text:$r('app.string.longimage39_next'),
            isEnabled:!this.busy&&this.pageIndex+1<this.total,onAction:()=>this.turnPage(this.pageIndex+1)})
        }.width('100%').justifyContent(FlexAlign.Center)
      }
      if(this.status){
        Text(this.status).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).id('pang-long-image-output-status')
      }
      if(this.needsCheck){
        Text($r('app.string.longimage39_gallery_cleanup_incomplete')).id('pang-long-image-cleanup').fontColor($r('app.color.pang_danger'))
      }
      if(this.saving){
        EtaTextButton({controlId:'pang-long-image-cancel-save',text:$r('app.string.longimage39_gallery_cancel'),
          isEnabled:!this.cancelRequested,onAction:()=>{this.cancelRequested=true;}})
      }
      Row({space:S.Sm}){
        EtaTextButton({controlId:'pang-long-image-share',text:$r('app.string.ui_misc_share'),isEnabled:this.ready&&!this.busy,
          onAction:()=>{void this.sharePage();}})
        EtaTextButton({controlId:'pang-long-image-save',text:this.saving?$r('app.string.longimage39_gallery_saving'):$r('app.string.longimage39_gallery_action'),
          primary:true,isEnabled:this.ready&&!this.busy&&!this.needsCheck&&!this.saved,
          onAction:()=>{void this.saveAll();}})
      }.width('100%').justifyContent(FlexAlign.Center).padding({bottom:S.Lg})
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_grouped_canvas'))
  }
}

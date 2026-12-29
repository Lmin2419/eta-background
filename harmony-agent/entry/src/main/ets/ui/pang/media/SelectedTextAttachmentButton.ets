// Attachment entry pattern from AgentChatFileAttachments.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// The preview-only text reader is a separate choice below the three attachment actions.
import { FoundationController } from '../../../core/foundation/controller';
import { AttachmentKind } from '../../../core/pang/media/chatAttachments';
import { common } from '@kit.AbilityKit';
import { LocalTextPage } from '../../../core/pang/media/selectedTextPreview';
import { chooseSelectedText } from '../../../core/pang/media/selectedTextPicker';
import { SelectedTextDocumentPicker } from '../../../platform/pang/media/SelectedTextDocumentPicker';
import { SelectedTextDocumentViewer } from './SelectedTextDocumentViewer';
import { EtaChatDefaults as C,EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
import { hideKeyboard } from '../../../platform/EtaKeyboard';

@Component
export struct SelectedTextAttachmentButton {
  controller:FoundationController|undefined=undefined;
  @Prop canAsk:boolean=false;
  onAsk:()=>void=()=>{};
  @Prop @Watch('ownerChanged') owner:string='';
  @State private sheetVisible:boolean=false;
  @State private pending:boolean=false;
  @State private failed:boolean=false;
  @State private pages:readonly LocalTextPage[]=[];
  private mounted:boolean=false;
  private generation:number=0;
  private reading:boolean=false;
  aboutToAppear():void{this.mounted=true;}
  aboutToDisappear():void{this.mounted=false;this.reset();}
  private ownerChanged():void{this.dismiss();}
  private reset():void{this.generation++;this.pages=[];this.failed=false;this.pending=false;}
  private dismiss():void{this.reset();this.sheetVisible=false;}
  private async choose():Promise<void>{
    if(!this.mounted||!this.sheetVisible||this.reading||!this.owner)return;
    const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
    if(!context){this.failed=true;return;}
    const generation=++this.generation,owner=this.owner;
    this.reading=true;this.pending=true;this.failed=false;this.pages=[];
    try{
      const current=()=>this.mounted&&this.sheetVisible&&this.generation===generation&&this.owner===owner;
      const answer=await chooseSelectedText(new SelectedTextDocumentPicker(context),current);
      if(!current())return;
      if(answer.status==='opened'){this.pages=answer.pages;}
      else if(answer.status!=='cancelled'){this.failed=true;}
    }finally{this.reading=false;if(this.mounted){this.pending=false;}}
  }
  @Builder private pick(kind:AttachmentKind,label:Resource,icon:Resource) {
    Button({type:ButtonType.Normal}){
      Row({space:S.Dp12}){
        Image(icon).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface'))
        Text(label).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
      }.width('100%').padding(S.Dp12)
    }.id('pang-attachment-pick-'+kind).width('100%').accessibilityText(label)
      .constraintSize({minHeight:S.Dp48}).enabled(!this.pending&&!!this.controller&&!!this.owner).backgroundColor($r('app.color.eta_transparent')).onClick(()=>{
      this.dismiss();void this.controller?.pickAttachment(kind);
    })
  }
  @Builder private content(){
    Column(){
      if(this.pages.length){
        SelectedTextDocumentViewer({pages:this.pages,onClose:()=>this.dismiss()})
      }else{
        Row(){
          Blank().width(S.Dp48)
          Text($r('app.string.attachment_add')).fontSize(F.Body1).fontWeight(FontWeight.Medium)
            .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).layoutWeight(1)
          Button({type:ButtonType.Circle}){
            Image($r('app.media.pang_symbol_close')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
          }.id('pang-attachment-preview-close').width(S.Dp48).height(S.Dp48).padding(0)
            .backgroundColor($r('app.color.pang_control_fill')).accessibilityText($r('app.string.action_close'))
            .onClick(()=>this.dismiss())
        }.width('100%')
        Scroll(){
          Column(){
            if(this.canAsk){
              Button($r('app.string.ask_pang')).id('ask-draft').width('100%').constraintSize({minHeight:S.Dp48})
                .fontSize(F.Body1).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
                .onClick(()=>{this.dismiss();this.onAsk();})
            }
            this.pick('image',$r('app.string.attachment_image'),$r('app.media.pang_symbol_image'))
            this.pick('camera',$r('app.string.attachment_camera'),$r('app.media.ic_rounded_photo_camera'))
            this.pick('file',$r('app.string.attachment_file'),$r('app.media.pang_symbol_description'))
            Divider().margin({top:S.Dp8,bottom:S.Dp12})
            Row(){
              Button({type:ButtonType.Normal}){
                Column({space:S.Dp8}){
                  Image($r('app.media.pang_symbol_description')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface'))
                  Text($r('app.string.doc_source')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
                }.padding(S.Dp12)
              }.id('pang-attachment-preview-file').accessibilityText($r('app.string.doc_source'))
                .enabled(!this.pending&&!!this.owner).backgroundColor($r('app.color.miuix_surface_container_high')).onClick(()=>{void this.choose();})
            }.width('100%').justifyContent(FlexAlign.Start)
            Text($r('app.string.pang_attachment_preview_limit')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
            if(this.pending){LoadingProgress().width(S.Dp24).height(S.Dp24)}
            if(this.failed){Text($r('app.string.doc_unavailable')).fontSize(F.Body1).fontColor($r('app.color.miuix_error'))}
          }.width('100%')
        }.width('100%').layoutWeight(1).align(Alignment.Top)
      }
    }.width('100%').height('100%').padding(this.pages.length?S.Dp0:S.Dp16)
  }
  build(){
    Button({type:ButtonType.Normal}){
      Image($r('app.media.pang_symbol_add')).width(C.ActionIconSize).height(C.ActionIconSize).fillColor($r('app.color.miuix_on_surface_variant_actions'))
    }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-attachment-preview-add').accessibilityText($r('app.string.ui_add_attachment_dba9e8'))
      .enabled(!!this.owner&&!this.reading).onClick(()=>{hideKeyboard(this.getUIContext());this.reset();this.sheetVisible=true;})
      .bindSheet($$this.sheetVisible,this.content,{height:'78%',showClose:false,backgroundColor:$r('app.color.miuix_surface'),onDisappear:()=>this.reset()})
  }
}

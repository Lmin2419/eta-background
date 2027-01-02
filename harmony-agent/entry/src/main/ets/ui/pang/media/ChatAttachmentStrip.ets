// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatInputBar.kt,
// AgentChatFileAttachments.kt and agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatImagePixels } from './ChatImagePixels';
import { settingText } from '../shell/SettingText';
import { ChatImageViewer } from './ChatImageViewer';
import { DocumentIssue } from '../../../core/pang/media/documentIssue';
import { DocumentZoomImage } from './DocumentZoomImage';
import { AttachmentTable } from './AttachmentTable';
import { PreviewRow, tableRows, tablePreviewQuery, followingTableAddress } from '../../../core/pang/media/tablePreview';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { FoundationController } from '../../../core/foundation/controller';
import { attachmentExt, attachmentLabel, isChatImage, validAttachment } from '../../../core/pang/media/attachmentKeys';
import { fileSizeLabel,isFolderReference } from '../../../core/pang/media/chatPaths';
import { CitationPreview } from '../../../core/pang/media/documentCitation';
import { AttachmentPage, AttachmentUnavailableError } from '../../../core/pang/media/chatAttachments';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

import { DocumentReceipt, DocumentReceipts } from '../../../core/pang/chat/attachmentReceipt';
import { PangTypography as T } from '../../../core/eta/pangTokens';

const receipts=new DocumentReceipts();

@Component
struct AttachmentReceipt {
  controller?:FoundationController;
  @Prop fileKey:string='';
  @Prop draft:boolean=false;
  @State private detail:DocumentReceipt={status:'reading'};
  private generation:number=0;
  aboutToAppear():void{
    const reader=this.controller,key=this.fileKey,generation=++this.generation;
    if(!reader||!validAttachment(key)){this.detail={status:'unavailable'};return;}
    if(isFolderReference(key))return;
    void receipts.inspect(reader,key,()=>this.generation===generation&&this.fileKey===key,
      (value:DocumentReceipt)=>{this.detail=value;});
  }
  aboutToDisappear():void{this.generation++;}
  private folder():boolean{return validAttachment(this.fileKey)&&isFolderReference(this.fileKey);}
  private failed():boolean{return this.detail.status==='invalid'||this.detail.status==='unavailable';}
  private label():Resource{
    if(this.detail.status==='unavailable')return $r('app.string.doc_unavailable');
    if(this.detail.status==='invalid')return $r('app.string.doc_invalid');
    if(this.detail.status==='opaque')return $r('app.string.doc_attached');
    if(this.detail.status==='ready')return $r('app.string.doc_ready');
    if(this.detail.bytes)return $r('app.string.doc_bytes',fileSizeLabel(this.detail.bytes));
    return $r('app.string.doc_reading');
  }
  private quantity():Resource{
    const n=this.detail.count??0;
    if(this.detail.unit==='pages')return $r('app.plural.doc_pages',n,n);
    if(this.detail.unit==='paragraphs')return $r('app.plural.doc_paragraphs',n,n);
    return $r('app.plural.doc_lines',n,n);
  }
  build(){
    Row({space:S.Dp8}){
      if(this.folder()){
        Image($r('app.media.ic_rounded_folder_open')).width(S.Dp20).height(S.Dp20)
          .fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
      }else{
        Text(validAttachment(this.fileKey)?attachmentExt(this.fileKey).toUpperCase():'')
          .fontSize(T.Caption).lineHeight(T.CaptionLineHeight).maxLines(1)
          .fontColor(this.failed()?$r('app.color.pang_danger'):$r('app.color.pang_attention'))
      }
      Column(){
        Text(attachmentLabel(this.fileKey)+(this.folder()?'/':''))
          .fontSize(T.Subhead).lineHeight(T.SubheadLineHeight).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis}).ellipsisMode(EllipsisMode.CENTER)
          .fontColor($r('app.color.pang_text_primary'))
        if(!this.folder()){
          Row(){
            if(this.detail.unit){
              Text(this.quantity()).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight)
                .maxLines(1).fontColor($r('app.color.pang_text_secondary'))
              Text(' · ').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
            }
            Text(this.label()).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight)
              .fontColor(this.failed()?$r('app.color.pang_danger'):$r('app.color.pang_text_secondary'))
              .maxLines(this.failed()?4:1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
          }
        }
      }.alignItems(HorizontalAlign.Start).flexShrink(1)
    }.constraintSize({minHeight:56,maxWidth:276})
      .padding({left:12,right:this.draft?58:12,top:6,bottom:6})
      .borderRadius(S.Dp12).backgroundColor($r('app.color.pang_control_fill'))
  }
}

interface Cursor {offset:number;page:number;sheet?:string;range?:string;}
@Component
export struct ChatAttachmentStrip {
  controller:FoundationController|undefined=undefined;
  @Prop @Watch('refsChanged') refs:string[]=[];
  @Prop draft:boolean=false;
  citation:CitationPreview|undefined=undefined;
  onDismiss:()=>void=()=>{};
  @State private visibleSheet:boolean=false;
  @State private selected:string='';
  @State private loading:boolean=false;
  @State private problem:Resource|null=null;
  @State private page:AttachmentPage={text:''};
  @State private offsets:Cursor[]=[];
  @State private rangeText:string='';
  @State private grid:PreviewRow[]=[];
  private generation:number=0;
  private readonly documentScroll:Scroller=new Scroller();
  aboutToDisappear():void{this.close();}
  private refsChanged():void{if(this.selected&&!this.refs.includes(this.selected))this.close();}
  private close():void{this.generation++;this.visibleSheet=false;this.selected='';this.page={text:''};this.offsets=[];this.grid=[];this.rangeText='';}
  private previewProblem(reason:string):Resource{
    if(reason==='unavailable')return $r('app.string.doc_unavailable');
    if(reason==='encrypted')return $r('app.string.doc_encrypted');
    if(reason==='large')return $r('app.string.doc_large');
    if(reason==='unsafe')return $r('app.string.doc_unsafe');
    if(reason==='range')return $r('app.string.doc_range');
    return $r('app.string.doc_invalid');
  }
  private async readPage(key:string,offsets:Cursor[]):Promise<void>{
    const generation=++this.generation;
    // A failed next photo must never inherit the previous image or its save action.
    if(isChatImage(key)){this.page={text:''};this.offsets=[];}
    this.selected=key;this.visibleSheet=true;this.loading=true;this.problem=null;
    try{
      const current=offsets[offsets.length-1];
      const table=['csv','tsv','xlsx'].includes(attachmentExt(key));
      const page=await this.controller?.previewAttachment(key,current.offset,table?
        tablePreviewQuery({page:current.page,sheet:current.sheet,range:current.range}):
        {page:current.page,sheet:current.sheet,range:current.range},()=>generation===this.generation);
      if(!page)throw new AttachmentUnavailableError();
      if(generation===this.generation){
        if(this.offsets.length&&!this.page.opaque&&!this.page.image&&!this.problem)this.documentScroll.scrollEdge(Edge.Top);
        this.grid=page.unit==='Row'?tableRows(page,current.range):[];
        this.page=page;this.offsets=offsets;this.rangeText=current.range||'';}
    }catch(error){
      if(generation===this.generation){
        const reason=error instanceof AttachmentUnavailableError?'unavailable':error instanceof DocumentIssue?
          error.reason:this.offsets.length?'range':'invalid';
        this.controller?.log('storage','attachment.preview',reason);
        this.problem=this.previewProblem(reason);
      }
    }
    finally{if(generation===this.generation)this.loading=false;}
  }
  // Page controls must not jump as we turn the last (shorter) page. An
  // image or a multi-page document needs the available reading viewport.
  private readingPages():boolean{
    return isChatImage(this.selected)||!!this.page.image||this.page.unit==='Row'||this.offsets.length>1||this.canAdvance();
  }
  private sheetSize():SheetSize{
    return this.readingPages()?SheetSize.LARGE:SheetSize.FIT_CONTENT;
  }
  private canAdvance():boolean{
    return this.page.next!==undefined||(this.page.through||0)<(this.page.count||0);
  }
  private advance():void{
    const current=this.offsets[this.offsets.length-1];
    if(!current||!this.canAdvance())return;
    if(this.page.next!==undefined){
      void this.readPage(this.selected,this.offsets.concat({offset:this.page.next,page:current.page,sheet:current.sheet,range:current.range}));
    }else if(this.page.unit==='Row'){
      const range=followingTableAddress(current.range,this.page.through||0);
      void this.readPage(this.selected,this.offsets.concat({offset:0,page:1,sheet:this.page.sheet,range:range}));
    }else{
      void this.readPage(this.selected,this.offsets.concat({offset:0,page:(this.page.through||0)+1,sheet:this.page.sheet}));
    }
  }
  private pagePosition():Resource{
    const page=this.page.page||1,total=this.page.count||0;
    if(this.page.unit==='Paragraph')return $r('app.string.doc_paragraph_number',page,total);
    if(this.page.unit==='Row'||this.page.unit==='Line')return $r('app.string.doc_line_number',page,total);
    return $r('app.string.doc_page_number',page,total);
  }
  @Builder private tableControls(){
    if(this.page.sheet&&(this.page.outline?.length||0)>1){
      Scroll(){
        Row({space:S.Dp8}){
          ForEach(this.page.outline||[],(name:string,index:number)=>{
            EtaTextButton({text:name,controlId:'attachment-sheet-'+index,primary:this.page.sheet===name,
              small:true,isEnabled:!this.loading,onAction:()=>{void this.readPage(this.selected,[{offset:0,page:1,sheet:name}]);}})
          })
        }.padding({left:S.Dp12,right:S.Dp12})
      }.id('attachment-table-sheets').scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).width('100%')
    }
    Row({space:S.Dp8}){
      TextInput({text:this.rangeText,placeholder:'A1:T8'}).maxLength(30).layoutWeight(1).id('attachment-range-input').accessibilityText($r('app.string.pang_attachment_range'))
        .onChange((value:string)=>{this.rangeText=value;})
      EtaTextButton({text:$r('app.string.action_confirm'),controlId:'attachment-range-apply',primary:true,onAction:()=>{
        const range=this.rangeText.trim();
        void this.readPage(this.selected,this.offsets.concat({offset:0,page:1,sheet:this.page.sheet,range:range||undefined}));
      }})
    }.width('100%')
    if(this.page.merged?.length){
      Text((this.page.merged||[]).join(' · ')).fontSize(F.Footnote1).maxLines(2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
    }
  }
  private removeLabel(key:string):string{
    return settingText(this.getUIContext(),'ui_remove_file_reference_04bbfc')+' '+attachmentLabel(key);
  }
  private imageRemovalLabel(key:string):string{
    try{
      return this.getUIContext().getHostContext()!.resourceManager.getStringSync($r('app.string.ui_remove_image_089db3').id)+' '+attachmentLabel(key);
    }catch(_){return attachmentLabel(key);}
  }
  @Builder private imagePage(source:string){
    DocumentZoomImage({source:source,pageNumber:this.page.page||1,label:attachmentLabel(this.selected),
      onInvalid:(failed:string)=>{
        if(this.visibleSheet&&!this.loading&&this.page.image===failed){
          this.controller?.log('ui','attachment.preview.image');
          this.offsets=[];this.problem=$r('app.string.doc_invalid');
        }
      }}).width('100%').layoutWeight(1)
  }
  @Builder private positionLabel(){
    Text(this.pagePosition()).id('attachment-page-position').fontSize(F.Footnote1)
      .fontColor($r('app.color.miuix_on_surface_variant_summary')).textAlign(TextAlign.Center).layoutWeight(1)
  }
  private photos():string[]{return this.refs.filter((ref:string)=>isChatImage(ref));}
  @Builder private preview(){
    if(isChatImage(this.selected)){
      ChatImageViewer({onSaveFailed:()=>this.controller?.log('storage','image.gallery.save'),
        sourceIssue:this.problem??'',source:this.page.image||'',label:attachmentLabel(this.selected),pending:this.loading,
        count:this.photos().length,index:this.photos().indexOf(this.selected),onDismiss:()=>this.close(),
        onPage:(index:number)=>{const key=this.photos()[index];if(key)void this.readPage(key,[{offset:0,page:1}]);},
        onRetry:()=>{void this.readPage(this.selected,[{offset:0,page:1}]);}})
    }else{this.documentPreview()}
  }
  @Builder private documentPreview(){
    Column({space:S.Dp12}){
      Row(){
        Text(attachmentLabel(this.selected)).fontSize(F.Headline1).fontWeight(FontWeight.Medium).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis}).ellipsisMode(EllipsisMode.CENTER).layoutWeight(1)
          .fontColor($r('app.color.miuix_on_surface'))
        EtaTextButton({text:$r('app.string.action_close'),controlId:'pang-attachment-close',onAction:()=>this.close()})
      }.width('100%')
      if(this.loading&&!this.offsets.length){LoadingProgress().width(S.Dp48).height(S.Dp48).accessibilityText($r('app.string.doc_reading'))}
      else if(this.problem){
        Text(this.problem).fontColor($r('app.color.miuix_error'))
        if(this.offsets.length){EtaTextButton({text:$r('app.string.doc_previous'),onAction:()=>{this.problem=null;}})}
      }
      else if(this.page.image){
        this.imagePage(this.page.image)
        if(this.page.unit==='Page'){
          Row({space:S.Dp4}){
            EtaTextButton({text:$r('app.string.doc_previous'),isEnabled:!this.loading&&(this.page.page||1)>1,
              onAction:()=>{void this.readPage(this.selected,[{offset:0,page:(this.page.page||1)-1}]);}})
            this.positionLabel()
            EtaTextButton({text:$r('app.string.doc_next'),controlId:'attachment-pdf-next',
              isEnabled:!this.loading&&(this.page.page||1)<(this.page.count||0),onAction:()=>{void this.readPage(this.selected,[{offset:0,page:(this.page.page||1)+1}]);}})
          }.width('100%')
        }
      }else if(this.page.opaque){
        Text(['doc','xls','ppt'].includes(attachmentExt(this.selected))?$r('app.string.doc_legacy'):$r('app.string.doc_attached')).fontColor($r('app.color.miuix_on_surface'))
        Text(String(this.page.bytes||0)+' B').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }else{
        if(this.page.unit==='Row'){this.tableControls()}
        Scroll(this.documentScroll){
          Column(){
            if(this.page.unit==='Row'){
              AttachmentTable({rows:this.grid})
              Text($r('app.string.doc_source')).width('100%').fontSize(F.Footnote1)
                .fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({bottom:S.Dp4})
            }
            Text(this.page.text).id('pang-attachment-page').width('100%').fontSize(F.Body1)
              .fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)
          }.width('100%')
        }.align(Alignment.TopStart).width('100%').layoutWeight(this.readingPages()?1:0).flexShrink(1)
        Row({space:S.Dp4}){
          EtaTextButton({text:$r('app.string.doc_previous'),controlId:'attachment-previous',isEnabled:!this.loading&&this.offsets.length>1,
            onAction:()=>{void this.readPage(this.selected,this.offsets.slice(0,-1));}})
          if(this.page.count){this.positionLabel()}else{Blank()}
          EtaTextButton({text:$r('app.string.doc_next'),controlId:'attachment-advance',isEnabled:!this.loading&&this.canAdvance(),onAction:()=>this.advance()})
        }.width('100%')
      }
    }.width('100%').height(this.readingPages()?'100%':'auto').padding(S.Dp16)
  }
  build(){
    if(this.citation){
      // Keep the same sheet owner and pager as a manual attachment tap.
      Row(){}.width('100%').height(1).onAppear(()=>{
        const target=this.citation;
        if(target&&!this.visibleSheet)void this.readPage(target.key,[{offset:0,page:target.query.page??1,
          sheet:target.query.sheet,range:target.query.range}]);
      }).bindSheet($$this.visibleSheet,this.preview,{height:this.sheetSize(),showClose:false,backgroundColor:$r('app.color.miuix_surface'),
        onDisappear:()=>{this.close();this.onDismiss();}})
    }else{
    Scroll(){
      Row({space:S.Dp8}){
        ForEach(this.refs,(key:string)=>{
          Stack({alignContent:isChatImage(key)?Alignment.TopEnd:Alignment.End}){
            if(isChatImage(key)){
              // Reserve a separate tap target. A 48vp overlay would remove a 64vp image on a centre tap.
              // Group the named image with its action. The button remains accessible after pixel release.
              Button({type:ButtonType.Normal}){
                ChatImagePixels({source:this.controller?.attachmentThumbnail(key)||'',label:attachmentLabel(key)})
                  .width('100%').height('100%')
              }.width(S.Dp64).height(S.Dp64).padding(0).borderRadius(S.Dp12).clip(true)
                .backgroundColor(Color.Transparent)
                .accessibilityGroup(true).accessibilityText(attachmentLabel(key))
                .accessibilityDescription($r('app.string.chat_view_image'))
                .margin({right:this.draft?S.Dp48:S.Dp0})
                .onClick(()=>{void this.readPage(key,[{offset:0,page:1}]);})
            }else{
              AttachmentReceipt({controller:this.controller,fileKey:key,draft:this.draft})
                .accessibilityGroup(true).accessibilityText(attachmentLabel(key))
                .onClick(()=>{void this.readPage(key,[{offset:0,page:1}]);})
            }
            if(this.draft){
              Button({type:ButtonType.Circle}){
                Image($r('app.media.pang_symbol_close')).width(S.Dp24).height(S.Dp24).padding(S.Dp4)
                  .fillColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_surface')).borderRadius(S.Dp12)
              }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor(Color.Transparent).accessibilityText($r('app.string.action_remove')).accessibilityDescription(isChatImage(key)?this.imageRemovalLabel(key):this.removeLabel(key)).onClick(()=>{void this.controller?.removeAttachment(key);})
            }
          }
        },(key:string)=>key)
      }.padding(S.Dp6)
    }.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).width('100%').align(this.draft?Alignment.Start:Alignment.End)
    .bindSheet($$this.visibleSheet,this.preview,{height:this.sheetSize(),showClose:false,backgroundColor:$r('app.color.miuix_surface'),onDisappear:()=>this.close()})
    }
  }
}

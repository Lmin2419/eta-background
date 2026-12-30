// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatInputBar.kt,
// AgentChatFileAttachments.kt and agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { settingText } from '../shell/SettingText';
import { ChatImageViewer } from './ChatImageViewer';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { FoundationController } from '../../../core/foundation/controller';
import { attachmentExt, attachmentLabel, isChatImage } from '../../../core/pang/media/attachmentKeys';
import { fileSizeLabel,isFolderReference } from '../../../core/pang/media/chatPaths';
import { CitationPreview } from '../../../core/pang/media/documentCitation';
import { AttachmentPage, AttachmentUnavailableError } from '../../../core/pang/media/chatAttachments';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
struct AttachmentReceipt {
  controller?:FoundationController;
  @Prop fileKey:string='';
  @State private bytes:number=0;
  @State private ready:boolean=false;
  @State private failed:boolean=false;
  @State private opaque:boolean=false;
  private mounted:boolean=false;
  aboutToAppear():void{this.mounted=true;void this.inspect();}
  aboutToDisappear():void{this.mounted=false;}
  private async inspect():Promise<void>{
    const owner=this.controller;
    if(!owner)return;
    const size=await owner.attachmentBytes(this.fileKey);
    if(!this.mounted)return;
    this.bytes=size;
    try{
      const first=await owner.previewAttachment(this.fileKey);
      if(!this.mounted)return;
      this.opaque=!!first.opaque;
      this.ready=true;
    }catch(_){if(this.mounted)this.failed=true;}
  }
  private label():Resource{
    if(this.failed)return $r('app.string.doc_unavailable');
    if(this.opaque)return $r('app.string.doc_attached');
    if(this.ready)return $r('app.string.doc_ready');
    if(this.bytes>0)return $r('app.string.doc_bytes',fileSizeLabel(this.bytes));
    return $r('app.string.doc_reading');
  }
  build(){
    Text(this.label()).fontSize(F.Footnote1).fontColor(this.failed?$r('app.color.pang_danger'):$r('app.color.pang_text_secondary'))
      .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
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
  @State private sheetMenu:boolean=false;
  private generation:number=0;
  private readonly documentScroll:Scroller=new Scroller();
  aboutToDisappear():void{this.close();}
  private refsChanged():void{if(this.selected&&!this.refs.includes(this.selected))this.close();}
  private close():void{this.generation++;this.visibleSheet=false;this.selected='';this.page={text:''};this.offsets=[];this.rangeText='';this.sheetMenu=false;}
  private async readPage(key:string,offsets:Cursor[]):Promise<void>{
    const generation=++this.generation;
    this.selected=key;this.visibleSheet=true;this.loading=true;this.problem=null;
    try{
      const current=offsets[offsets.length-1];
      const page=await this.controller?.previewAttachment(key,current.offset,{page:current.page,sheet:current.sheet,range:current.range});
      if(!page)throw new AttachmentUnavailableError();
      if(generation===this.generation){
        if(this.offsets.length&&!this.page.opaque&&!this.page.image&&!this.problem)this.documentScroll.scrollEdge(Edge.Top);
        this.page=page;this.offsets=offsets;this.rangeText=current.range||'';}
    }catch(error){
      if(generation===this.generation){
        this.controller?.log('storage','attachment.preview',error instanceof AttachmentUnavailableError?'unavailable':
          this.offsets.length?'range':'invalid');
        this.problem=error instanceof AttachmentUnavailableError?$r('app.string.doc_unavailable'):
          this.offsets.length?$r('app.string.doc_range'):$r('app.string.doc_invalid');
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
  @Builder private sheets(){
    Menu(){
      ForEach(this.page.outline||[],(name:string)=>{
        MenuItem({content:name}).onClick(()=>{this.sheetMenu=false;void this.readPage(this.selected,[{offset:0,page:1,sheet:name}]);})
      },(name:string)=>name)
    }
  }
  @Builder private tableControls(){
    Row({space:S.Dp8}){
      if(this.page.sheet){
        Button(this.page.sheet).constraintSize({maxWidth:'38%',minHeight:S.Dp48})
          .fontSize(F.Button).fontColor($r('app.color.miuix_on_secondary_variant')).backgroundColor($r('app.color.miuix_secondary_variant')).onClick(()=>{this.sheetMenu=true;})
          .bindMenu(this.sheetMenu,this.sheets,{onDisappear:()=>{this.sheetMenu=false;}})
      }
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
    Image(source).id('pang-attachment-image').width('100%').layoutWeight(1).objectFit(ImageFit.Contain)
      .accessibilityText(attachmentLabel(this.selected)).onError(()=>{
        if(this.visibleSheet&&!this.loading&&this.page.image===source){
          this.controller?.log('ui','attachment.preview.image');
          this.offsets=[];this.problem=$r('app.string.doc_invalid');
        }
      })
  }
  @Builder private positionLabel(){
    Text(this.pagePosition()).id('attachment-page-position').fontSize(F.Footnote1)
      .fontColor($r('app.color.miuix_on_surface_variant_summary')).textAlign(TextAlign.Center).layoutWeight(1)
  }
  private photos():string[]{return this.refs.filter((ref:string)=>isChatImage(ref));}
  @Builder private preview(){
    if(isChatImage(this.selected)){
      ChatImageViewer({onSaveFailed:()=>this.controller?.log('storage','image.gallery.save'),
            source:this.page.image||'',label:attachmentLabel(this.selected),pending:this.loading,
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
          Text(this.page.text).id('pang-attachment-page').width('100%').fontSize(F.Body1)
            .fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)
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
          Stack({alignContent:Alignment.TopEnd}){
            if(isChatImage(key)){
              // Reserve a separate tap target. A 48vp overlay would remove a 64vp image on a centre tap.
              Image(this.controller?.attachmentThumbnail(key)||'').width(S.Dp64).height(S.Dp64).borderRadius(S.Dp12).objectFit(ImageFit.Cover)
                .margin({right:this.draft?S.Dp48:S.Dp0})
                .accessibilityText(attachmentLabel(key)).accessibilityDescription($r('app.string.chat_view_image')).onClick(()=>{void this.readPage(key,[{offset:0,page:1}]);})
            }else{
              Row({space:S.Dp6}){
                Image(isFolderReference(key)?$r('app.media.ic_rounded_folder_open'):$r('app.media.pang_symbol_description'))
                  .width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_primary'))
                Column({space:2}){
                  Text(attachmentLabel(key)+(isFolderReference(key)?'/':'')).fontSize(F.Body2).maxLines(1)
                    .textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.miuix_on_surface'))
                  if(this.draft){AttachmentReceipt({controller:this.controller,fileKey:key})}
                }.alignItems(HorizontalAlign.Start).constraintSize({maxWidth:S.Dp120})
              }.accessibilityGroup(true).accessibilityText(attachmentLabel(key))
                .padding({left:S.Dp12,right:this.draft?S.Dp48:S.Dp12}).constraintSize({minHeight:S.Dp64}).borderRadius(S.Dp12).backgroundColor($r('app.color.miuix_surface_container_high')).onClick(()=>{void this.readPage(key,[{offset:0,page:1}]);})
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

// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownContent.kt,
// MarkdownStyle.kt and SmoothTextReveal.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { conversationSize } from '../../pang/chat/ConversationSize';
import { common } from '@kit.AbilityKit';
import { MarkdownText as MarkdownValue, plainText } from '../../../core/eta/markdown/markdownModel';
import { CitationSource,sourceDisplayHost } from '../../../core/pang/chat/messageSources';
import { CitationSpan,currentCitation,inlineCitationSpans } from '../../../core/pang/chat/messageCitation';
import { openSourceUrl } from '../../pang/chat/MessageSourcesSheet';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { formulaSelection,inlineFormulaSpans } from '../../../core/pang/chat/inlineFormula';
import { InlineMathSourceRange } from '../../../core/eta/markdown/markdownModel';
import { RenderSpan } from '../../../core/eta/markdown/markdownRendering';
import { SmoothTextRevealCoordinator, SmoothTextRevealState, RevealNode } from '../../../core/eta/markdown/smoothTextReveal';
import { EtaMarkdownFonts as F, EtaMarkdownDefaults as M, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { EtaFontFamilies } from '../../../platform/EtaFonts';
import { openEtaLink,copyEtaText } from '../../../platform/EtaTextActions';
import { AssistantLinkHost,assistantTarget } from '../../../core/pang/shell/assistantLinks53';
import { CitationHost,parseDocumentCitation } from '../../../core/pang/media/documentCitation';
import { visibleMarkdownWebLink,currentMarkdownWebLink } from '../../../core/pang/chat/markdownWebLink';
import { MarkdownWebLinkDialog, MarkdownWebLinkFailureDialog } from './MarkdownWebLinkDialog';
class MarkdownRevealNode implements RevealNode {
  private notify:()=>void;
  constructor(notify:()=>void){this.notify=notify;}
  onRevealDataChanged():void {this.notify();}
}
@Component
export struct MarkdownTextView {
  @Consume('pangAccentInk') private accentInk:string='';
  @Prop @Watch('refresh') value:MarkdownValue=plainText('');
  @Prop fontSizeValue:number=F.Fp16;
  @Prop lineHeightValue:number=M.ANSWER_LINE_HEIGHT_SP;
  @Prop muted:boolean=false;
  @Prop code:boolean=false;
  @Prop bold:boolean=false;
  @Prop textAlignment:TextAlign=TextAlign.Start;
  // The table owner knows the exact available cell width. Other content
  // remains intrinsically measured (in particular horizontally scrolling code).
  @Prop fillTableCell:boolean=false;
  blockKey:number=0;
  reveal:SmoothTextRevealCoordinator|undefined=undefined;
  // Only the isolated own-app Previewer provides an inert witness, never production.
  testOnlyOpenConfirmedLink:((destination:string)=>void)|undefined=undefined;
  private linkDialog:CustomDialogController|undefined=undefined;
  private linkGeneration:number=0;
  private onScreen:boolean=false;
  @Prop @Watch('refresh') mathSources:InlineMathSourceRange[]=[];
  @Consume('pangAnswerSources') @Watch('refresh') private sources:CitationSource[]=[];
  @State private spans:CitationSpan[]=[];
  @State private sourceTitle:string='';
  @State private sourceDomain:string='';
  @State private sourceMenu:boolean=false;
  @State private sourceOffset:number=0;
  private selectedSource:CitationSpan|undefined=undefined;
  private selectionStart:number=-1;
  private selectionEnd:number=-1;
  private node:MarkdownRevealNode=new MarkdownRevealNode(()=>this.paint());
  private revealState:SmoothTextRevealState|undefined=undefined;
  aboutToAppear():void {this.onScreen=true;if(this.reveal){this.revealState=new SmoothTextRevealState(this.blockKey,this.reveal);this.revealState.attach(this.node);}this.refresh();}
  aboutToDisappear():void {this.onScreen=false;this.dismissLink(this.linkGeneration);this.revealState?.detach(this.node);}
  private refresh():void {
    this.revealState?.onTextLayout(this.value.text,{identity:String(this.blockKey)});
    this.paint();
  }
  private paint():void {
    const draw=this.revealState?.drawSnapshot();
    const count=draw?draw.boundaries[Math.min(Math.floor(draw.progress),draw.boundaries.length-1)]:this.value.text.length;
    const spans=inlineFormulaSpans(this.value,count,this.mathSources);
    this.spans=this.code?spans:inlineCitationSpans(spans,this.sources);
    if(this.selectedSource&&!currentCitation(this.selectedSource,this.spans,this.sources))this.sourceMenu=false;
  }
  private dismissLink(generation:number,close:boolean=true):void{
    if(generation!==this.linkGeneration)return;
    this.linkGeneration++;
    const dialog=this.linkDialog;this.linkDialog=undefined;
    if(close)dialog?.close();
  }
  @Consume('assistantLinks53') private assistantLinks:AssistantLinkHost={active:():boolean=>false,open:(_url:string):void=>{}};
  private destination(span:RenderSpan):string|null{
    if(!this.assistantLinks.active())return visibleMarkdownWebLink(span);
    return span.visible&&!span.code?assistantTarget(span.url)?.uri||null:null;
  }
  private currentLink(destination:string):boolean{
    if(!this.assistantLinks.active())return currentMarkdownWebLink(destination,this.spans);
    return this.spans.some((span:RenderSpan)=>this.destination(span)===destination);
  }
  private confirmLink(generation:number,destination:string):void{
    if(!this.onScreen||generation!==this.linkGeneration||!this.linkDialog)return;
    // A stale/replaced/hidden link cannot be opened from an already displayed dialog.
    const stillCurrent=this.currentLink(destination);
    this.dismissLink(generation);
    if(!stillCurrent)return;
    if(this.assistantLinks.active()){this.assistantLinks.open(destination);return;}
    const witness=this.testOnlyOpenConfirmedLink;
    if(witness){witness(destination);return;}
    void this.openSystemLink(destination,this.linkGeneration);
  }
  private async openSystemLink(destination:string,generation:number):Promise<void>{
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      await openEtaLink(context,destination);
    }catch(_){
      if(!this.onScreen||this.linkGeneration!==generation||this.linkDialog)return;
      this.linkDialog=new CustomDialogController({builder:MarkdownWebLinkFailureDialog({
        onClose:()=>this.dismissLink(generation)}),
        customStyle:true,cancel:()=>this.dismissLink(generation,false)});
      this.linkDialog.open();
    }
  }
  // Plain answer text uses the row menu and its selectable turn sheet.
  // Preserve native span selection where it provides additional controls
  // or restores the source of rendered math on copy.
  @Consume('pangReplyMenu') private replyMenu:boolean=false;
  private copyMode():CopyOptions {
    if(!this.replyMenu||this.code||this.fillTableCell||this.mathSources.length||
      this.spans.some(span=>span.code||this.isLink(span)))return CopyOptions.LocalDevice;
    return CopyOptions.None;
  }
  @Consume('pangCitationHost') private citations:CitationHost={open:(_link:string):void=>{}};
  private spanColor(span:RenderSpan):ResourceColor{
    if(!span.visible)return $r('app.color.eta_transparent');
    if(this.accentInk&&this.isLink(span))return this.accentInk;
    return this.isLink(span)?$r('app.color.pang_accent'):
      this.muted?$r('app.color.miuix_on_surface_variant_summary'):$r('app.color.miuix_on_surface');
  }
  private isLink(span:RenderSpan):boolean{
    return !!this.destination(span)||span.visible&&!span.code&&!!parseDocumentCitation(span.url);
  }
  private link(span:RenderSpan):void{
    if(span.visible&&!span.code&&parseDocumentCitation(span.url)){
      if(this.onScreen&&!this.linkDialog&&this.spans.some(s=>s.visible&&!s.code&&s.url===span.url))this.citations.open(span.url);
      return;
    }
    const destination=this.destination(span);
    if(!this.onScreen||this.linkDialog||!destination||!this.currentLink(destination))return;
    const generation=++this.linkGeneration;
    this.linkDialog=new CustomDialogController({builder:MarkdownWebLinkDialog({destination,
      externalApp:this.assistantLinks.active()&&!/^https?:/i.test(destination),
      onCancel:()=>this.dismissLink(generation),onConfirm:()=>this.confirmLink(generation,destination)}),
      customStyle:true,cancel:()=>this.dismissLink(generation,false)});
    this.linkDialog.open();
  }
  private bodySize(base:number):string {
    return this.fontSizeValue===F.Fp17&&!this.code?conversationSize(this.getUIContext(),base):base+'fp';
  }
  private inspectSource(span:CitationSpan,event:ClickEvent):void{
    const source=currentCitation(span,this.spans,this.sources);
    if(!this.onScreen||!source||this.linkDialog||this.sourceMenu)return;
    this.selectedSource=span;
    this.sourceDomain=sourceDisplayHost(source.url);
    this.sourceTitle=source.title||this.sourceDomain;
    this.sourceOffset=Math.max(0,event.x-108);
    this.sourceMenu=true;
  }
  private async visitSource():Promise<void>{
    const source=this.selectedSource?currentCitation(this.selectedSource,this.spans,this.sources):undefined;
    this.sourceMenu=false;
    if(!this.onScreen||!source||this.linkDialog)return;
    const ui=this.getUIContext();
    try{await openSourceUrl(ui.getHostContext() as common.UIAbilityContext,source.url);}
    catch(_){ui.getPromptAction().showToast({message:$r('app.string.chat_sources_open_failed')});}
  }
  @Builder private sourceActions(){
    Column(){
      Text(this.sourceTitle).fontColor($r('app.color.pang_text_secondary')).fontSize(T.Footnote)
        .width('100%').maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).padding({left:12,right:12,top:8,bottom:6})
      Row({space:10}){
        Image($r('app.media.ic_rounded_open_in_new')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
        Column({space:2}){
          Text(this.sourceDomain).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
          Text($r('app.string.chat_sources_open_desc')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
        }.layoutWeight(1)
      }.padding(12).width('100%').id('citation-open').onClick(()=>{void this.visitSource();})
    }.width(216).id('citation-actions')
  }
  build() {
    Text() {
      ForEach(this.spans,(span:CitationSpan)=>{
        if(span.number){
          Span(span.text).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
            .textBackgroundStyle({color:$r('app.color.pang_surface_sunken'),radius:100})
            .accessibilityText(this.sources[span.number-1]?.title||sourceDisplayHost(span.destination||''))
            .onClick((event:ClickEvent)=>this.inspectSource(span,event))
        }else{
        Span(span.text).fontSize(span.code?(this.muted?F.Fp12:F.Fp13):this.bodySize(this.fontSizeValue))
          .fontWeight(span.bold||this.bold?FontWeight.Bold:this.isLink(span)?FontWeight.Medium:FontWeight.Normal).fontStyle(span.italic?FontStyle.Italic:FontStyle.Normal)
          .fontFamily(this.code||span.code?EtaFontFamilies.Normal:'sans-serif')
          .fontColor(this.spanColor(span))
          .decoration({type:span.strike?TextDecorationType.LineThrough:this.isLink(span)?TextDecorationType.Underline:TextDecorationType.None})
          .textBackgroundStyle({color:span.code&&span.visible?$r('app.color.eta_markdown_inline_code'):$r('app.color.eta_transparent'),radius:S.Dp2})
          .onClick(this.isLink(span)?()=>{this.link(span);}:undefined)
        }
      },(span:CitationSpan)=>span.key)
    }.fontSize(this.bodySize(this.fontSizeValue)).lineHeight(this.bodySize(this.lineHeightValue)).textAlign(this.textAlignment)
      .constraintSize({minWidth:this.fillTableCell?'100%':undefined,maxWidth:this.fillTableCell?'100%':undefined})
      .fontColor(this.muted?$r('app.color.miuix_on_surface_variant_summary'):$r('app.color.miuix_on_surface'))
      .onTextSelectionChange((start:number,end:number)=>{this.selectionStart=start;this.selectionEnd=end;})
      .onCopy((selected:string)=>{
        if(this.mathSources.length||this.sources.length){
          const original=formulaSelection(this.spans,this.selectionStart,this.selectionEnd,selected);
          if(original!==selected)void copyEtaText(original).catch(()=>{
            if(this.onScreen)this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});
          });
        }
      })
      .bindMenu(this.sourceMenu,this.sourceActions,{placement:Placement.BottomLeft,offset:{x:this.sourceOffset,y:0},
        onDisappear:()=>{this.sourceMenu=false;this.selectedSource=undefined;}})
      .copyOption(this.copyMode()).wordBreak(this.code?WordBreak.NORMAL:WordBreak.BREAK_WORD)
  }
}

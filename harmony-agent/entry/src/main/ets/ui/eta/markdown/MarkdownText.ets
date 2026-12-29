// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownContent.kt,
// MarkdownStyle.kt and SmoothTextReveal.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { conversationSize } from '../../pang/chat/ConversationSize';
import { common } from '@kit.AbilityKit';
import { MarkdownText as MarkdownValue, plainText } from '../../../core/eta/markdown/markdownModel';
import { FormulaSpan,formulaSelection,inlineFormulaSpans } from '../../../core/pang/chat/inlineFormula';
import { InlineMathSourceRange } from '../../../core/eta/markdown/markdownModel';
import { RenderSpan } from '../../../core/eta/markdown/markdownRendering';
import { SmoothTextRevealCoordinator, SmoothTextRevealState, RevealNode } from '../../../core/eta/markdown/smoothTextReveal';
import { EtaMarkdownFonts as F, EtaMarkdownDefaults as M, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { EtaFontFamilies } from '../../../platform/EtaFonts';
import { openEtaLink,copyEtaText } from '../../../platform/EtaTextActions';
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
  @State private spans:FormulaSpan[]=[];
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
    this.spans=inlineFormulaSpans(this.value,count,this.mathSources);
  }
  private dismissLink(generation:number,close:boolean=true):void{
    if(generation!==this.linkGeneration)return;
    this.linkGeneration++;
    const dialog=this.linkDialog;this.linkDialog=undefined;
    if(close)dialog?.close();
  }
  private confirmLink(generation:number,destination:string):void{
    if(!this.onScreen||generation!==this.linkGeneration||!this.linkDialog)return;
    // A stale/replaced/hidden link cannot be opened from an already displayed dialog.
    const stillCurrent=currentMarkdownWebLink(destination,this.spans);
    this.dismissLink(generation);
    if(!stillCurrent)return;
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
    return !!visibleMarkdownWebLink(span)||span.visible&&!span.code&&!!parseDocumentCitation(span.url);
  }
  private link(span:RenderSpan):void{
    if(span.visible&&!span.code&&parseDocumentCitation(span.url)){
      if(this.onScreen&&!this.linkDialog&&this.spans.some(s=>s.visible&&!s.code&&s.url===span.url))this.citations.open(span.url);
      return;
    }
    const destination=visibleMarkdownWebLink(span);
    if(!this.onScreen||this.linkDialog||!destination||!currentMarkdownWebLink(destination,this.spans))return;
    const generation=++this.linkGeneration;
    this.linkDialog=new CustomDialogController({builder:MarkdownWebLinkDialog({destination,
      onCancel:()=>this.dismissLink(generation),onConfirm:()=>this.confirmLink(generation,destination)}),
      customStyle:true,cancel:()=>this.dismissLink(generation,false)});
    this.linkDialog.open();
  }
  private bodySize(base:number):string {
    return this.fontSizeValue===F.Fp17&&!this.code?conversationSize(this.getUIContext(),base):base+'fp';
  }
  build() {
    Text() {
      ForEach(this.spans,(span:RenderSpan)=>{
        Span(span.text).fontSize(span.code?(this.muted?F.Fp12:F.Fp13):this.bodySize(this.fontSizeValue))
          .fontWeight(span.bold||this.bold?FontWeight.Bold:this.isLink(span)?FontWeight.Medium:FontWeight.Normal).fontStyle(span.italic?FontStyle.Italic:FontStyle.Normal)
          .fontFamily(this.code||span.code?EtaFontFamilies.Normal:'sans-serif')
          .fontColor(this.spanColor(span))
          .decoration({type:span.strike?TextDecorationType.LineThrough:this.isLink(span)?TextDecorationType.Underline:TextDecorationType.None})
          .textBackgroundStyle({color:span.code&&span.visible?$r('app.color.eta_markdown_inline_code'):$r('app.color.eta_transparent'),radius:S.Dp2})
          .onClick(this.isLink(span)?()=>{this.link(span);}:undefined)
      },(span:RenderSpan)=>span.key)
    }.fontSize(this.bodySize(this.fontSizeValue)).lineHeight(this.bodySize(this.lineHeightValue)).textAlign(this.textAlignment)
      .constraintSize({minWidth:this.fillTableCell?'100%':undefined,maxWidth:this.fillTableCell?'100%':undefined})
      .fontColor(this.muted?$r('app.color.miuix_on_surface_variant_summary'):$r('app.color.miuix_on_surface'))
      .onTextSelectionChange((start:number,end:number)=>{this.selectionStart=start;this.selectionEnd=end;})
      .onCopy((selected:string)=>{
        if(this.mathSources.length){
          const original=formulaSelection(this.spans,this.selectionStart,this.selectionEnd,selected);
          if(original!==selected)void copyEtaText(original).catch(()=>{
            if(this.onScreen)this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});
          });
        }
      })
      .copyOption(this.copyMode()).wordBreak(this.code?WordBreak.NORMAL:WordBreak.BREAK_WORD)
  }
}

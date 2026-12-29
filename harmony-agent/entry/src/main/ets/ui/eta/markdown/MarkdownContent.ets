// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownContent.kt,
// MarkdownStyle.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { conversationLength, conversationSize } from '../../pang/chat/ConversationSize';
import { MarkdownBlock, MarkdownText, MarkdownCode, MarkdownQuote, MarkdownAlert, MarkdownList, MarkdownListItem, MarkdownTable, MarkdownTableCell, plainText } from '../../../core/eta/markdown/markdownModel';
import { MarkdownTone, markdownBlockGap, markdownCompactGap, listMarkerVisible } from '../../../core/eta/markdown/markdownStylePolicy';
import { SmoothTextRevealCoordinator, revealAnimating } from '../../../core/eta/markdown/smoothTextReveal';
import { tableCellAlignment, tableCellRenderKey, tableColumnWidths } from '../../../core/eta/markdown/markdownRendering';
import { renderKey, syncSlots } from '../../../core/eta/renderKey';
import { EtaComponentSizes as S, EtaMarkdownFonts as F, EtaMarkdownDefaults as M, MiuixFontSizes as MF } from '../../../core/eta/tokens';
import { copyEtaText } from '../../../platform/EtaTextActions';
import { InlineMathSourceRange } from '../../../core/eta/markdown/markdownModel';
import { MarkdownTextView } from './MarkdownText';
import { BoundedMathBlock } from './BoundedMathBlock';
import { codePreviewEnd, ordinaryCodePreview, codeReadingPosition } from '../../../core/pang/chat/codePreview';
import { PangShapes, PangTypography } from '../../../core/eta/pangTokens';
import { Revisions,replyArtifact } from '../../../core/pang/data/artifactHistory49';
import { WebArtifactCard } from '../../pang/media/WebArtifactCard';
import { PangCodeCopyButton } from '../../pang/chat/PangCodeCopyButton';
@Component
export struct MarkdownCopyButton {
  @Prop command:boolean=false;
  @Prop formula:boolean=false;
  @Prop text:string='';
  @State private copied:boolean=false;
  private timer:number=-1;
  aboutToDisappear():void {clearTimeout(this.timer);}
  private copy():void {void copyEtaText(this.text).then(()=>{this.copied=true;clearTimeout(this.timer);this.timer=setTimeout(()=>{this.copied=false;},M.CopyResetMs);}).catch(()=>{this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});});}
  build(){Button({type:ButtonType.Normal}){Image(this.copied?$r('app.media.ic_rounded_check'):$r('app.media.ic_rounded_content_copy')).width(S.Dp14).height(S.Dp14).fillColor(this.copied?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface_variant_summary'))}.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).id(this.formula?'pang-markdown-formula-copy':'').accessibilityText(this.copied?$r('app.string.copy_copied'):this.command?$r('app.string.copy_command'):this.formula?$r('app.string.pang_copy_formula_source'):$r('app.string.copy_code')).onClick(()=>this.copy())}
}
// One observed slot per block offset: a streamed block keeps its view (and reveal progress) while its
// content changes in place. Keying the ForEach by offset alone froze each block at its first text.
@Observed
class MarkdownBlockSlot {
  value:MarkdownBlock;
  constructor(value:MarkdownBlock){this.value=value;}
}
@Component
export struct MarkdownBlocks {
  @Prop revisions:Revisions|undefined=undefined;
  @Prop @Watch('sync') blocks:MarkdownBlock[]=[];
  @State private slots:MarkdownBlockSlot[]=[];
  @Prop tone:MarkdownTone='Answer';
  @Prop muted:boolean=false;
  @Prop compact:boolean=false;
  @Prop depth:number=0;
  @Prop startedKeys:number[]=[];
  @Prop mathLayoutReady:boolean=true;
  reveal:SmoothTextRevealCoordinator|undefined=undefined;
  aboutToAppear():void {this.sync();}
  private sync():void {this.slots=syncSlots<MarkdownBlock,MarkdownBlockSlot>(this.slots,this.blocks,(block:MarkdownBlock)=>String(block.offset),(block:MarkdownBlock)=>new MarkdownBlockSlot(block));}
  private gap(index:number):number {const previous=index>0?this.blocks[index-1]:null;const value=this.compact?markdownCompactGap(previous,this.tone):markdownBlockGap(previous,this.blocks[index],this.tone);return this.getUIContext().px2vp(this.getUIContext().fp2px(value));}
  build(){Column(){ForEach(this.slots,(slot:MarkdownBlockSlot,index:number)=>{
    MarkdownBlockView({slot,revisions:this.revisions,tone:this.tone,muted:this.muted,depth:this.depth,startedKeys:this.startedKeys,mathLayoutReady:this.mathLayoutReady,reveal:this.reveal}).margin({top:this.gap(index)})
  },(slot:MarkdownBlockSlot)=>String(slot.value.offset))}.width('100%').alignItems(HorizontalAlign.Start)}
}
// List items keep their views across streamed updates, like blocks: recreating an item view after the
// last update could leave its text transparent (the old view's detach drained the reveal first).
@Observed
class MarkdownListItemSlot {
  value:MarkdownListItem;
  constructor(value:MarkdownListItem){this.value=value;}
}
@Component
struct MarkdownListView {
  @Prop @Watch('sync') list:MarkdownList={kind:'list',offset:0,ordered:false,loose:false,items:[]};
  @State private slots:MarkdownListItemSlot[]=[];
  @Prop tone:MarkdownTone='Answer';
  @Prop muted:boolean=false;
  @Prop depth:number=0;
  @Prop startedKeys:number[]=[];
  @Prop mathLayoutReady:boolean=true;
  reveal:SmoothTextRevealCoordinator|undefined=undefined;
  aboutToAppear():void {this.sync();}
  private sync():void {this.slots=syncSlots<MarkdownListItem,MarkdownListItemSlot>(this.slots,this.list.items,(item:MarkdownListItem)=>String(item.offset),(item:MarkdownListItem)=>new MarkdownListItemSlot(item));}
  private markerWidth():number {
    if(!this.list.ordered)return S.Dp14;
    const context=this.getUIContext();
    const digit=this.tone==='Answer'?conversationLength(context,F.Fp17)*0.62:M.ListMarkerDigitWidth;
    return String(this.list.items[this.list.items.length-1]?.number??1).length*digit+S.Dp8;
  }
  private listGap():number {return this.tone==='Answer'?5:this.list.loose?S.Dp8:S.Dp2;}
  build(){Column({space:this.listGap()}){ForEach(this.slots,(slot:MarkdownListItemSlot)=>{
    MarkdownListItemView({slot,markerWidth:this.markerWidth(),compact:!this.list.loose,tone:this.tone,muted:this.muted,depth:this.depth,startedKeys:this.startedKeys,mathLayoutReady:this.mathLayoutReady,reveal:this.reveal})
  },(slot:MarkdownListItemSlot)=>String(slot.value.offset))}.width('100%')}
}
@Component
struct MarkdownListItemView {
  @ObjectLink slot:MarkdownListItemSlot;
  @Prop markerWidth:number=0;
  @Prop compact:boolean=true;
  @Prop tone:MarkdownTone='Answer';
  @Prop muted:boolean=false;
  @Prop depth:number=0;
  @Prop startedKeys:number[]=[];
  @Prop mathLayoutReady:boolean=true;
  reveal:SmoothTextRevealCoordinator|undefined=undefined;
  private marker():string {return this.slot.value.number!==null?this.slot.value.number+'.':['•','◦','▪'][this.depth%3];}
  private markerShown():boolean {return listMarkerVisible(revealAnimating(this.reveal),this.slot.value.markerRevealKey,new Set(this.startedKeys));}
  build(){Row(){
    if(this.slot.value.checked!==null){Image(this.slot.value.checked?$r('app.media.ic_rounded_check_box'):$r('app.media.ic_rounded_check_box_outline_blank')).width(S.Dp18).height(S.Dp18).fillColor(this.slot.value.checked?$r('app.color.miuix_primary'):$r('app.color.eta_markdown_marker')).margin({right:S.Dp8}).opacity(this.markerShown()?1:0)}
    else {Text(this.marker()).fontSize(this.tone==='Answer'?conversationSize(this.getUIContext(),F.Fp17):F.Fp14).lineHeight(this.tone==='Answer'?conversationSize(this.getUIContext(),M.ANSWER_LINE_HEIGHT_SP):M.THINKING_LINE_HEIGHT_SP).fontColor($r('app.color.eta_markdown_marker')).textAlign(TextAlign.End).constraintSize({minWidth:this.markerWidth}).margin({right:S.Dp8}).opacity(this.markerShown()?1:0)}
    MarkdownBlocks({blocks:this.slot.value.blocks,tone:this.tone,muted:this.muted,compact:this.compact,depth:this.depth+1,startedKeys:this.startedKeys,mathLayoutReady:this.mathLayoutReady,reveal:this.reveal}).layoutWeight(1)
  }.width('100%').alignItems(VerticalAlign.Top)}
}
@Component
struct MarkdownTableView {
  @Prop @Watch('measureColumns') table:MarkdownTable={kind:'table',offset:0,alignments:[],header:[],rows:[]};
  @Prop tone:MarkdownTone='Answer';
  reveal:SmoothTextRevealCoordinator|undefined=undefined;
  @State private widths:number[]=[];
  private available:number=0;
  aboutToAppear():void {this.measureColumns();}
  private measureColumns():void {
    const intrinsic:number[]=this.table.header.map((_cell:MarkdownTableCell,column:number):number=>{
      let maximum:number=0;
      // Once the established cap is met, additional measures cannot change
      // the column width. Avoid a spread call proportional to row count.
      for(let index:number=-1;index<this.table.rows.length;index++){
        const row:MarkdownTableCell[]=index<0?this.table.header:this.table.rows[index];
        const size=this.getUIContext().getMeasureUtils().measureTextSize({textContent:row[column]?.text.text||'',fontSize:(this.tone==='Answer'?F.Fp14:F.Fp13)+'fp'});
        maximum=Math.max(maximum,this.getUIContext().px2vp(Number(size.width))+S.Dp24);
        if(maximum>=M.TableMaxColumnWidth) return M.TableMaxColumnWidth;
      }
      return maximum;
    });
    this.widths=tableColumnWidths(intrinsic,this.available);
  }
  private cellAlignment(cell:MarkdownTableCell,index:number,header:boolean):TextAlign {
    const alignment=tableCellAlignment(this.table,cell,index,header);
    return alignment==='Center'?TextAlign.Center:alignment==='End'?TextAlign.End:TextAlign.Start;
  }
  @Builder private row(cells:MarkdownTableCell[],header:boolean) {
    Row(){ForEach(cells,(cell:MarkdownTableCell,index:number)=>{
      Column(){MarkdownTextView({value:cell.text,fontSizeValue:this.tone==='Answer'?F.Fp14:F.Fp13,lineHeightValue:this.tone==='Answer'?F.Fp21:F.Fp19,bold:header,fillTableCell:true,textAlignment:this.cellAlignment(cell,index,header),blockKey:cell.offset,reveal:this.reveal})}
        .width(this.widths[index]||M.TableMinColumnWidth).alignSelf(ItemAlign.Stretch).padding({left:S.Dp12,right:S.Dp12,top:S.Dp8,bottom:S.Dp8})
        .border({width:S.Dp0_5,color:$r('app.color.eta_markdown_divider')})
    },(cell:MarkdownTableCell,index:number)=>tableCellRenderKey(cell,index))}.alignItems(VerticalAlign.Top).backgroundColor(header?$r('app.color.miuix_surface_container'):$r('app.color.eta_transparent'))
  }
  build(){Scroll(){Column(){this.row(this.table.header,true);ForEach(this.table.rows,(row:MarkdownTableCell[])=>{this.row(row,false)},(row:MarkdownTableCell[])=>renderKey(row[0]?.offset??-1,row))}.borderRadius(S.Dp12).clip(true)}.width('100%').scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto).onAreaChange((_old,area)=>{const width=Number(area.width);if(width!==this.available){this.available=width;this.measureColumns();}})}
}
@Component
struct MarkdownBlockView {
  @Prop revisions:Revisions|undefined=undefined;
  @ObjectLink slot:MarkdownBlockSlot;
  @State private codeExpanded:boolean=false;
  @State private horizontalPosition:number=-1;
  private codeScroller:Scroller=new Scroller();
  private lineWidth:number=0;
  private viewportWidth:number=0;
  private updatePosition():void{
    const position=codeReadingPosition(this.codeScroller.currentOffset().xOffset,this.lineWidth,this.viewportWidth);
    if(position!==this.horizontalPosition)this.horizontalPosition=position;
  }
  private positionDescription():Resource{
    return this.horizontalPosition<0?$r('app.string.markdown_code_block'):$r('app.string.code_reading_position',String(this.horizontalPosition)+'%');
  }
  @Prop tone:MarkdownTone='Answer';
  @Prop muted:boolean=false;
  @Prop depth:number=0;
  @Prop startedKeys:number[]=[];
  @Prop mathLayoutReady:boolean=true;
  reveal:SmoothTextRevealCoordinator|undefined=undefined;
  private mathSources():InlineMathSourceRange[]{return this.slot.value.kind==='paragraph'?this.slot.value.inlineMathSources||[]:[];}
  private text():MarkdownText {return this.slot.value.kind==='paragraph'||this.slot.value.kind==='heading'||this.slot.value.kind==='code'?this.slot.value.text:plainText('');}
  private ordinaryCodeText():MarkdownText {
    const block=this.slot.value as MarkdownCode;
    const preview=ordinaryCodePreview(block.text.text,this.codeExpanded);
    return preview===block.text.text?block.text:plainText(preview);
  }
  private foldableCode():boolean {
    const block=this.slot.value as MarkdownCode;
    return codePreviewEnd(block.text.text)<block.text.text.length;
  }
  @Builder private ordinaryCode(){
    Column(){
      Row(){
        Text((this.slot.value as MarkdownCode).language?.toLowerCase()||$r('app.string.markdown_code_block'))
          .fontSize(PangTypography.Caption).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
        PangCodeCopyButton({text:this.text().text,started:!revealAnimating(this.reveal)||this.startedKeys.includes(this.slot.value.offset)})
      }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp16,right:S.Dp4})
      Divider().strokeWidth(S.Dp0_5).color($r('app.color.pang_outline'))
      Scroll(this.codeScroller){
        MarkdownTextView({value:this.ordinaryCodeText(),fontSizeValue:this.tone==='Answer'?F.Fp13:F.Fp12,
          lineHeightValue:this.tone==='Answer'?F.Fp20:F.Fp18,code:true,muted:this.tone==='Thinking',
          blockKey:this.slot.value.offset,reveal:this.reveal})
          .onSizeChange((_old,area)=>{this.lineWidth=Number(area.width);this.updatePosition();})
      }.width('100%').align(Alignment.TopStart).scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto)
        .padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp12})
        .onSizeChange((_old,area)=>{this.viewportWidth=Number(area.width)-S.Dp16*2;this.updatePosition();})
        .onDidScroll(()=>this.updatePosition())
        .accessibilityDescription(this.positionDescription())
      if(this.foldableCode()){
        Button({type:ButtonType.Normal}){
          Text(this.codeExpanded?$r('app.string.speech_collapse'):$r('app.string.speech_expand'))
            .fontSize(PangTypography.Subhead).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        }.width('100%').constraintSize({minHeight:S.Dp48}).padding({top:S.Dp12,bottom:S.Dp12})
          .backgroundColor($r('app.color.eta_transparent'))
          .accessibilityText(this.codeExpanded?$r('app.string.speech_collapse'):$r('app.string.speech_expand'))
          .onClick(()=>{this.codeExpanded=!this.codeExpanded;})
      }
    }.width('100%').backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(PangShapes.Md).clip(true)
  }
  private headingSize():number {if(this.tone==='Thinking')return F.Fp15;const level=this.slot.value.kind==='heading'?this.slot.value.level:0;return level===1?F.Fp20:level===2?F.Fp18:level===3?F.Fp17:F.Fp16;}
  private lineHeight():number {if(this.tone==='Thinking')return M.THINKING_LINE_HEIGHT_SP;const level=this.slot.value.kind==='heading'?this.slot.value.level:0;return level===1?F.Fp28:level===2?F.Fp26:level===3?F.Fp25:M.ANSWER_LINE_HEIGHT_SP;}
  private nested():MarkdownBlock[]{return this.slot.value.kind==='quote'||this.slot.value.kind==='alert'?this.slot.value.blocks:[];}
  private list():MarkdownList {return this.slot.value as MarkdownList;}
  private alertIcon():Resource {const kind=(this.slot.value as MarkdownAlert).alertKind;return kind==='Tip'?$r('app.media.ic_rounded_lightbulb'):kind==='Important'?$r('app.media.ic_rounded_feedback'):kind==='Warning'?$r('app.media.ic_rounded_warning'):kind==='Caution'?$r('app.media.ic_rounded_report'):$r('app.media.ic_rounded_info');}
  private alertLabel():Resource {const kind=(this.slot.value as MarkdownAlert).alertKind;return kind==='Tip'?$r('app.string.markdown_alert_tip'):kind==='Important'?$r('app.string.markdown_alert_important'):kind==='Warning'?$r('app.string.markdown_alert_warning'):kind==='Caution'?$r('app.string.markdown_alert_caution'):$r('app.string.markdown_alert_note');}
  private alertColor():Resource {const kind=(this.slot.value as MarkdownAlert).alertKind;return kind==='Tip'?$r('app.color.eta_status_success'):kind==='Important'?$r('app.color.eta_markdown_important'):kind==='Warning'?$r('app.color.eta_status_warning'):kind==='Caution'?$r('app.color.miuix_error'):$r('app.color.miuix_primary');}
  build(){Column(){
    if(this.slot.value.kind==='paragraph'||this.slot.value.kind==='heading'){
      MarkdownTextView({value:this.text(),mathSources:this.mathSources(),fontSizeValue:this.slot.value.kind==='heading'?this.headingSize():this.tone==='Answer'?F.Fp17:F.Fp14,lineHeightValue:this.lineHeight(),bold:this.slot.value.kind==='heading',muted:this.muted||this.tone==='Thinking',blockKey:this.slot.value.offset,reveal:this.reveal})
    }else if(this.slot.value.kind==='code'&&!this.slot.value.isMath){
      if(this.tone==='Answer'&&replyArtifact((this.slot.value as MarkdownCode).language,this.text().text,!this.mathLayoutReady)){
        WebArtifactCard({language:(this.slot.value as MarkdownCode).language||'',body:this.text().text,
          revisions:this.revisions,writing:!this.mathLayoutReady,source:()=>{this.ordinaryCode()}})
      }else{
        this.ordinaryCode()
      }
    }else if(this.slot.value.kind==='code'){
      // Keep source reveal intact while the reply is flowing; only settled/static displays use native math.
      Column(){Row(){Text((this.slot.value as MarkdownCode).language||$r('app.string.markdown_code_block')).fontSize(MF.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).layoutWeight(1);MarkdownCopyButton({formula:true,text:(this.slot.value as MarkdownCode).rawSource||this.text().text})}.width('100%').padding({left:S.Dp14,right:S.Dp4,top:S.Dp2})
        Scroll(){
          if(this.mathLayoutReady){
            BoundedMathBlock({source:this.text().text,rawSource:(this.slot.value as MarkdownCode).rawSource||this.text().text,fontSizeValue:this.tone==='Answer'?F.Fp16:F.Fp14,muted:this.muted||this.tone==='Thinking',blockKey:this.slot.value.offset})
          }else{
            MarkdownTextView({value:this.text(),fontSizeValue:this.tone==='Answer'?F.Fp13:F.Fp12,lineHeightValue:this.tone==='Answer'?F.Fp20:F.Fp18,code:true,muted:this.tone==='Thinking',blockKey:this.slot.value.offset,reveal:this.reveal})
          }
        }.width('100%').scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto).padding({left:S.Dp14,right:S.Dp14,bottom:S.Dp12})
      }.width('100%').backgroundColor($r('app.color.miuix_surface_container')).borderRadius(S.Dp12)
    }else if(this.slot.value.kind==='quote'){
      Row(){MarkdownBlocks({blocks:this.nested(),tone:this.tone,muted:true,depth:this.depth,startedKeys:this.startedKeys,mathLayoutReady:this.mathLayoutReady,reveal:this.reveal})}.width('100%').padding({left:S.Dp12}).border({width:{left:S.Dp3},color:$r('app.color.eta_markdown_divider')})
    }else if(this.slot.value.kind==='alert'){
      Column({space:S.Dp6}){Row({space:S.Dp8}){Image(this.alertIcon()).width(S.Dp18).height(S.Dp18).fillColor(this.alertColor());Text(this.alertLabel()).fontSize(MF.Body2).fontWeight(FontWeight.Medium).fontColor(this.alertColor())}.width('100%');MarkdownBlocks({blocks:this.nested(),tone:this.tone,depth:this.depth,startedKeys:this.startedKeys,mathLayoutReady:this.mathLayoutReady,reveal:this.reveal})}.width('100%').alignItems(HorizontalAlign.Start).padding({left:S.Dp12}).border({width:{left:S.Dp3},color:this.alertColor()})
    }else if(this.slot.value.kind==='list'){
      MarkdownListView({list:this.list(),tone:this.tone,muted:this.muted,depth:this.depth,startedKeys:this.startedKeys,mathLayoutReady:this.mathLayoutReady,reveal:this.reveal})
    }else if(this.slot.value.kind==='table'){MarkdownTableView({table:this.slot.value as MarkdownTable,tone:this.tone,reveal:this.reveal})}
    else {Divider().strokeWidth(S.Dp0_5).color($r('app.color.eta_markdown_divider')).margin({top:S.Dp4,bottom:S.Dp4})}
  }.width('100%').alignItems(HorizontalAlign.Start)}
}

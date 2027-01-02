// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ContextCompactionSheet.kt, AgentChatBody.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { copyEtaText } from '../../../platform/EtaTextActions';
import { retainedCopy } from '../../../core/eta/context/criticalContext';
import { SummaryDetails,summaryDetails } from '../../../core/pang/chat/contextCompaction';
import { LocaleNumberFormatter } from '../../eta/components/AgentChatModelControls';
import { StreamingMarkdown } from '../../eta/markdown/StreamingMarkdown';
import {FoundationController} from '../../../core/foundation/controller';
import {EtaComponentSizes as S,MiuixFontSizes as F,EtaMarkdownDefaults as M} from '../../../core/eta/tokens';
import {EtaTextButton} from '../../eta/components/EtaControls';
@Component
export struct ContextCompactionNotice{
  @Prop @Watch('conversationChanged') conversationId:string='';
  @Prop @Watch('phaseChanged') phase:string='';
  @Prop problem:string='';
  @Prop reason:string='';
  @Prop summaryLength:number=0;
  @Prop limit:number=0;
  controller:FoundationController|undefined=undefined;
  @State private visible:boolean=false;
  @State private details:SummaryDetails={lines:[],body:'',covered:0};
  @State private copied:boolean=false;
  private timer:number=-1;
  private numberFormatter:LocaleNumberFormatter=new LocaleNumberFormatter();
  aboutToAppear():void{this.refreshDetails();}
  aboutToDisappear():void{this.resetCopy();}
  private resetCopy():void{clearTimeout(this.timer);this.copied=false;}
  private conversationChanged():void {this.visible=false;this.resetCopy();this.refreshDetails();}
  // A streamed answer can start another compaction while the previous
  // summary is open. Keep the text the user chose, including for Copy.
  private phaseChanged():void{if(!this.visible)this.refreshDetails();}
  private sheetClosed():void{this.resetCopy();this.refreshDetails();}
  private refreshDetails():void {
    this.details=summaryDetails(this.phase==='saved'?this.controller?.ports.chats.get(this.conversationId):undefined);
  }
  private formatted(value:number):string{return this.numberFormatter.format(value,0,0,true);}
  private duration(ms:number):Resource{
    if(ms<60000)return $r('app.string.stats_duration_seconds',String(Math.round(ms/100)/10));
    const whole=Math.round(ms/1000);
    return $r('app.string.stats_duration_min_sec',Math.floor(whole/60),whole%60);
  }
  private hasText():boolean{return !!this.details.body||!!this.details.lines.length;}
  private async copy():Promise<void>{
    const id=this.conversationId;
    try{
      const title=this.details.lines.length?
        this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.codex39_11_retained_title').id)||'':'';
      await copyEtaText(retainedCopy(this.details,title));
      if(id!==this.conversationId||!this.visible)return;
      this.copied=true;EtaHaptics.perform(EtaHaptic.Confirm);clearTimeout(this.timer);
      this.timer=setTimeout(()=>{this.copied=false;},M.CopyResetMs);
    }catch(_){
      this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});
    }
  }
  @Builder private stats(){
    if(this.details.covered||this.details.tokensBefore||this.details.summaryTokens||this.details.llmMs){
      Text(){
        if(this.details.covered>0){
          Span($r('app.plural.compaction_sheet_covered_turns',this.details.covered,this.details.covered))
        }
        if(this.details.tokensBefore){
          if(this.details.covered>0){Span(' · ')}
          Span($r('app.string.compaction_sheet_tokens_before',this.formatted(this.details.tokensBefore)))
        }
        if(this.details.summaryTokens){
          if(this.details.covered||this.details.tokensBefore){Span(' · ')}
          Span($r('app.string.compaction_sheet_summary_tokens',this.formatted(this.details.summaryTokens)))
        }
        if(this.details.llmMs){
          if(this.details.covered||this.details.tokensBefore||this.details.summaryTokens){Span(' · ')}
          Span(this.duration(this.details.llmMs))
        }
      }.fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .textAlign(TextAlign.Center).id('compaction-stats')
    }
  }
  @Builder private summaryContent(){
    if(this.details.lines.length){
      Text($r('app.string.codex39_11_retained_title')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
      ForEach(this.details.lines,(line:string)=>{
        Text('• '+line).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)
          .padding({top:S.Dp8})
      },(line:string,index:number)=>String(index))
      Text($r('app.string.codex39_11_retained_note')).fontSize(F.Footnote1)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({top:S.Dp8,bottom:S.Dp16})
    }
    if(this.details.body){
      if(this.isMarkdown(this.details.body)){
        StreamingMarkdown({content:this.details.body,streaming:false,tone:'Answer'}).id('compaction-summary')
      }else{
        Text(this.details.body).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).width('100%')
          .copyOption(CopyOptions.LocalDevice).id('compaction-summary')
      }
    }else if(!this.details.lines.length){
      Text($r('app.string.compaction_sheet_empty_legacy')).fontSize(F.Body1)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).id('compaction-legacy')
    }
  }
  private isMarkdown(text:string):boolean{return /[\n#*_~`\[>$|]/.test(text);}
  @Builder private detail(){
    Column({space:S.Dp16}){
      Row({space:S.Dp8}){
        if(this.hasText()){
          EtaTextButton({controlId:'compaction-copy',text:this.copied?$r('app.string.copy_copied'):$r('app.string.ui_copy_4edd1d'),
            onAction:()=>{void this.copy();}})
        }
        Text($r('app.string.compaction_sheet_title')).fontSize(F.Subtitle).fontColor($r('app.color.miuix_on_surface'))
          .layoutWeight(1).textAlign(TextAlign.Center)
        EtaTextButton({text:$r('app.string.action_close'),onAction:()=>{this.visible=false;}})
      }.width('100%')
      this.stats()
      Scroll(){
        Column(){
          this.summaryContent()
          Text($r('app.string.compaction_sheet_footer_note')).fontSize(F.Footnote1)
            .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({top:S.Dp16})
        }.width('100%').alignItems(HorizontalAlign.Start).padding({bottom:S.Dp16})
      }.width('100%').flexShrink(1).align(Alignment.Top)
    }.width('100%').padding(S.Dp16)
  }
  @Builder private badge(label:Resource,active:boolean,failed:boolean){
    Row({space:S.Dp6}){
      if(active){LoadingProgress().width(S.Dp12).height(S.Dp12)}
      else{
        Image($r('app.media.ic_rounded_compress')).width(S.Dp12).height(S.Dp12)
          .fillColor($r('app.color.miuix_on_surface_variant_summary'))
      }
      Text(){
        Span(label)
        if(!active&&!failed&&this.details.covered>0){
          Span(' · ')
          Span($r('app.plural.compaction_covered_turns_short',this.details.covered,this.details.covered))
        }
      }.fontSize(F.Footnote1).fontColor(failed?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary'))
        .flexShrink(1)
    }.padding({left:S.Dp12,right:S.Dp12,top:S.Dp6,bottom:S.Dp6}).borderRadius(S.Dp24)
      .backgroundColor($r('app.color.miuix_surface')).border({width:S.Dp0_5,color:$r('app.color.miuix_outline')})
  }
  private detailReason():Resource{
    if(this.reason==='CONTEXT_SUMMARY_TOO_LONG')return $r('app.string.summarizer_err_too_long',this.summaryLength,this.limit);
    if(this.reason==='CONTEXT_SUMMARY_EMPTY')return $r('app.string.summarizer_err_empty');
    if(this.reason==='CONTEXT_SUMMARY_CONTENT_FILTER')return $r('app.string.summarizer_err_content_filter');
    return $r('app.string.summarizer_err_truncated');
  }
  build(){
    Column(){
      if(this.problem){
        Row({space:S.Dp8}){
          Column(){
            this.badge(this.problem==='stopped'?$r('app.string.compaction_notice_stopped'):$r('app.string.compaction_notice_failed'),false,this.problem==='failed')
            if(this.problem==='failed'&&['CONTEXT_SUMMARY_TOO_LONG','CONTEXT_SUMMARY_EMPTY','CONTEXT_SUMMARY_CONTENT_FILTER','CONTEXT_SUMMARY_TRUNCATED'].includes(this.reason)){
              Text(this.detailReason()).fontSize(F.Footnote1).fontColor($r('app.color.miuix_error')).id('context-compaction-failure-detail')
            }
          }.layoutWeight(1)
          EtaTextButton({controlId:'context-compaction-dismiss',text:$r('app.string.action_close'),
            onAction:()=>this.controller?.dismissCompactionProblem(this.conversationId)})
        }.width('100%')
      }
      if(this.phase==='saved'){
        Button({type:ButtonType.Normal}){
          this.badge($r('app.string.compaction_marker_done'),false,false)
        }.padding(S.Dp0).id('context-compaction-saved').constraintSize({minWidth:S.Dp48,minHeight:S.Dp48})
          .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.compaction_view_summary_desc'))
          .onClick(()=>{this.refreshDetails();this.visible=true;})
      }else if(this.phase==='manual'||this.phase==='background'){
        Row({space:S.Dp8}){
          Column(){
            this.badge(this.phase==='manual'?$r('app.string.compaction_notice_running'):$r('app.string.compaction_notice_background_started'),true,false)
          }.layoutWeight(1)
          EtaTextButton({controlId:'context-compaction-cancel',text:$r('app.string.action_cancel'),
            onAction:()=>this.controller?.cancelCompaction(this.conversationId)})
        }.width('100%').justifyContent(FlexAlign.Center)
      }
    }.width('100%').padding({left:S.Dp20,right:S.Dp20,top:S.Dp6,bottom:S.Dp6}).id('context-compaction-notice')
      .bindSheet($$this.visible,this.detail,{height:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.miuix_surface'),
        onDisappear:()=>this.sheetClosed()})
  }
}

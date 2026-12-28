// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatBody.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {FoundationController} from '../../../core/foundation/controller';
import {EtaComponentSizes as S,MiuixFontSizes as F} from '../../../core/eta/tokens';
import {EtaTextButton} from '../../eta/components/EtaControls';
@Component
export struct ContextCompactionNotice{
  @Prop @Watch('conversationChanged') conversationId:string='';
  @Prop phase:string='';
  @Prop problem:string='';
  controller:FoundationController|undefined=undefined;
  @State private visible:boolean=false;
  @State private summary:string='';
  private conversationChanged():void {this.visible=false;this.summary='';}
  @Builder private detail(){
    Column({space:S.Dp16}){
      Text($r('app.string.compaction_sheet_title')).fontSize(F.Subtitle).fontColor($r('app.color.miuix_on_surface'))
      Scroll(){
        Column({space:S.Dp16}){
          Text(this.summary).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).width('100%').id('compaction-summary')
          Text($r('app.string.compaction_sheet_footer_note')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        }.width('100%')
      }.width('100%').layoutWeight(1).align(Alignment.Top)
      EtaTextButton({text:$r('app.string.action_close'),onAction:()=>{this.visible=false;}})
    }.width('100%').height('100%').padding(S.Dp16)
  }
  @Builder private badge(label:Resource,active:boolean,failed:boolean){
    Row({space:S.Dp6}){
      if(active){LoadingProgress().width(S.Dp12).height(S.Dp12)}
      else{
        Image($r('app.media.ic_rounded_compress')).width(S.Dp12).height(S.Dp12)
          .fillColor($r('app.color.miuix_on_surface_variant_summary'))
      }
      Text(label).fontSize(F.Footnote1).fontColor(failed?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary'))
        .flexShrink(1)
    }.padding({left:S.Dp12,right:S.Dp12,top:S.Dp6,bottom:S.Dp6}).borderRadius(S.Dp24)
      .backgroundColor($r('app.color.miuix_surface')).border({width:S.Dp0_5,color:$r('app.color.miuix_outline')})
  }
  build(){
    Column(){
      if(this.problem){
        Row({space:S.Dp8}){
          Column(){
            this.badge(this.problem==='stopped'?$r('app.string.compaction_notice_stopped'):$r('app.string.compaction_notice_failed'),false,this.problem==='failed')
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
          .onClick(()=>{this.summary=this.controller?.compactionSummary(this.conversationId)||'';this.visible=true;})
          .bindSheet($$this.visible,this.detail,{height:'70%',showClose:false,backgroundColor:$r('app.color.miuix_surface'),
            onDisappear:()=>{this.summary='';}})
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
  }
}

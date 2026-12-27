// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatBody.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {EtaComponentSizes as S,MiuixFontSizes as F} from '../../../core/eta/tokens';
import {EtaTextButton} from '../../eta/components/EtaControls';
@Component
export struct ContextCompactionNotice{
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  @State private visible:boolean=false;
  @State private summary:string='';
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
  build(){
    Row({space:S.Dp8}){
      if(this.state.chat.compaction==='saved'){
        Text($r('app.string.compaction_marker_done')).id('context-compaction-saved').fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_primary')).padding(S.Dp8).accessibilityText($r('app.string.compaction_view_summary_desc'))
          .onClick(()=>{this.summary=this.controller?.compactionSummary(this.state.chat.id)||'';this.visible=true;})
          .bindSheet($$this.visible,this.detail,{height:'70%',showClose:false,backgroundColor:$r('app.color.miuix_surface'),
            onDisappear:()=>{this.summary='';}})
      }else{
        LoadingProgress().width(S.Dp16).height(S.Dp16)
        Text(this.state.chat.compaction==='manual'?$r('app.string.compaction_notice_running'):$r('app.string.compaction_notice_background_started'))
          .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(1)
        EtaTextButton({text:$r('app.string.action_cancel'),onAction:()=>this.controller?.cancelCompaction(this.state.chat.id)})
      }
    }.width('100%').justifyContent(FlexAlign.Center)
  }
}

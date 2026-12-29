// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatModelControls.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { SessionStatsPanel } from '../../pang/chat/ChatStatsPopover';
import { SessionPerformance,emptySessionPerformance,sessionPerformance } from '../../../core/pang/chat/chatStats';
import { FoundationController } from '../../../core/foundation/controller';
import { MiuixDialogActions } from './EtaDialogs';
import { intl, i18n } from '@kit.LocalizationKit';
import { AgentContextUsageUi, NumberFormatter, formatContextUsage } from '../../../core/eta/modelPicker';
import { pangContextRing, contextNumberFallback } from '../../../core/pang/chat/contextRing';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
export class LocaleNumberFormatter implements NumberFormatter {
  format(value: number, minimum: number, maximum: number, grouping: boolean): string {
    try{
      const result=new intl.NumberFormat(i18n.System.getAppPreferredLanguage(),{minimumFractionDigits:minimum,maximumFractionDigits:maximum,useGrouping:grouping}).format(value);
      if(result.trim().length>0)return result;
    }catch(_){}
    return contextNumberFallback(value,minimum,maximum,grouping);
  }
}
@Component
export struct AgentContextUsageButton {
  @Prop usage: AgentContextUsageUi = {contextTokens:null,contextWindow:null};
  @Prop canCompact:boolean=false;
  @Prop conversationId:string='';
  @Prop backgroundCompacting:boolean=false;
  controller:FoundationController|undefined=undefined;
  @State private stats:SessionPerformance=emptySessionPerformance();
  private show():void{
    this.stats=sessionPerformance(this.controller?.ports.chats.get(this.conversationId),
      this.controller?.ports.subagents?.usageForChat(this.conversationId));
    this.visible=true;
  }
  onCompact:()=>void=()=>{};
  @State private visible: boolean = false;
  private summary():string {
    return pangContextRing(this.usage)?formatContextUsage(this.usage,new LocaleNumberFormatter()):'';
  }
  private progress():number {return pangContextRing(this.usage)?.progress??0;}
  private percent():number {return pangContextRing(this.usage)?.percent??0;}
  @Builder private detail() {
    if(pangContextRing(this.usage)){
      Column({space:S.Dp8}) {
        Text($r('app.string.ui_contextual_usage_d12810')).fontSize(F.Subtitle).fontColor($r('app.color.miuix_on_surface'))
        Text($r('app.string.context_usage_previous_response',this.summary())).id('pang-context-usage-detail')
          .fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        Scroll(){
          SessionStatsPanel({stats:this.stats,compacting:this.backgroundCompacting,
            count:(value:number)=>new LocaleNumberFormatter().format(value,0,0,true)})
        }.width('100%').flexShrink(1).align(Alignment.Top)
        if(this.canCompact){
          MiuixDialogActions({confirmId:'context-compact-now',confirmText:$r('app.string.context_compact_action'),
            cancelText:$r('app.string.action_close'),onCancel:()=>{this.visible=false;},
            onConfirm:()=>{this.visible=false;this.onCompact();}})
        }
      }.width('100%').constraintSize({maxWidth:600}).padding(S.Dp16)
    }
  }
  build() {
    if(pangContextRing(this.usage)){
      Button({type:ButtonType.Normal}) {
        Progress({value:this.progress()*100,total:100,type:ProgressType.Ring}).width(S.Dp16).height(S.Dp16)
          .style({strokeWidth:S.Dp2}).color(this.progress()>=0.95?$r('app.color.pang_danger'):$r('app.color.pang_brand'))
          .backgroundColor($r('app.color.pang_outline'))
      }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .id('pang-context-usage-ring').accessibilityText($r('app.string.pang_context_usage_ring_label',String(this.percent())+'%'))
        .onClick(()=>this.show())
        .bindSheet($$this.visible,this.detail,{height:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.miuix_surface')})
    }
  }
}

// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatModelControls.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { VisibleMotion } from '../../../platform/WindowMotion';
import { breath } from '../../../core/eta/windowMotion';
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
struct CompactSignal {
  private motion:VisibleMotion=new VisibleMotion();
  aboutToDisappear():void{this.motion.stop();}
  @State private opacityValue:number=0.35;
  build(){
    Circle().width(5).height(5).fill($r('app.color.pang_brand')).opacity(this.opacityValue)
      .offset({x:11,y:-8}).onVisibleAreaChange([0],(visible:boolean,ratio:number)=>{
        this.motion.setVisible(this.getUIContext(),visible&&ratio>0,
          (time:number|null)=>{this.opacityValue=.35+.65*breath(time,900,true);});
      })
  }
}
@Component
export struct AgentContextUsageButton {
  @Consume('pangAccentInk') private accentInk:string='';
  @Prop usage: AgentContextUsageUi = {contextTokens:null,contextWindow:null};
  @Prop canCompact:boolean=false;
  @Prop @Watch('usageClosed') conversationId:string='';
  @Prop backgroundCompacting:boolean=false;
  controller:FoundationController|undefined=undefined;
  @State private stats:SessionPerformance=emptySessionPerformance();
  // Completing compaction invalidates the last measurement. Keep the
  // measurement the user inspected until the sheet has actually closed.
  @State private openedUsage:AgentContextUsageUi|undefined=undefined;
  private reading():AgentContextUsageUi{return this.openedUsage??this.usage;}
  private hasRing():boolean{return !!this.openedUsage||this.backgroundCompacting||!!pangContextRing(this.usage);}
  private usageClosed():void{
    this.visible=false;
    this.openedUsage=undefined;
    this.stats=emptySessionPerformance();
  }
  private show():void{
    this.openedUsage={contextTokens:this.usage.contextTokens,contextWindow:this.usage.contextWindow};
    this.stats=sessionPerformance(this.controller?.ports.chats.get(this.conversationId),
      this.controller?.ports.subagents?.usageForChat(this.conversationId));
    this.visible=true;
  }
  onCompact:()=>void=()=>{};
  @State private visible: boolean = false;
  private description():ResourceStr {
    const measured=this.reading();
    if(measured.contextWindow===null||measured.contextWindow<=0)return $r('app.string.context_no_model_limit');
    if(measured.contextTokens===null)return $r('app.string.context_usage_after_response');
    return $r('app.string.context_usage_previous_response',formatContextUsage(measured,new LocaleNumberFormatter()));
  }
  private usageAccessibility():string {
    try{
      const measured=this.reading();
      const resources=this.getUIContext().getHostContext()!.resourceManager;
      if(measured.contextTokens===null||measured.contextWindow===null)return resources.getStringSync($r('app.string.context_no_previous_usage').id);
      return resources.getStringSync($r('app.string.context_usage_ring').id,this.percent()).replace('%%','%');
    }catch(_){
      return '';
    }
  }
  private progress():number {return pangContextRing(this.reading(),this.backgroundCompacting)?.progress??0;}
  private percent():number {return pangContextRing(this.reading(),this.backgroundCompacting)?.percent??0;}
  @Builder private detail() {
    if(this.hasRing()){
      Column({space:S.Dp8}) {
        Text($r('app.string.ui_contextual_usage_d12810')).fontSize(F.Subtitle).fontColor($r('app.color.miuix_on_surface'))
        Text(this.description()).accessibilityDescription(this.usageAccessibility()).id('pang-context-usage-detail')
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
    if(this.hasRing()){
      Button({type:ButtonType.Normal}) {
        Stack(){
          Progress({value:this.progress()*100,total:100,type:ProgressType.Ring}).width(S.Dp16).height(S.Dp16)
          .style({strokeWidth:S.Dp2}).color(this.progress()>=0.95?$r('app.color.pang_danger'):(this.accentInk||$r('app.color.pang_brand')))
            .backgroundColor($r('app.color.pang_outline'))
          if(this.backgroundCompacting){CompactSignal()}
        }.width(S.Dp40).height(S.Dp40)
      }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .id('pang-context-usage-ring').accessibilityText($r('app.string.pang_context_usage_ring_label',String(this.percent())+'%'))
        .onClick(()=>this.show())
        .bindSheet($$this.visible,this.detail,{height:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.miuix_surface'),
          onDisappear:()=>this.usageClosed()})
    }
  }
}

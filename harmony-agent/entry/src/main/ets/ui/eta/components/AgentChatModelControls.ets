// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatModelControls.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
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
  @Consume('pangAccentInk') private accentInk:string='';
  @Prop usage: AgentContextUsageUi = {contextTokens:null,contextWindow:null};
  @Prop canCompact:boolean=false;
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
        if(this.canCompact){
          MiuixDialogActions({confirmId:'context-compact-now',confirmText:$r('app.string.context_compact_action'),
            cancelText:$r('app.string.action_close'),onCancel:()=>{this.visible=false;},
            onConfirm:()=>{this.visible=false;this.onCompact();}})
        }
      }.padding(S.Dp16).constraintSize({maxWidth:S.Dp280})
    }
  }
  build() {
    if(pangContextRing(this.usage)){
      Button({type:ButtonType.Normal}) {
        Progress({value:this.progress()*100,total:100,type:ProgressType.Ring}).width(S.Dp16).height(S.Dp16)
          .style({strokeWidth:S.Dp2}).color(this.progress()>=0.95?$r('app.color.pang_danger'):(this.accentInk||$r('app.color.pang_brand')))
          .backgroundColor($r('app.color.pang_outline'))
      }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .id('pang-context-usage-ring').accessibilityText($r('app.string.pang_context_usage_ring_label',String(this.percent())+'%'))
        .onClick(()=>{this.visible=true;})
        .bindPopup(this.visible,{builder:this.detail,onStateChange:(event)=>{this.visible=event.isVisible;},placement:Placement.Bottom,enableArrow:false,popupColor:$r('app.color.miuix_surface')})
    }
  }
}

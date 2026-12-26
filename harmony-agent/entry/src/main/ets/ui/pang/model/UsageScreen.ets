// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/usage/UsageScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Retained local conversation data only; no unimplemented limit, cache measurement, ledger or billing.
import { intl, i18n } from '@kit.LocalizationKit';
import { ConversationDocument } from '../../../core/conversations';
import { LocalUsageSummary,LocalUsageTotals,LocalUsageModel,localUsageSummary,formatLocalUsageCount } from '../../../core/eta/presentation/localUsage';
import { usageChartEntries,UsageChartEntry,hasUsageHistory } from '../../../core/pang/model/usagePresentation';
import { PangSpacing as P,PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { ProviderSection } from '../../eta/pages/providers/ProviderComponents';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
@Component
export struct UsageScreen {
  readSnapshot:()=>ConversationDocument|null=()=>null;
  onBack:()=>void=()=>{};
  @State private report:LocalUsageSummary|null=null;
  @State private table:boolean=false;
  @State private selected:number=6;
  @State private widthVp:number=0;
  aboutToAppear():void{this.refresh();}
  aboutToDisappear():void{this.report=null;}
  private refresh():void{
    const document=this.readSnapshot();this.report=document?localUsageSummary(document,Date.now()):null;
  }
  private amount(n:number|null):string{
    return formatLocalUsageCount(n,(count:number)=>new intl.NumberFormat(i18n.System.getAppPreferredLanguage(),
      {maximumFractionDigits:0,useGrouping:true}).format(count))??'—';
  }
  @Builder private counts(totals:LocalUsageTotals){
    Text($r('app.string.pang_usage_recorded_turns',totals.knownTurns)).fontSize(T.Footnote)
      .fontColor($r('app.color.pang_text_secondary'))
    if(totals.unknownTurns>0){
      Text($r('app.string.pang_usage_unrecorded_turns',totals.unknownTurns)).fontSize(T.Footnote)
        .fontColor($r('app.color.pang_text_secondary'))
    }
  }
  @Builder private stat(label:Resource,n:number|null,stacked:boolean){
    if(stacked){
      Row({space:P.Sm}){
        Text(label).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
        Text(this.amount(n)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      }.width('100%')
    }else{
      Column(){
        Text(this.amount(n)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis})
        Text(label).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis})
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
    }
  }
  private stacked():boolean{
    // Measured width plus the actual platform font conversion, not an assumed device or test flag.
    return this.widthVp<300||this.getUIContext().px2vp(this.getUIContext().fp2px(T.Body))>T.Body*1.3;
  }
  @Builder private today(totals:LocalUsageTotals){
    Column({space:P.Sm}){
      Text($r('app.string.usage_today')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      Text(totals.total===null?this.amount(null):$r('app.string.usage_tokens',this.amount(totals.total)))
        .fontSize(T.Display).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%')
      if(this.stacked()){
        Column({space:P.Xs}){
          this.stat($r('app.string.usage_input'),totals.input,true)
          this.stat($r('app.string.usage_output'),totals.output,true)
          this.stat($r('app.string.usage_cache_hit'),null,true)
        }.width('100%')
      }else{
        Row({space:P.Sm}){
          this.stat($r('app.string.usage_input'),totals.input,false)
          this.stat($r('app.string.usage_output'),totals.output,false)
          this.stat($r('app.string.usage_cache_hit'),null,false)
        }.width('100%')
      }
      this.counts(totals)
    }.width('100%').alignItems(HorizontalAlign.Start)
      .padding({left:P.Lg,right:P.Lg,bottom:P.Md}).id('pang-usage-today-card')
      .onAreaChange((_old,area)=>{this.widthVp=Number(area.width)-P.Lg*2;})
  }
  @Builder private toggle(){
    Row({space:P.Xs}){
      Button($r('app.string.hig_usage_chart')).layoutWeight(1).fontSize(T.Body)
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(!this.table?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
        .constraintSize({minHeight:P.MinTouchTarget}).onClick(()=>{this.table=false;})
      Button($r('app.string.hig_usage_table')).layoutWeight(1).fontSize(T.Body)
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(this.table?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
        .constraintSize({minHeight:P.MinTouchTarget}).onClick(()=>{this.table=true;})
    }.width('100%').padding(P.Xs).borderRadius(R.Xl).backgroundColor($r('app.color.pang_surface_sunken'))
  }
  private entries(summary:LocalUsageSummary):UsageChartEntry[]{return usageChartEntries(summary);}
  private dayLabel(entry:UsageChartEntry):string{return String(entry.day.month)+'/'+String(entry.day.day);}
  @Builder private selectedValue(summary:LocalUsageSummary){
    if(this.entries(summary)[this.selected]){
      Text($r('app.string.usage_day_value',
        this.dayLabel(this.entries(summary)[this.selected]),this.amount(this.entries(summary)[this.selected].amount)))
        .fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
      this.counts(this.entries(summary)[this.selected].day.totals)
    }
  }
  @Builder private bar(entry:UsageChartEntry,index:number){
    Column({space:P.Xs}){
      Column(){
        if(entry.unknown){
          Text('—').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }else if(entry.amount===0){
          Text('0').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }else{
          Blank().width('62%').height(Math.max(2.4,(entry.fraction??0)*120)).borderRadius({topLeft:R.Xs,topRight:R.Xs,bottomLeft:0,bottomRight:0})
            .backgroundColor($r('app.color.pang_accent')).opacity(index===this.selected?1:0.45)
        }
      }.width('100%').height(S.Dp120).justifyContent(FlexAlign.End).alignItems(HorizontalAlign.Center)
      Divider().color($r('app.color.eta_preference_divider')).width('100%')
      Text(index===6?$r('app.string.usage_today_short'):this.dayLabel(entry)).fontSize(T.Caption)
        .fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center).maxLines(1)
        .textOverflow({overflow:TextOverflow.Ellipsis})
    }.layoutWeight(1).alignItems(HorizontalAlign.Center)
      .accessibilityText($r('app.string.usage_day_value',this.dayLabel(entry),this.amount(entry.amount)))
      .onClick(()=>{this.selected=index;})
  }
  @Builder private week(summary:LocalUsageSummary){
    Column({space:P.Sm}){
      Text($r('app.string.usage_week')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      this.toggle()
      if(this.table){
        ForEach(this.entries(summary),(entry:UsageChartEntry)=>{
          Text($r('app.string.usage_day_value',this.dayLabel(entry),this.amount(entry.amount))).fontSize(T.Body)
            .fontColor($r('app.color.pang_text_primary')).width('100%').padding({top:P.Xs,bottom:P.Xs})
          this.counts(entry.day.totals)
        },(entry:UsageChartEntry)=>entry.day.key)
      }else{
        this.selectedValue(summary)
        Row({space:P.Xxs}){
          ForEach(this.entries(summary),(entry:UsageChartEntry,index:number)=>{this.bar(entry,index)},(entry:UsageChartEntry)=>entry.day.key)
        }.width('100%')
      }
    }.id('pang-usage-week-card').width('100%').alignItems(HorizontalAlign.Start).padding(P.Lg)
      .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
  }
  @Builder private model(item:LocalUsageModel,index:number){
    if(index>0){EtaPreferenceDivider({hasLeading:false})}
    Row({space:P.Sm}){
      Column({space:P.Xs}){
        Text(item.label===null?$r('app.string.pang_usage_unknown_model'):item.label).fontSize(T.RowTitle)
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        this.counts(item.totals)
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      Text(this.amount(item.totals.total)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
    }.width('100%').padding({left:P.Lg,right:P.Lg,top:P.Md,bottom:P.Md})
  }
  @Builder private empty(){
    Column({space:P.Xxl}){
      Image($r('app.media.pang_paw')).width(S.Dp56).height(S.Dp56).objectFit(ImageFit.Contain).accessibilityLevel('no')
      Text($r('app.string.usage_empty_summary')).fontWeight(FontWeight.Medium).fontSize(T.Headline)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).width('100%')
    }.width('100%').padding({left:P.Lg,right:P.Lg,top:P.Huge,bottom:P.Huge})
  }
  @Builder private body(){
    Column({space:P.Md}){
      if(this.report===null){
        Text($r('app.string.pang_usage_unavailable')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
      }else if(!hasUsageHistory(this.report)){
        this.empty()
      }else{
        this.today(this.report.today)
        Column(){this.week(this.report)}.padding({left:P.Lg,right:P.Lg})
        if(this.report.models.length){
          ProviderSection({title:$r('app.string.usage_by_model'),content:()=>{
            ForEach(this.report!.models,(item:LocalUsageModel,index:number)=>{this.model(item,index)},(item:LocalUsageModel)=>item.label??'')
          }})
        }
        Text($r('app.string.pang_usage_scope')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .padding({left:P.Lg,right:P.Lg,bottom:P.Lg})
      }
    }.width('100%')
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.usage_title'),alignContentTop:true,onBack:this.onBack,content:()=>{this.body();}})
  }
}

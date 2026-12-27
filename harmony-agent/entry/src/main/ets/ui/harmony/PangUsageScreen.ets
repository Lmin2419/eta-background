// Read-only PANG retained local usage. No billing or limits inferred.
import { intl, i18n } from '@kit.LocalizationKit';
import { ConversationDocument } from '../../core/conversations';
import { LocalUsageSummary, LocalUsageTotals, LocalUsageDay, LocalUsageModel, localUsageSummary, localUsageBarFraction, formatLocalUsageCount } from '../../core/eta/presentation/localUsage';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { EtaComponentSizes as E } from '../../core/eta/tokens';
import { usageChartEntries,UsageChartEntry,selectedUsageEntries,selectedUsageEntryKey } from '../../core/pang/model/usagePresentation';
import { renderKey } from '../../core/eta/renderKey';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';

@Component
export struct PangUsageScreen {
  readSnapshot:()=>ConversationDocument|null=()=>null;
  onBack:()=>void=()=>{};
  now:()=>number=()=>Date.now();
  @State private report:LocalUsageSummary|null=null;
  @State private chart:boolean=false;
  @State private selected:number=6;
  aboutToAppear():void{this.refresh();}
  aboutToDisappear():void{this.report=null;}
  private refresh():void{
    const document=this.readSnapshot();this.report=document?localUsageSummary(document,this.now()):null;
  }
  private value(total:number|null):ResourceStr{
    const text=formatLocalUsageCount(total,(count:number):string=>
      new intl.NumberFormat(i18n.System.getAppPreferredLanguage(),{maximumFractionDigits:0,useGrouping:true}).format(count));
    return text===null?$r('app.string.pang_usage_unknown'):text;
  }
  @Builder private count(totals:LocalUsageTotals){
    Text($r('app.string.pang_usage_recorded_turns',totals.knownTurns)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
    if(totals.unknownTurns>0){
      Text($r('app.string.pang_usage_unrecorded_turns',totals.unknownTurns)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
    }
  }
  @Builder private stat(label:Resource,total:number|null){
    Column({space:S.Xs}){
      Text(label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      Text(this.value(total)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  @Builder private today(totals:LocalUsageTotals){
    Column({space:S.Md}){
      Text($r('app.string.pang_usage_today')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      Text(this.value(totals.total)).fontSize(T.Display).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%')
      Text($r('app.string.pang_usage_tokens')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      this.stat($r('app.string.pang_usage_input'),totals.input)
      this.stat($r('app.string.pang_usage_output'),totals.output)
      this.stat($r('app.string.pang_usage_cache'),null)
      this.count(totals)
    }.id('pang-usage-today-card').padding(S.Lg).width('100%').alignItems(HorizontalAlign.Start).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
  }
  @Builder private day(item:LocalUsageDay,days:LocalUsageDay[]){
    Column({space:S.Xs}){
      Text(item.key).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      Text(this.value(item.totals.total)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).width('100%')
      if(item.totals.total!==null){
        Progress({value:localUsageBarFraction(item.totals.total,days)*100,total:100,type:ProgressType.Linear})
          .width('100%').color($r('app.color.pang_accent')).backgroundColor($r('app.color.pang_surface_sunken'))
      }
      this.count(item.totals)
    }.width('100%').alignItems(HorizontalAlign.Start).padding({top:S.Sm,bottom:S.Sm}).id('pang-usage-existing-table-day-'+item.key)
  }
  private chartAmount(total:number|null):string{
    const value=this.value(total);return typeof value==='string'?value:'—';
  }
  private dayLabel(entry:UsageChartEntry):string{return String(entry.day.month)+'/'+String(entry.day.day);}
  @Builder private toggle(){
    Row({space:S.Xs}){
      Button($r('app.string.hig_usage_chart')).layoutWeight(1).fontSize(T.Body)
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(this.chart?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
        .constraintSize({minHeight:S.MinTouchTarget}).id('pang-usage-chart-toggle').onClick(()=>{this.chart=true;})
      Button($r('app.string.hig_usage_table')).layoutWeight(1).fontSize(T.Body)
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(!this.chart?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
        .constraintSize({minHeight:S.MinTouchTarget}).id('pang-usage-table-toggle').onClick(()=>{this.chart=false;})
    }.width('100%').padding(S.Xs).borderRadius(R.Xl).backgroundColor($r('app.color.pang_surface_sunken'))
  }
  @Builder private selectedValue(summary:LocalUsageSummary){
    ForEach(selectedUsageEntries(summary,this.selected),(entry:UsageChartEntry)=>{
      Column({space:S.Xs}){
        Text($r('app.string.usage_day_value',this.dayLabel(entry),this.chartAmount(entry.amount)))
          .fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).id('pang-usage-selected-day')
        this.count(entry.day.totals)
      }.width('100%').alignItems(HorizontalAlign.Start).id('pang-usage-selected-summary')
    },(entry:UsageChartEntry)=>selectedUsageEntryKey(entry))
  }
  @Builder private chartBar(entry:UsageChartEntry,index:number){
    Column({space:S.Xs}){
      Column(){
        if(entry.unknown){
          Text('—').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }else if(entry.amount===0){
          Text('0').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }else{
          Blank().width('62%').height(Math.max(2.4,(entry.fraction??0)*120)).borderRadius({topLeft:R.Xs,topRight:R.Xs,bottomLeft:0,bottomRight:0})
            .backgroundColor($r('app.color.pang_accent')).opacity(index===this.selected?1:0.45)
        }
      }.width('100%').height(E.Dp120).justifyContent(FlexAlign.End).alignItems(HorizontalAlign.Center)
      Divider().color($r('app.color.eta_preference_divider')).width('100%')
      Text(index===6?$r('app.string.usage_today_short'):this.dayLabel(entry)).fontSize(T.Caption)
        .fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center).maxLines(1)
        .textOverflow({overflow:TextOverflow.Ellipsis})
    }.layoutWeight(1).alignItems(HorizontalAlign.Center).id('pang-usage-chart-day-'+index)
      .accessibilityText($r('app.string.usage_day_value',this.dayLabel(entry),this.chartAmount(entry.amount)))
      .onClick(()=>{this.selected=index;})
  }
  @Builder private weekly(report:LocalUsageSummary){
    Column({space:S.Sm}){
      Text($r('app.string.pang_usage_week')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      this.toggle()
      if(this.chart){
        this.selectedValue(report)
        Row({space:S.Xxs}){
          ForEach(usageChartEntries(report),(entry:UsageChartEntry,index:number)=>{this.chartBar(entry,index)},
            (entry:UsageChartEntry)=>renderKey(entry.day.key,entry.day.totals))
        }.width('100%').id('pang-usage-existing-chart')
      }else{
        ForEach(report.days,(item:LocalUsageDay)=>{this.day(item,report.days)},(item:LocalUsageDay)=>JSON.stringify(item))
      }
    }.id('pang-usage-week-card').width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
  }
  @Builder private model(item:LocalUsageModel){
    Column({space:S.Xs}){
      if(item.label===null){Text($r('app.string.pang_usage_unknown_model')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      else{Text(item.label).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))}
      Text(this.value(item.totals.total)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).width('100%')
      this.count(item.totals)
    }.width('100%').alignItems(HorizontalAlign.Start).padding({top:S.Sm,bottom:S.Sm})
  }
  @Builder private content(){
    Column({space:S.Md}){
      Text($r('app.string.pang_usage_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      if(this.report===null){
        Text($r('app.string.pang_usage_unavailable')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
      }else if(this.report.days.every(day=>day.totals.knownTurns===0&&day.totals.unknownTurns===0)){
        Text($r('app.string.pang_usage_empty')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
      }else{
        this.today(this.report.today)
        this.weekly(this.report)
        if(this.report.models.length>0){
          Column({space:S.Sm}){
            Text($r('app.string.pang_usage_models')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
            ForEach(this.report.models,(item:LocalUsageModel)=>{this.model(item)},(item:LocalUsageModel)=>JSON.stringify(item))
          }.id('pang-usage-models-card').width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
        }
      }
      Button($r('app.string.pang_usage_refresh')).fontSize(T.Callout).constraintSize({minHeight:S.MinTouchTarget})
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised')).id('pang-usage-refresh').onClick(()=>this.refresh())
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg)
  }
  build(){MiuixScaffoldPage({title:$r('app.string.pang_usage_title'),alignContentTop:true,onBack:this.onBack,content:()=>{this.content();}})}
}

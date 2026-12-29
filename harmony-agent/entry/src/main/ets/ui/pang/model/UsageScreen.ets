// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/usage/UsageScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {homeTextLength,homeSpacing,scaledTextLength} from '../../../core/pang/shell/homeType50';
import { UsageReminderRow } from './UsageReminderRow';
import { i18n } from '@kit.LocalizationKit';
import { ConversationDocument } from '../../../core/conversations';
import { LocalUsageSummary,LocalUsageTotals,LocalUsageModel,localUsageSummary,formatLocalUsageCount } from '../../../core/eta/presentation/localUsage';
import { usageChartEntries,UsageChartEntry,hasUsageHistory,selectedUsageEntries,selectedUsageEntryKey,usageWeekKey,compactUsageCount,usageAxisWeekday } from '../../../core/pang/model/usagePresentation';
import { PangSpacing as P,PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup } from '../../eta/components/EtaPreferenceStyle';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { renderKey } from '../../../core/eta/renderKey';
function appUsageLanguage():string{
  try{
    const language=i18n.System.getAppPreferredLanguage();
    if(language&&language!=='default')return language;
  }catch(_){}
  try{return i18n.System.getSystemLocaleInstance().toString()||'zh';}catch(_){return 'zh';}
}
@Component
export struct UsageScreen {
  readSnapshot:()=>ConversationDocument|null=()=>null;
  now:()=>number=()=>Date.now();
  language:()=>string=appUsageLanguage;
  onBack:()=>void=()=>{};
  readSummary:((document:ConversationDocument,now:number)=>Promise<LocalUsageSummary>)|undefined=undefined;
  overrideSummary:(()=>LocalUsageSummary)|undefined=undefined;
  readLimit:(()=>Promise<number>)|undefined=undefined;
  changeLimit:((value:number)=>Promise<void>)|undefined=undefined;
  onUpdate:((notify:()=>void)=>()=>void)|undefined=undefined;
  private unsubscribe:(()=>void)|undefined=undefined;
  private generation:number=0;
  @State private loading:boolean=true;
  @State private report:LocalUsageSummary|null=null;
  @State private table:boolean=false;
  @State private selected:number=6;
  @State private typeScale:number=1;
  private readTypeScale():void{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(1));
    if(Number.isFinite(scale)&&scale>0&&scale!==this.typeScale)this.typeScale=scale;
  }
  private textSize(size:number):string{return homeTextLength(size,size,this.typeScale);}
  @State private widthVp:number=0;
  aboutToAppear():void{
    this.readTypeScale();
    this.unsubscribe=this.onUpdate?.(()=>{void this.refresh();});void this.refresh();
  }
  aboutToDisappear():void{
    this.generation++;this.unsubscribe?.();this.unsubscribe=undefined;this.report=null;
  }
  private async refresh():Promise<void>{
    const token=++this.generation;
    try{
      const document=this.readSnapshot(),when=this.now();
      let next:LocalUsageSummary|null=null;
      if(this.overrideSummary)next=this.overrideSummary();
      else if(document)next=this.readSummary?await this.readSummary(document,when):localUsageSummary(document,when);
      if(token!==this.generation)return;
      if(next&&(!this.report||usageWeekKey(this.report)!==usageWeekKey(next)))this.selected=next.days.length-1;
      this.report=next;
    }catch(_){if(token===this.generation)this.report=null;}
    finally{if(token===this.generation)this.loading=false;}
  }
  private cacheRate(totals:LocalUsageTotals):number|null{
    return totals.cached===undefined||!totals.input?null:Math.round(100*Math.min(totals.input,totals.cached)/totals.input);
  }
  private cacheValue(id:string,n:number|null):string{
    return id==='pang-usage-cache'&&n!==null?String(n)+'%':this.amount(n);
  }
  private cacheA11y(id:string,n:number|null):string{
    return id==='pang-usage-cache'&&n!==null?String(n)+'%':this.exactAmount(n);
  }
  private amount(n:number|null):string{
    return compactUsageCount(n,this.language())??'—';
  }
  private exactAmount(n:number|null):string{
    // Keep the untouched integer in the accessibility label for every compact visual value.
    return formatLocalUsageCount(n,(count:number)=>String(count))??'—';
  }
  @Builder private counts(totals:LocalUsageTotals){
    Text($r('app.string.pang_usage_recorded_turns',totals.knownTurns)).fontSize(this.textSize(T.Footnote))
      .fontColor($r('app.color.pang_text_secondary'))
    if(totals.unknownTurns>0){
      Text($r('app.string.pang_usage_unrecorded_turns',totals.unknownTurns)).fontSize(this.textSize(T.Footnote))
        .fontColor($r('app.color.pang_text_secondary'))
    }
  }
  @Builder private stat(id:string,label:Resource,n:number|null,stacked:boolean){
    if(stacked){
      Row({space:P.Sm}){
        Text(label).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
        Text(this.cacheValue(id,n)).fontSize(this.textSize(T.Headline)).fontColor($r('app.color.pang_text_primary')).id(id+'-value').accessibilityText(this.cacheA11y(id,n))
      }.width('100%').id(id)
    }else{
      Column(){
        Text(this.cacheValue(id,n)).fontSize(this.textSize(T.Headline)).fontColor($r('app.color.pang_text_primary')).id(id+'-value').accessibilityText(this.cacheA11y(id,n)).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis})
        Text(label).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis})
      }.layoutWeight(1).alignItems(HorizontalAlign.Start).id(id)
    }
  }
  private stacked():boolean{
    // Measured width plus the actual platform font conversion, not an assumed device or test flag.
    return this.widthVp<300||this.getUIContext().px2vp(this.getUIContext().fp2px(T.Body))>T.Body*1.3;
  }
  @Builder private today(totals:LocalUsageTotals){
    Column({space:P.Sm}){
      if(this.cacheRate(totals)!==null){
        Text($r('app.string.usage_today')).fontSize(T.Caption).lineHeight('16fp').fontColor($r('app.color.pang_text_secondary'))
        Text($r('app.string.usage_tokens',this.amount(totals.total))).fontSize(scaledTextLength(28,28,this.typeScale,35.5)).lineHeight(homeTextLength(34,28,this.typeScale))
          .fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).id('pang-usage-today-total').accessibilityText(this.exactAmount(totals.total))
      }else{
      Text($r('app.string.pang_usage_today')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      Text(this.amount(totals.total))
        .fontSize(T.Display).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%').id('pang-usage-today-total').accessibilityText(this.exactAmount(totals.total))
      Text($r('app.string.pang_usage_tokens')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      }
      if(this.stacked()){
        Column({space:P.Xs-0.5*homeSpacing(this.typeScale)}){
          this.stat('pang-usage-input',$r('app.string.usage_input'),totals.input,true)
          this.stat('pang-usage-output',$r('app.string.usage_output'),totals.output,true)
          this.stat('pang-usage-cache',this.cacheRate(totals)===null?$r('app.string.pang_usage_cache'):$r('app.string.usage_cache_hit'),this.cacheRate(totals),true)
        }.width('100%')
      }else{
        Row({space:P.Sm}){
          this.stat('pang-usage-input',$r('app.string.usage_input'),totals.input,false)
          this.stat('pang-usage-output',$r('app.string.usage_output'),totals.output,false)
          this.stat('pang-usage-cache',this.cacheRate(totals)===null?$r('app.string.pang_usage_cache'):$r('app.string.usage_cache_hit'),this.cacheRate(totals),false)
        }.width('100%')
      }
      if(this.cacheRate(totals)!==null&&!totals.unknownTurns){
        Text($r('app.string.usage_runs',totals.knownTurns)).fontSize(T.Caption).lineHeight('16fp').translate({y:-2*homeSpacing(this.typeScale)}).fontColor($r('app.color.pang_text_secondary'))
      }else{this.counts(totals)}
    }.width('100%').alignItems(HorizontalAlign.Start)
      .padding({left:P.Lg,right:P.Lg,bottom:7-2.5*homeSpacing(this.typeScale)}).id('pang-usage-today-card')
      .onAreaChange((_old,area)=>{
        this.readTypeScale();
        const width=Math.max(0,Number(area.width)-P.Lg*2);
        if(Number.isFinite(width)&&width!==this.widthVp)this.widthVp=width;
      })
  }
  @Builder private toggle(){
    Row({space:P.Xs}){
      Button($r('app.string.hig_usage_chart')).layoutWeight(1).fontSize(scaledTextLength(16,16,this.typeScale,26.5))
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(!this.table?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
        .height(this.typeScale>1.3?Math.max(36,20.5*this.typeScale):this.stacked()?undefined:36).responseRegion({x:0,y:'-15%',width:'100%',height:'130%'}).id('pang-usage-chart-toggle').accessibilitySelected(!this.table).onClick(()=>{this.table=false;})
      Button($r('app.string.hig_usage_table')).layoutWeight(1).fontSize(scaledTextLength(16,16,this.typeScale,26.5))
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(this.table?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
        .height(this.typeScale>1.3?Math.max(36,20.5*this.typeScale):this.stacked()?undefined:36).responseRegion({x:0,y:'-15%',width:'100%',height:'130%'}).id('pang-usage-table-toggle').accessibilitySelected(this.table).onClick(()=>{this.table=true;})
    }.width('100%').padding(P.Xs).borderRadius(R.Xl).backgroundColor($r('app.color.pang_surface_sunken'))
  }
  private entries(summary:LocalUsageSummary):UsageChartEntry[]{return usageChartEntries(summary);}
  private dayLabel(entry:UsageChartEntry):string{return String(entry.day.month)+'/'+String(entry.day.day);}
  private axisLabel(entry:UsageChartEntry):string{
    return usageAxisWeekday(entry.day,this.language(),(date:Date,language:string)=>
      new Intl.DateTimeFormat(language,{weekday:'narrow'}).format(date));
  }
  @Builder private selectedValue(summary:LocalUsageSummary){
    // Native captured builder arguments otherwise keep previous counters while the selected title updates.
    ForEach(selectedUsageEntries(summary,this.selected),(entry:UsageChartEntry)=>{
      Column({space:P.Sm}){
        Text(entry.day.key===summary.days[6].key&&entry.day.totals.cached!==undefined?
          $r('app.string.usage_today_value',this.amount(entry.amount)):$r('app.string.usage_day_value',this.dayLabel(entry),this.amount(entry.amount)))
          .fontSize(scaledTextLength(T.RowTitle,T.RowTitle,this.typeScale,28.5)).fontColor($r('app.color.pang_text_primary')).id('pang-usage-selected-day').accessibilityText($r('app.string.usage_day_value',this.dayLabel(entry),this.exactAmount(entry.amount)))
        if(entry.day.totals.cached===undefined||entry.day.totals.unknownTurns>0){this.counts(entry.day.totals)}
      }.width('100%').alignItems(HorizontalAlign.Start).id('pang-usage-selected-summary')
    },(entry:UsageChartEntry)=>selectedUsageEntryKey(entry))
  }
  @Builder private bar(entry:UsageChartEntry,index:number){
    Column({space:P.Sm}){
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
      Text(index===6?$r('app.string.usage_today_short'):this.axisLabel(entry)).fontSize(T.Caption)
        .id('pang-usage-chart-axis-'+index).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center).maxLines(1)
        .textOverflow({overflow:TextOverflow.Clip})
    }.layoutWeight(1).alignItems(HorizontalAlign.Center).id('pang-usage-chart-day-'+index).accessibilitySelected(this.selected===index)
      .accessibilityText($r('app.string.usage_day_value',this.dayLabel(entry),this.exactAmount(entry.amount)))
      .onClick(()=>{this.selected=index;})
  }
  @Builder private week(summary:LocalUsageSummary){
    Column({space:P.Sm}){
      Text($r('app.string.usage_week')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      this.toggle()
      if(this.table){
        ForEach(this.entries(summary),(entry:UsageChartEntry,index:number)=>{
          Column({space:P.Xs}){
            Text(entry.day.key===summary.days[6].key&&entry.day.totals.cached!==undefined?
          $r('app.string.usage_today_value',this.amount(entry.amount)):$r('app.string.usage_day_value',this.dayLabel(entry),this.amount(entry.amount))).fontSize(this.textSize(T.Body))
              .fontColor($r('app.color.pang_text_primary')).width('100%').padding({top:P.Xs,bottom:P.Xs})
              .id('pang-usage-table-value-'+index).accessibilityText($r('app.string.usage_day_value',this.dayLabel(entry),this.exactAmount(entry.amount)))
            if(entry.day.totals.cached===undefined||entry.day.totals.unknownTurns>0){this.counts(entry.day.totals)}
          }.width('100%').alignItems(HorizontalAlign.Start).id('pang-usage-table-day-'+index)
        },(entry:UsageChartEntry)=>renderKey(entry.day.key,entry.day.totals))
      }else{
        this.selectedValue(summary)
        Row({space:P.Xxs}){
          ForEach(this.entries(summary),(entry:UsageChartEntry,index:number)=>{this.bar(entry,index)},(entry:UsageChartEntry)=>renderKey(entry.day.key,entry.day.totals))
        }.width('100%').id('pang-usage-chart')
      }
    }.id('pang-usage-week-card').width('100%').alignItems(HorizontalAlign.Start).padding(P.Lg)
      .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
  }
  @Builder private model(item:LocalUsageModel,index:number){
    if(index>0){EtaPreferenceDivider({hasLeading:false})}
    Row({space:P.Sm}){
      Column({space:1}){
        Text(item.label===null?$r('app.string.pang_usage_unknown_model'):item.label).fontSize(this.textSize(T.RowTitle))
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        if(this.cacheRate(item.totals)!==null){
          Row({space:P.Xs}){
            Text($r('app.string.usage_runs',item.totals.knownTurns)).fontSize(this.textSize(T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
            Text('·').fontSize(this.textSize(T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
            Text($r('app.string.usage_cache_hit_value',this.cacheRate(item.totals)??0)).fontSize(this.textSize(T.Footnote))
              .fontColor($r('app.color.pang_text_secondary')).flexShrink(1)
          }
          if(item.totals.unknownTurns>0){
            Text($r('app.string.pang_usage_unrecorded_turns',item.totals.unknownTurns)).fontSize(this.textSize(T.Footnote))
              .fontColor($r('app.color.pang_text_secondary'))
          }
        }else{this.counts(item.totals)}
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      Text(this.amount(item.totals.total)).fontSize(this.textSize(T.Headline)).padding({bottom:P.Xs}).fontColor($r('app.color.pang_text_primary')).id('pang-usage-model-value-'+index).accessibilityText(this.exactAmount(item.totals.total))
    }.width('100%').padding({left:P.Lg,right:P.Lg,top:14,bottom:13}).id('pang-usage-model-'+index)
  }
  @Builder private modelRows(models:LocalUsageModel[]){
    ForEach(models,(item:LocalUsageModel,index:number)=>{this.model(item,index)},
      (item:LocalUsageModel)=>renderKey(item.label??'',item.totals))
  }
  @Builder private empty(){
    Column({space:P.Xxl}){
      Image($r('app.media.pang_paw')).width(S.Dp56).height(S.Dp56).objectFit(ImageFit.Contain).accessibilityLevel('no')
      Text($r('app.string.usage_empty_summary')).fontWeight(FontWeight.Medium).fontSize(this.textSize(T.Headline))
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).width('100%')
    }.width('100%').padding({left:P.Lg,right:P.Lg,top:P.Huge,bottom:P.Huge})
  }
  @Builder private body(){
    Column({space:P.Md}){
      if(this.loading){
        LoadingProgress().width(32).height(32).accessibilityLevel('no')
      }else if(this.report===null){
        Text($r('app.string.pang_usage_unavailable')).fontSize(this.textSize(T.Body)).fontColor($r('app.color.pang_text_secondary'))
      }else if(!hasUsageHistory(this.report)){
        this.empty()
      }else{
        // Rebuild captured builder arguments together on refresh, including
        // bars whose fraction changed only because the weekly maximum moved.
        ForEach([this.report],(summary:LocalUsageSummary)=>{
          this.today(summary.today)
          Column(){this.week(summary)}.padding({left:P.Lg,right:P.Lg})
        },(summary:LocalUsageSummary)=>usageWeekKey(summary))
        if(this.report.models.length){
          Column(){
            ForEach([this.report.models],(models:LocalUsageModel[])=>{
              Text($r('app.string.usage_by_model')).width('100%').fontSize(scaledTextLength(14,14,this.typeScale,24.5))
                .fontColor($r('app.color.miuix_on_surface_variant_summary'))
                .padding({left:32,right:32,top:4+4*homeSpacing(this.typeScale),bottom:8+2*homeSpacing(this.typeScale)})
              EtaPreferenceGroup({content:()=>{this.modelRows(models);}})
            },(models:LocalUsageModel[])=>renderKey('usage-models',models))
          }.width('100%').margin({top:-5,bottom:-15}).id('pang-usage-models-card')
        }
      }
      if(this.readLimit&&this.changeLimit){
        UsageReminderRow({empty:!this.report||!hasUsageHistory(this.report),language:this.language(),
          readLimit:this.readLimit,changeLimit:this.changeLimit})
      }
      if(this.report&&hasUsageHistory(this.report)){
        Text($r('app.string.layout_usage_note')).fontSize(this.textSize(T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
          .width('100%').padding({left:P.Xxxl,right:P.Xxxl,top:8,bottom:P.Sm})
      }
      if(!this.report||this.report.today.unknownTurns>0||this.report.today.cached===undefined){
        Text($r('app.string.pang_usage_scope')).fontSize(this.textSize(T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
          .padding({left:P.Lg,right:P.Lg,bottom:P.Lg})
      }
      Button($r('app.string.pang_usage_refresh')).fontSize(this.textSize(T.Callout)).constraintSize({minHeight:P.MinTouchTarget})
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
        .id('pang-usage-refresh').onClick(()=>{void this.refresh();})
    }.width('100%')
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.usage_title'),alignContentTop:true,tightTitle:true,headlineAfterTitle:true,onBack:this.onBack,content:()=>{this.body();}})
  }
}

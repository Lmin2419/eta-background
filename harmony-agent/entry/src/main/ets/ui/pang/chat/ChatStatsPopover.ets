// Ported from ui/components/ChatStatsPopover.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { averageFirstToken,emptyPerformance,emptySessionPerformance,hitPercent,outputRate,shortDuration,
  TurnPerformance,SessionPerformance } from '../../../core/pang/chat/chatStats';

function duration(ms:number):Resource{
  if(ms<60000)return $r('app.string.stats_duration_seconds',String(Math.round(ms/100)/10));
  const total=Math.round(ms/1000);
  return $r('app.string.stats_duration_min_sec',Math.floor(total/60),total%60);
}
@Component
struct DetailRow {
  @Prop label:ResourceStr='';
  @Prop value:ResourceStr='';
  @Prop heading:boolean=false;
  @Prop database:boolean=false;
  build(){
    Row({space:S.Dp16}){
      Row({space:S.Dp6}){
        if(this.heading){
          Image(this.database?$r('app.media.pang_chat_database'):$r('app.media.pang_chat_gauge'))
            .width(S.Dp14).height(S.Dp14).fillColor($r('app.color.miuix_on_surface'))
        }
        Text(this.label).fontSize(T.Caption).lineHeight(T.FootnoteLineHeight)
        .fontWeight(this.heading?600:FontWeight.Normal)
        .fontColor(this.heading?$r('app.color.miuix_on_surface'):$r('app.color.miuix_on_surface_variant_summary')).flexShrink(1)
      }.flexShrink(1)
      Text(this.value).fontSize(T.Caption).lineHeight(T.FootnoteLineHeight).textAlign(TextAlign.End)
        .fontWeight(this.heading?600:FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).flexShrink(1)
    }.width('100%').justifyContent(FlexAlign.SpaceBetween)
  }
}
@Component
struct TimingRows {
  @Prop stats:TurnPerformance=emptyPerformance();
  @Prop session:boolean=false;
  build(){
    Column({space:S.Dp6}){
      if(this.stats.llmMs){
        DetailRow({label:this.session?$r('app.string.stats_llm_time'):$r('app.string.turn_stats_model_time'),
          value:duration(this.stats.llmMs)})
      }
      if(this.stats.toolMs){
        DetailRow({label:this.session?$r('app.string.stats_tool_time'):$r('app.string.turn_stats_tool_time'),
          value:duration(this.stats.toolMs)})
      }
      if(averageFirstToken(this.stats)>0){
        DetailRow({label:this.session?$r('app.string.stats_avg_ttft'):$r('app.string.turn_stats_ttft_label'),
          value:duration(averageFirstToken(this.stats))})
      }
      if(outputRate(this.stats)){
        DetailRow({label:this.session?$r('app.string.stats_output_speed'):$r('app.string.turn_stats_speed_label'),
          value:outputRate(this.stats)})
      }
    }.width('100%')
  }
}

@Component
export struct TurnStatsLine {
  @Prop stats:TurnPerformance=emptyPerformance();
  @Prop interactive:boolean=true;
  @State private shown:boolean=false;
  @Builder private details(){
    Column(){
      DetailRow({heading:true,label:$r('app.string.turn_stats_title'),value:$r('app.string.turn_stats_steps',this.stats.steps)})
      Divider().strokeWidth(0.5).margin({top:S.Dp8,bottom:S.Dp10})
      TimingRows({stats:this.stats})
    }.width('100%').constraintSize({maxWidth:600}).padding({left:S.Dp16,right:S.Dp16,top:S.Dp16+S.Dp6,bottom:S.Dp16+S.Dp6}).id('turn-stat-popover')
  }
  build(){
    Text(){
      if(outputRate(this.stats)){Span(outputRate(this.stats))}
      if(averageFirstToken(this.stats)){
        if(outputRate(this.stats)){Span(' · ')}
        Span($r('app.string.turn_stats_ttft',shortDuration(averageFirstToken(this.stats))))
      }
      if(this.stats.llmMs+this.stats.toolMs>0){
        if(outputRate(this.stats)||averageFirstToken(this.stats)){Span(' · ')}
        Span(shortDuration(this.stats.llmMs+this.stats.toolMs))
      }
    }.id('pang-message-timing').fontSize(T.Caption).lineHeight(T.FootnoteLineHeight)
      .fontColor($r('app.color.pang_text_tertiary')).margin({top:S.Dp8}).accessibilityText($r('app.string.turn_stats_open'))
      .enabled(this.interactive).onClick(()=>{this.shown=!this.shown;})
      .bindSheet($$this.shown,this.details,{height:SheetSize.FIT_CONTENT,showClose:false,
        backgroundColor:$r('app.color.miuix_surface')})
  }
}

@Component
export struct SessionStatsPanel {
  @Prop stats:SessionPerformance=emptySessionPerformance();
  @Prop compacting:boolean=false;
  count:(v:number)=>string=(v:number)=>String(v);
  private tokens(value:number):string{return this.count(value)+' tok';}
  private plural(id:Resource,value:number):string{
    try{return this.getUIContext().getHostContext()?.resourceManager.getPluralStringValueSync(id.id,value)?.replace(/%(?:1\$)?d/g,String(value))||'';}
    catch(_){return '';}
  }
  private sessionCounts():ResourceStr{
    const turns=this.plural($r('app.plural.stats_turns_count',this.stats.turns),this.stats.turns);
    const steps=this.plural($r('app.plural.stats_steps_count',this.stats.steps),this.stats.steps);
    return turns&&steps?$r('app.string.stats_turns_steps_join',turns,steps):'';
  }
  private compactLabel():Resource{
    const costs=this.stats.compaction!;
    if(costs.count>1)return $r('app.plural.stats_compaction_requests',costs.count,costs.count);
    return costs.archiveId?$r('app.string.stats_last_compaction_id',costs.archiveId):$r('app.string.stats_last_compaction');
  }
  @Builder private withHit(label:Resource,prompt:number,cached:number){
    Row({space:S.Dp16}){
      Text(label).fontSize(T.Caption).lineHeight(T.FootnoteLineHeight)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(1)
      Text(){
        Span(this.tokens(prompt))
        if(prompt>0){Span(' · ');Span($r('app.string.stats_hit_percent',hitPercent(cached,prompt)))}
      }.fontSize(T.Caption).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.miuix_on_surface'))
        .textAlign(TextAlign.End).flexShrink(1)
    }.width('100%').justifyContent(FlexAlign.SpaceBetween)
  }
  @Builder private output(){
    Row({space:S.Dp16}){
      Text($r('app.string.stats_output')).fontSize(T.Caption).lineHeight(T.FootnoteLineHeight)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(1)
      Text(){
        Span(this.tokens(this.stats.output))
        if(this.stats.reasoning){
          Span($r('app.string.stats_output_reasoning_suffix',this.count(this.stats.reasoning)))
            .fontColor($r('app.color.miuix_on_surface_variant_summary'))
        }
      }.fontSize(T.Caption).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.miuix_on_surface'))
        .textAlign(TextAlign.End).flexShrink(1)
    }.width('100%').justifyContent(FlexAlign.SpaceBetween)
  }
  @Builder private performance(){
    if(this.sessionCounts()){
      DetailRow({heading:true,label:$r('app.string.stats_session_title'),value:this.sessionCounts()})
    }else{
      Row({space:S.Dp16}){
        Row({space:S.Dp6}){
          Image($r('app.media.pang_chat_gauge')).width(S.Dp14).height(S.Dp14).fillColor($r('app.color.miuix_on_surface'))
          Text($r('app.string.stats_session_title')).fontSize(T.Caption).fontWeight(600)
            .fontColor($r('app.color.miuix_on_surface')).flexShrink(1)
        }.flexShrink(1)
        Text(){
          Span($r('app.plural.stats_turns_count',this.stats.turns,this.stats.turns))
          Span(' ')
          Span($r('app.plural.stats_steps_count',this.stats.steps,this.stats.steps))
        }.fontSize(T.Caption).fontWeight(600).fontColor($r('app.color.miuix_on_surface')).flexShrink(1)
      }.width('100%').justifyContent(FlexAlign.SpaceBetween)
    }
    TimingRows({stats:this.stats,session:true})
  }
  build(){
    Column({space:S.Dp6}){
      if(this.compacting){
        Text($r('app.string.context_background_compacting')).fontSize(T.Caption)
          .fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }
      if(this.stats.total){
        DetailRow({heading:true,database:true,label:$r('app.string.stats_token_usage'),value:this.tokens(this.stats.total)})
        Divider().strokeWidth(0.5)
        if(this.stats.prompt||this.stats.output){
          if(this.stats.cached&&this.stats.prompt){
            DetailRow({label:$r('app.string.stats_cache_hit'),value:hitPercent(this.stats.cached,this.stats.prompt)+'%'})
          }
          DetailRow({label:$r('app.string.stats_cache_miss'),value:this.tokens(this.stats.prompt-this.stats.cached-this.stats.written)})
          if(this.stats.written){DetailRow({label:$r('app.string.stats_cache_write'),value:this.tokens(this.stats.written)})}
          if(this.stats.cached){DetailRow({label:$r('app.string.stats_cache_read'),value:this.tokens(this.stats.cached)})}
          this.output()
        }
        if(this.stats.compaction){
          this.withHit(this.compactLabel(),this.stats.compaction.prompt,this.stats.compaction.cached)
          if(this.stats.compaction.count>1){
            DetailRow({label:$r('app.string.stats_compaction_total'),value:this.tokens(this.stats.compaction.total)})
          }
          if(this.stats.payback!==undefined){
            DetailRow({label:$r('app.string.stats_compaction_payback'),value:this.stats.turnsAfter>=this.stats.payback?
              $r('app.plural.stats_payback_done',this.stats.turnsAfter,this.stats.turnsAfter):
              $r('app.string.stats_payback_needed',this.stats.payback,this.stats.turnsAfter)})
          }
        }
        if(this.stats.children.count){
          this.withHit(this.stats.children.count===1?$r('app.string.stats_subagent_single'):
            $r('app.plural.stats_subagent_count',this.stats.children.count,this.stats.children.count),
            this.stats.children.input,this.stats.children.cached)
        }
        if(this.stats.misses>5000){
          DetailRow({label:$r('app.string.stats_non_incremental_miss'),value:this.tokens(this.stats.misses)})
        }
      }
      if(this.stats.llmMs||this.stats.toolMs||this.stats.ttftMs||this.stats.decodeMs){
        Divider().strokeWidth(0.5)
        this.performance()
      }
    }.width('100%').id('session-stat-popover')
  }
}

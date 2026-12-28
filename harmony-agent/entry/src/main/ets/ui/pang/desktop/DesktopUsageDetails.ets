// DesktopSessionSheets.kt and DesktopChatProjector.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeskUsage, cacheHit, contextUsed, desktopRate, elapsedSeconds, emptyUsage, exactDesktopCount, totalTokens } from '../../../core/pang/desktop/desktopInspect';
import { PangSpacing as S, PangTypography as T, PangShapes as R } from '../../../core/eta/pangTokens';

export function sessionElapsed(ms:number):ResourceStr{
  if(ms<1000)return $r('app.string.desktop_duration_ms',ms);
  if(ms<60000)return $r('app.string.desktop_duration_s',elapsedSeconds(ms));
  if(ms<3600000)return $r('app.string.desktop_duration_m',Math.floor(ms/60000),Math.floor(ms/1000)%60);
  return $r('app.string.desktop_duration_h',Math.floor(ms/3600000),Math.floor(ms/60000)%60);
}

interface Detail {label:Resource;value:ResourceStr}
@Component
export struct DesktopUsageDetails {
  @Prop usage:DeskUsage=emptyUsage();
  @State private open:boolean=false;
  @Builder private row(item:Detail){
    Row({space:S.Sm}){
      Text(item.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      Text(item.value).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        .constraintSize({maxWidth:'58%'}).textAlign(TextAlign.End)
    }.padding(S.Md).width('100%').accessibilityGroup(true)
  }
  @Builder private details(){
    Column(){
      if(this.usage.turns||this.usage.steps){
        this.row({label:$r('app.string.desktop_stats_rounds'),value:$r('app.string.desktop_stats_counts',this.usage.turns,this.usage.steps)})
      }
      if(this.usage.totalsPresent){
        this.row({label:$r('app.string.desktop_stats_total'),value:exactDesktopCount(totalTokens(this.usage))})
        if(cacheHit(this.usage)!=='—'){
          this.row({label:$r('app.string.desktop_stats_cache_hit_label'),value:cacheHit(this.usage)})
        }
        this.row({label:$r('app.string.desktop_stats_input'),value:exactDesktopCount(this.usage.uncached)})
        this.row({label:$r('app.string.desktop_stats_cache_read'),value:exactDesktopCount(this.usage.cacheRead)})
        if(this.usage.cacheWrite>0){
          this.row({label:$r('app.string.desktop_stats_cache_write'),value:exactDesktopCount(this.usage.cacheWrite)})
        }
        this.row({label:$r('app.string.desktop_stats_output'),value:exactDesktopCount(this.usage.output)})
      }
      if(this.usage.pressurePresent){
        this.row({label:$r('app.string.desktop_stats_context'),value:contextUsed(this.usage)})
      }
      if(this.usage.modelMs>0){this.row({label:$r('app.string.desktop_stats_llm'),value:sessionElapsed(this.usage.modelMs)})}
      if(this.usage.toolMs>0){this.row({label:$r('app.string.desktop_stats_tool'),value:sessionElapsed(this.usage.toolMs)})}
      if(this.usage.firstMs>=0){this.row({label:$r('app.string.desktop_stats_ttft'),value:sessionElapsed(this.usage.firstMs)})}
      if(this.usage.speed>0){this.row({label:$r('app.string.desktop_stats_tps'),value:desktopRate(this.usage.speed)+' tok/s'})}
    }.id('desktop-statistics').width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
  }
  build(){
    Column({space:S.Sm}){
      if(this.usage.totalsPresent||this.usage.pressurePresent||this.usage.turns||this.usage.steps||this.usage.totalMs||
        this.usage.firstMs>=0||this.usage.speed){
        Button(this.open?$r('app.string.desktop_stats_less'):$r('app.string.desktop_stats_more'))
          .id('desktop-toggle-stats').constraintSize({minHeight:S.MinTouchTarget}).width('100%')
          .fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent)
          .onClick(()=>{this.open=!this.open;})
        if(this.open){this.details()}
      }
    }.width('100%')
  }
}

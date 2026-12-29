// Ported from DesktopSessionControls.kt (DesktopModeStrip / ModePill) @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LengthMetrics } from '@kit.ArkUI';
import { activeJob, DeskControls, emptyControls } from '../../../core/pang/desktop/desktopControls';
import { PangTypography as T, PangSpacing as S } from '../../../core/eta/pangTokens';

export function goalPhase(phase:string):ResourceStr{
  if(phase==='active')return $r('app.string.desktop_goal_active');
  if(phase==='paused')return $r('app.string.desktop_goal_paused');
  if(phase==='blocked')return $r('app.string.desktop_goal_blocked');
  if(phase==='complete')return $r('app.string.desktop_goal_complete');
  return phase;
}
@Component
export struct DesktopModeStrip {
  @Prop controls:DeskControls=emptyControls();
  @Prop supportsJobs:boolean=false;
  open:(panel:string)=>void=()=>{};
  private live():number{return this.supportsJobs?this.controls.jobs.filter(activeJob).length:0;}
  private hasGoal():boolean{return !!this.controls.goal&&this.controls.goal.phase!=='complete';}
  @Builder private pill(key:string,icon:Resource,label:ResourceStr){
    Row({space:6}){
      Image(icon).width(14).height(14).fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
      Text(label).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
        .textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      if(key==='goal'&&this.controls.goal){
        Text(){
          if(this.controls.goal.phase!=='active'||!this.controls.goal.maxRounds){
            Span(goalPhase(this.controls.goal.phase))
            if(this.controls.goal.maxRounds){Span(' · ')}
          }
          if(this.controls.goal.maxRounds){Span($r('app.string.desktop_goal_rounds',this.controls.goal.rounds,this.controls.goal.maxRounds))}
        }.fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).maxLines(1)
      }
    }.constraintSize({minHeight:32,maxWidth:'100%'}).padding({left:12,right:12,top:6,bottom:6})
      .backgroundColor($r('app.color.pang_control_fill')).borderRadius(32)
      .id('desktop-mode-'+key).accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON)
      .onClick(()=>this.open(key))
  }
  build(){
    Column({space:6}){
      if(this.controls.plan||this.live()){
        Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(8),cross:LengthMetrics.vp(6)}}){
          if(this.controls.plan){this.pill('plan',$r('app.media.ic_rounded_route'),$r('app.string.desktop_plan_mode'))}
          if(this.live()){this.pill('jobs',$r('app.media.ic_rounded_terminal'),$r('app.string.desktop_jobs_running',this.live()))}
        }.width('100%')
      }
      if(this.hasGoal()){this.pill('goal',$r('app.media.ic_rounded_my_location'),this.controls.goal?.objective||'')}
    }.alignItems(HorizontalAlign.Start).width('100%').padding({left:S.Lg,right:S.Lg,
      bottom:this.controls.plan||this.live()||this.hasGoal()?6:0})
  }
}

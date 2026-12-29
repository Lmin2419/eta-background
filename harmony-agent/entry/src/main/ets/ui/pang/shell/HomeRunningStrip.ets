// Ported from ui/app/hub/ChatHubTab.kt (RunningStrip) @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { StatusRing } from '../../eta/components/StatusRing';
import { HomeRun } from '../../../core/pang/shell/homeRunning';
import { PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct HomeRunningStrip {
  @Prop item:HomeRun;
  @Prop busy:boolean=false;
  onOpen:()=>void=()=>{};
  private phase():Resource{
    if(this.item.task.phase==='preparing')return $r('app.string.pang_tasks_preparing');
    if(this.item.task.phase==='organizing')return $r('app.string.pang_tasks_organizing');
    if(this.item.task.phase==='stopping')return $r('app.string.pang_tasks_stopping');
    return $r('app.string.pang_tasks_replying');
  }
  build(){
    Button({type:ButtonType.Normal}){
      Row(){
        StatusRing({diameter:18,announce:false}).margin({right:10})
        Column(){
          Text($r('app.string.hub_running_title',this.item.task.title)).fontSize(T.RowTitle)
            .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
          Text(){
            if(this.item.step){
              Span($r('app.string.hub_running_step',this.item.step))
              if(this.item.detail){Span(' · ')}
            }
            if(this.item.detail||!this.item.step){Span(this.item.detail||this.phase())}
            if(this.item.extra>0){Span(' · ');Span($r('app.string.hub_running_more',this.item.extra))}
          }.fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }.alignItems(HorizontalAlign.Start).layoutWeight(1)
        Text($r('app.string.hub_running_view')).fontSize(T.Footnote).fontColor($r('app.color.pang_on_accent_soft'))
          .padding({left:12,right:12,top:5,bottom:5}).margin({left:8}).borderRadius(40)
          .backgroundColor($r('app.color.pang_accent_soft')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      }.width('100%')
    }.width('100%').constraintSize({minHeight:52,maxWidth:640}).padding({left:14,right:14,top:8,bottom:8})
      .borderRadius(16).backgroundColor($r('app.color.pang_surface_raised')).id('pang-local-task-capsule')
      .enabled(!this.busy).accessibilityText(this.item.extra>0?
        $r('app.string.eta_background_tasks_count',this.item.extra+1):$r('app.string.pang_tasks_title')).onClick(this.onOpen)
  }
}

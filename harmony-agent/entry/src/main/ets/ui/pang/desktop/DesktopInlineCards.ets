// Ported from DesktopInlineCards.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { StatusRing } from '../../eta/components/StatusRing';
import { DeskCommand } from '../../../core/pang/desktop/desktopInline';
import { DeskApproval, DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { sessionElapsed } from './DesktopUsageDetails';
import { PangSpacing as S, PangTypography as T, PangShapes as R } from '../../../core/eta/pangTokens';

@Component
export struct DesktopCommandSuggestions {
  @Prop commands:DeskCommand[]=[];
  pick:(name:string)=>void=()=>{};
  build(){
    Scroll(){
      Column(){
        Text($r('app.string.desktop_commands_title')).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
          .width('100%').padding({left:14,right:14,top:4,bottom:4})
        ForEach(this.commands,(command:DeskCommand)=>{
          Column({space:2}){
            Text('/'+command.name+(command.hint?' '+command.hint:'')).width('100%').fontSize(T.Body)
              .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
            if(command.description){
              Text(command.description).width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
                .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
            }
          }.width('100%').padding({left:14,right:14,top:8,bottom:8}).constraintSize({minHeight:S.MinTouchTarget})
            .id('desktop-suggestion-'+command.name).onClick(()=>this.pick(command.name))
        },(command:DeskCommand)=>JSON.stringify(command))
      }.width('100%').padding({top:6,bottom:6}).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_raised'))
    }.width('100%').padding({left:12,right:12,bottom:8}).constraintSize({maxHeight:'40%'})
  }
}

@Component
export struct DesktopRunStrip {
  client:DesktopClient|undefined=undefined;
  @Prop since:number=0;
  @Prop waiting:number=0;
  @Prop blocked:boolean=false;
  details:()=>void=()=>{};
  stop:()=>void=()=>{};
  @State private now:number=Date.now();
  private timer:number=-1;
  private release?:()=>void;
  private updateClock(active:boolean):void{
    clearInterval(this.timer);
    if(!active)return;
    this.now=Date.now();
    this.timer=setInterval(()=>{if(this.since&&!this.waiting)this.now=Date.now();},1000);
  }
  aboutToAppear():void{
    if(this.client)this.release=this.client.observeForeground((active:boolean)=>this.updateClock(active));
    else this.updateClock(true);
  }
  aboutToDisappear():void{this.release?.();clearInterval(this.timer);}
  build(){
    Row({space:8}){
      StatusRing({diameter:14,announce:false})
      Text(){
        if(this.waiting){
          Span($r('app.plural.desktop_subagents_working',this.waiting,this.waiting))
        }else if(this.since){
          Span($r('app.string.desktop_running_for',''))
          Span(sessionElapsed(Math.max(0,this.now-this.since)))
        }else{
          Span($r('app.string.desktop_running'))
        }
      }
        .fontSize(T.Caption).fontColor($r('app.color.pang_on_accent_soft')).layoutWeight(1)
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).id('desktop-running').onClick(this.details)
      Button(this.waiting?$r('app.string.task_notice_view'):$r('app.string.action_stop'))
        .id('desktop-running-action').constraintSize({minHeight:S.MinTouchTarget}).enabled(!this.blocked)
        .fontColor($r('app.color.pang_accent')).backgroundColor(Color.Transparent)
        .onClick(()=>{if(this.waiting)this.details();else this.stop();})
    }.width('100%').padding({left:14,right:4}).borderRadius(R.Xl).backgroundColor($r('app.color.pang_accent_soft'))
  }
}

@Component
export struct DesktopApprovalCard {
  @Prop card:DeskApproval={id:'',sessionId:'',tool:'',reason:''};
  @Prop blocked:boolean=false;
  answer:(allow:boolean)=>void=()=>{};
  @State private expanded:boolean=false;
  build(){
    Column({space:10}){
      Row({space:8}){
        StatusRing({status:'Attention'})
        Text($r('app.string.desktop_approval_title',this.card.tool)).fontSize(T.Subhead)
          .fontColor($r('app.color.pang_text_primary')).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
      }.width('100%')
      if(this.card.reason){
        Text(this.card.reason).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
          .maxLines(this.expanded?undefined:3).textOverflow({overflow:TextOverflow.Ellipsis}).onClick(()=>{this.expanded=!this.expanded;})
      }
      Row({space:8}){
        Button($r('app.string.desktop_approval_reject')).constraintSize({minHeight:S.MinTouchTarget}).layoutWeight(1)
          .backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary')).onClick(()=>this.answer(false))
        Button($r('app.string.desktop_approval_allow')).constraintSize({minHeight:S.MinTouchTarget}).layoutWeight(1)
          .backgroundColor($r('app.color.pang_accent')).fontColor($r('app.color.pang_on_accent')).onClick(()=>this.answer(true))
      }.width('100%').enabled(!this.blocked)
    }.width('100%').alignItems(HorizontalAlign.Start).padding({left:10,right:10,top:14,bottom:14}).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_raised'))
  }
}

// Ported from WorkflowRunCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {WorkflowRun,WorkflowCount,WorkflowPhase,WorkflowMember} from '../../../core/pang/desktop/desktopWorkflow';
import {PangTypography as T,PangShapes as R} from '../../../core/eta/pangTokens';

@Component
export struct DesktopWorkflowCard {
  @Prop run:WorkflowRun={id:'',name:'',count:0,state:'running',mode:'running',phases:[]};
  @Prop links:string[]=[];
  @Prop changes:string[]=[];
  onFold:(changes:string[])=>void=()=>{};
  openMember:(id:string)=>void=()=>{};
  private foldKey(phase:number):string{
    return JSON.stringify([this.run.id,phase,phase<0?this.run.mode:this.run.phases[phase]?.mode]);
  }
  private expanded(phase:number):boolean{
    const open=(phase<0?this.run.mode:this.run.phases[phase]?.mode)!=='clean';
    return this.changes.includes(this.foldKey(phase))?!open:open;
  }
  private toggle(phase:number):void{
    const key=this.foldKey(phase);
    this.onFold(this.changes.includes(key)?this.changes.filter(s=>s!==key):this.changes.concat(key));
  }
  private status(s:string):Resource{
    switch(s){
      case 'completed':return $r('app.string.desktop_workflow_completed');
      case 'failed':return $r('app.string.desktop_workflow_failed');
      case 'cancelled':return $r('app.string.desktop_workflow_cancelled');
      case 'interrupted':return $r('app.string.desktop_workflow_interrupted');
      default:return $r('app.string.desktop_workflow_running');
    }
  }
  private count(c:WorkflowCount):Resource{
    switch(c.state){
      case 'completed':return $r('app.string.desktop_workflow_count_completed',c.count);
      case 'failed':return $r('app.string.desktop_workflow_count_failed',c.count);
      case 'cancelled':return $r('app.string.desktop_workflow_count_cancelled',c.count);
      case 'interrupted':return $r('app.string.desktop_workflow_count_interrupted',c.count);
      default:return $r('app.string.desktop_workflow_count_running',c.count);
    }
  }
  private color(s:string):Resource{
    if(s==='failed')return $r('app.color.pang_danger');
    if(s==='interrupted')return $r('app.color.pang_attention');
    return $r('app.color.pang_text_secondary');
  }
  @Builder private dot(s:string){
    Circle().width(7).height(7).fill(s==='running'?$r('app.color.pang_accent'):
      s==='completed'?$r('app.color.pang_success'):this.color(s))
  }
  @Builder private arrow(index:number){
    Image($r('app.media.ic_rounded_chevron_right')).width(16).height(16).fillColor($r('app.color.pang_text_tertiary'))
      .rotate({angle:this.expanded(index)?90:0})
  }
  @Builder private heading(){
    Row(){
      Image($r('app.media.ic_rounded_account_tree')).width(16).height(16).fillColor($r('app.color.pang_text_secondary'))
      Text(){
        Span(this.run.name||$r('app.string.tool_workflow')).fontWeight(FontWeight.Medium)
        Span(' · ').fontSize(T.Footnote)
        Span(this.run.count===1?$r('app.string.desktop_workflow_members_one'):$r('app.string.desktop_workflow_members',this.run.count))
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      }.layoutWeight(1).fontSize(T.Subhead).lineHeight(18).fontColor($r('app.color.pang_text_primary'))
        .margin({left:8,right:8}).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      this.dot(this.run.state)
      Text(this.status(this.run.state)).fontSize(T.Caption).fontColor(this.color(this.run.state)).margin({left:5,right:4})
      this.arrow(-1)
    }.width('100%').padding({left:12,right:12,top:10,bottom:10}).onClick(()=>this.toggle(-1))
      .id('desktop-workflow-'+this.run.id)
  }
  @Builder private member(member:WorkflowMember){
    if(this.links.includes(member.child)){
      Column(){this.memberLine(member)}.width('100%').id('desktop-member-'+this.run.id+'-'+member.number)
        .accessibilityText($r('app.string.desktop_workflow_open_member',member.label))
        .onClick(()=>this.openMember(member.child))
    }else{
      this.memberLine(member)
    }
  }
  @Builder private memberLine(member:WorkflowMember){
    Row({space:8}){
      this.dot(member.state)
      Text(member.label||$r('app.string.desktop_workflow_empty_member')).layoutWeight(1).fontSize(T.Footnote)
        .lineHeight(19).fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      Text(this.status(member.state)).fontSize(T.Micro).fontColor(this.color(member.state))
      if(this.links.includes(member.child)){
        Image($r('app.media.ic_rounded_chevron_right')).width(14).height(14).fillColor($r('app.color.pang_text_tertiary'))
      }
    }.padding({left:24,right:4,top:6,bottom:6}).width('100%')
  }
  @Builder private phase(phase:WorkflowPhase,index:number){
    Row(){
      this.arrow(index)
      Text(phase.phase===null?$r('app.string.desktop_workflow_unphased'):phase.phase||$r('app.string.desktop_workflow_empty_phase'))
        .fontSize(T.Footnote).lineHeight(phase.phase===null?17:19).fontWeight(FontWeight.Medium)
        .padding({left:4}).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      Text(){
        ForEach(phase.summary,(count:WorkflowCount,at:number)=>{
          if(at>0){Span(' · ')}
          Span(this.count(count))
        },(count:WorkflowCount)=>JSON.stringify(count))
      }.fontSize(T.Micro).fontColor($r('app.color.pang_text_tertiary'))
        .constraintSize({maxWidth:'68%'}).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
    }.width('100%').padding({left:4,right:4,top:6,bottom:6}).id('desktop-phase-'+this.run.id+'-'+index)
      .onClick(()=>this.toggle(index))
    if(this.expanded(index)){
      ForEach(phase.members,(m:WorkflowMember)=>{this.member(m)},(m:WorkflowMember)=>JSON.stringify(m))
    }
  }
  build(){
    Column(){
      this.heading()
      if(this.expanded(-1)){
        Column(){
          if(!this.run.count){
            Text($r('app.string.desktop_workflow_no_members')).width('100%').padding({left:24,bottom:4})
              .fontSize(T.Footnote).fontColor($r('app.color.pang_text_tertiary'))
          }
          ForEach(this.run.phases,(phase:WorkflowPhase,index:number)=>{
            this.phase(phase,index)
          },(phase:WorkflowPhase)=>JSON.stringify(phase))
        }.width('100%').padding({left:12,right:12,bottom:8})
      }
    }.width('100%').borderRadius(R.Md).backgroundColor($r('app.color.pang_control_fill')).id('desktop-run-'+this.run.id)
  }
}

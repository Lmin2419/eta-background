// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopSessionControls.kt @ bc97071
import { DesktopInspect } from './DesktopInspect';
import { DeskUsage, emptyUsage } from '../../../core/pang/desktop/desktopInspect';
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { DeskControls, DeskOption, DeskJob, DeskTask, emptyControls, needsPermissionConfirmation } from '../../../core/pang/desktop/desktopControls';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaControlDefaults as C } from '../../../core/eta/tokens';
import { renderKey } from '../../../core/eta/renderKey';

interface ControlCaption {value:ResourceStr}
interface ControlToggle {label:Resource;value:boolean;pending:boolean;action:(on:boolean)=>void}
@Component
export struct DesktopControls {
  client:DesktopClient|undefined=undefined;
  @Prop controls:DeskControls=emptyControls();
  @Prop features:string[]=[];
  @Prop usage:DeskUsage=emptyUsage();
  @Prop ready:boolean=false;
  @Prop error:boolean=false;
  @State private permissions:boolean=false;
  @State private editing:boolean=false;
  @State private objective:string='';
  @State private selected:string='';
  @State private output:string='';
  @State private gap:boolean=false;
  private poll:number=-1;
  private generation:number=0;

  aboutToAppear():void{if(this.features.includes('jobs'))void this.client?.jobs();}
  aboutToDisappear():void{clearTimeout(this.poll);this.generation++;}
  private selectPermission(value:string):void{
    if(!needsPermissionConfirmation(value)){void this.client?.permission(value);return;}
    const id=this.client?.snapshot().sessionId;
    this.getUIContext().showAlertDialog({
      title:$r('app.string.desktop_permission_full_confirm_title'),message:$r('app.string.desktop_permission_full_confirm_body'),
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},
      secondaryButton:{value:$r('app.string.desktop_permission_full_confirm'),fontColor:$r('app.color.miuix_error'),
        action:()=>{if(id&&this.client?.snapshot().sessionId===id)void this.client?.permission(value,true);}}
    });
  }
  private clearGoal():void{
    const id=this.client?.snapshot().sessionId;
    this.getUIContext().showAlertDialog({
      title:$r('app.string.desktop_goal_clear_confirm_title'),message:$r('app.string.desktop_goal_clear_confirm_body'),
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},
      secondaryButton:{value:$r('app.string.desktop_goal_clear'),fontColor:$r('app.color.miuix_error'),
        action:()=>{if(id&&this.client?.snapshot().sessionId===id)void this.client?.goal('clear');}}
    });
  }
  private async saveGoal():Promise<void>{
    const action=this.controls.goal&&this.controls.goal.phase!=='complete'?'edit':'create';
    if(await this.client?.goal(action,this.objective)){this.editing=false;this.objective='';}
  }
  private selectJob(id:string):void{
    clearTimeout(this.poll);this.generation++;
    this.selected=this.selected===id?'':id;this.output='';this.gap=false;
    if(this.selected)void this.readOutput(id,this.generation);
  }
  private async readOutput(id:string,generation:number,from?:number):Promise<void>{
    const page=await this.client?.jobOutput(id,from);
    if(!page||generation!==this.generation)return;
    if(page.gap){this.output='';this.gap=true;}
    this.output+=page.text;
    if(page.running)this.poll=setTimeout(()=>{void this.readOutput(id,generation,page.next);},1000);
  }
  private phase(phase:string):ResourceStr{
    if(phase==='active')return $r('app.string.desktop_goal_active');
    if(phase==='paused')return $r('app.string.desktop_goal_paused');
    if(phase==='blocked')return $r('app.string.desktop_goal_blocked');
    return $r('app.string.desktop_goal_complete');
  }
  private status(job:DeskJob):ResourceStr{
    if(job.status==='running')return $r('app.string.desktop_job_running');
    if(job.status==='stopping')return $r('app.string.desktop_job_stopping');
    if(job.status==='failed')return $r('app.string.desktop_job_failed');
    if(job.status==='killed')return $r('app.string.desktop_job_killed');
    if(job.exit!==undefined)return $r('app.string.desktop_job_exit',job.exit);
    return $r('app.string.desktop_job_completed');
  }
  @Builder private title(value:ResourceStr){
    Text(value).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).padding({top:S.Md})
  }
  @Builder private caption(model:ControlCaption){
    Text(model.value).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp)
  }
  @Builder private toggle(model:ControlToggle){
    Row(){
      Text(model.label).fontSize(T.Body).layoutWeight(1).fontColor($r('app.color.pang_text_primary'))
      Toggle({type:ToggleType.Switch,isOn:model.value}).width(C.SwitchWidth).height(C.SwitchHeight)
        .responseRegion({x:(C.SwitchWidth-S.MinTouchTarget)/2,y:(C.SwitchHeight-S.MinTouchTarget)/2,
          width:S.MinTouchTarget,height:S.MinTouchTarget})
        .selectedColor($r('app.color.eta_status_success')).switchPointColor(Color.White)
        .backgroundColor($r('app.color.miuix_secondary_variant')).enabled(this.ready&&!model.pending).accessibilityText(model.label).onChange(model.action)
    }.width('100%').constraintSize({minHeight:S.MinTouchTarget})
  }
  @Builder private permissionSection(){
    this.title($r('app.string.desktop_permission_title'))
    this.caption({value:$r('app.string.desktop_permission_dialog_summary')})
    Button(this.controls.permission||$r('app.string.desktop_permission_title')).id('desktop-permission')
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .enabled(this.ready)
      .onClick(()=>{this.permissions=!this.permissions;if(this.permissions)void this.client?.permissions();})
    if(this.permissions){
      if(!this.controls.permissions.length){this.caption({value:$r('app.string.desktop_permission_unavailable')})}
      ForEach(this.controls.permissions,(option:DeskOption)=>{
        Column({space:S.Sm}){
          Text(option.name).fontSize(T.Body).fontColor(option.value===this.controls.permission?$r('app.color.pang_accent'):$r('app.color.pang_text_primary'))
          if(option.description){this.caption({value:option.description})}
        }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Md).backgroundColor($r('app.color.pang_surface_sunken'))
          .constraintSize({minHeight:S.MinTouchTarget}).accessibilityGroup(true).accessibilityText(option.name)
          .borderRadius(R.Md).enabled(this.ready&&option.value!==this.controls.permission).onClick(()=>this.selectPermission(option.value))
      },(option:DeskOption)=>renderKey(option.value,option))
    }
  }
  @Builder private goalSection(){
    this.title($r('app.string.desktop_goal_title'))
    if(this.controls.goal&&!this.editing){
      Text(this.controls.goal.objective).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      this.caption({value:this.phase(this.controls.goal.phase)})
      if(this.controls.goal.reason){this.caption({value:this.controls.goal.reason})}
      if(this.controls.goal.maxRounds>0){
        this.caption({value:$r('app.string.desktop_goal_rounds',this.controls.goal.rounds,this.controls.goal.maxRounds)})
      }
      Flex({wrap:FlexWrap.Wrap}){
        if(this.controls.goal.phase==='active'){
          Button($r('app.string.desktop_goal_pause'))
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
            .onClick(()=>{void this.client?.goal('pause');})
        }else if(this.controls.goal.phase==='paused'||this.controls.goal.phase==='blocked'){
          Button($r('app.string.desktop_goal_resume'))
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
            .onClick(()=>{void this.client?.goal('resume');})
        }
        if(this.controls.goal.phase!=='complete'){
          Button($r('app.string.desktop_goal_mark_complete'))
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
            .onClick(()=>{void this.client?.goal('complete');})
        }
        Button($r('app.string.desktop_goal_edit'))
          .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
          .onClick(()=>{this.editing=true;this.objective=this.controls.goal?.objective||'';})
        Button($r('app.string.desktop_goal_clear'))
          .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.miuix_error')).constraintSize({minHeight:S.MinTouchTarget})
          .onClick(()=>this.clearGoal())
      }.enabled(this.ready)
    }else{
      this.caption({value:$r('app.string.desktop_goal_summary')})
      TextArea({text:this.objective,placeholder:$r('app.string.desktop_goal_hint')}).id('desktop-goal-input')
        .constraintSize({minHeight:S.MinTouchTarget}).accessibilityText($r('app.string.desktop_goal_hint')).onChange((text:string)=>{this.objective=text;})
      Row({space:S.Md}){
        if(this.editing){Button($r('app.string.action_cancel'))
          .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
          .onClick(()=>{this.editing=false;this.objective='';})}
        Button(this.controls.goal&&this.controls.goal.phase!=='complete'?$r('app.string.action_save'):$r('app.string.desktop_goal_set'))
          .backgroundColor($r('app.color.pang_accent')).fontColor($r('app.color.pang_on_accent')).constraintSize({minHeight:S.MinTouchTarget})
          .enabled(this.ready&&!!this.objective.trim()).onClick(()=>{void this.saveGoal();})
      }
    }
  }
  @Builder private jobsSection(){
    this.title($r('app.string.desktop_jobs_title'))
    if(!this.controls.jobs.length){this.caption({value:$r('app.string.desktop_jobs_empty')})}
    ForEach(this.controls.jobs,(job:DeskJob)=>{
      Column({space:S.Sm}){
        Text(job.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        this.caption({value:this.status(job)})
        if(job.progress){this.caption({value:job.progress})}
        if(job.detail){this.caption({value:job.detail})}
      }.width('100%').padding(S.Md).alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_surface_sunken'))
        .constraintSize({minHeight:S.MinTouchTarget}).accessibilityGroup(true).accessibilityText(job.label)
        .borderRadius(R.Md).onClick(()=>this.selectJob(job.id))
      if(this.selected===job.id){
        if(this.gap){this.caption({value:$r('app.string.desktop_job_output_gap')})}
        this.caption({value:this.output||$r('app.string.desktop_job_output_empty')})
        if(job.status==='running'){
          Button($r('app.string.action_stop'))
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.miuix_error')).constraintSize({minHeight:S.MinTouchTarget})
            .enabled(this.ready).onClick(()=>{void this.client?.killJob(job.id);})
        }
      }
    },(job:DeskJob)=>renderKey(job.id,job))
  }
  @Builder private teamSection(){
    this.title($r('app.string.desktop_team_title'))
    this.toggle({label:$r('app.string.desktop_team_enable'),value:this.controls.team,pending:false,action:(enabled:boolean)=>{void this.client?.team(enabled);}})
    this.caption({value:this.controls.team?$r('app.string.desktop_team_enable_summary'):$r('app.string.desktop_team_off_summary')})
    if(this.controls.failure){this.caption({value:this.controls.failure})}
    if(this.controls.team&&!this.controls.tasks.length){this.caption({value:$r('app.string.desktop_team_empty')})}
    ForEach(this.controls.tasks,(task:DeskTask)=>{
      Column({space:S.Sm}){
        Text(task.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        this.caption({value:task.status==='completed'?$r('app.string.desktop_team_completed'):
          task.status==='in_progress'?$r('app.string.desktop_team_in_progress'):$r('app.string.desktop_team_pending')})
        if(task.owner){this.caption({value:$r('app.string.desktop_team_owner',task.owner)})}
        if(task.blockedBy.length){this.caption({value:$r('app.string.desktop_team_blocked',task.blockedBy.join(', '))})}
        if(task.description){this.caption({value:task.description})}
      }.width('100%').padding(S.Md).alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md)
    },(task:DeskTask)=>renderKey(task.id,task))
  }
  build(){
    Scroll(){
      Column({space:S.Sm}){
        if(this.error){this.caption({value:$r('app.string.desktop_err_request_failed')})}
        DesktopInspect({client:this.client,usage:this.usage,features:this.features})
        if(this.features.includes('permissions')){this.permissionSection()}
        if(this.features.includes('plan')){
          this.toggle({label:$r('app.string.desktop_plan_mode'),value:this.controls.plan,pending:this.controls.planPending,action:(on:boolean)=>{void this.client?.plan(on);}})
          this.caption({value:this.controls.planPending?$r('app.string.desktop_plan_pending'):$r('app.string.desktop_plan_mode_summary')})
          if(this.controls.planReply){this.caption({value:this.controls.planReply})}
        }
        if(this.features.includes('goal')){this.goalSection()}
        if(this.features.includes('jobs')){this.jobsSection()}
        if(this.features.includes('team')){this.teamSection()}
      }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
    }.width('100%').height('100%').align(Alignment.Top).backgroundColor($r('app.color.pang_canvas'))
  }
}

// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopSessionControls.kt @ bc97071
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { DesktopConfirmDialog } from './DesktopConfirmDialog';
import { permissionName,permissionSummary } from './DesktopPresetDialog';
import { DesktopModelPicker } from './DesktopModelPicker';
import { DeskModelState, readCatalog } from '../../../core/pang/desktop/desktopModels';
import { DesktopUsageDetails } from './DesktopUsageDetails';
import { DesktopInspect } from './DesktopInspect';
import { DeskUsage, emptyUsage } from '../../../core/pang/desktop/desktopInspect';
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { DeskControls, DeskOption, DeskJob, DeskTask, emptyControls, needsPermissionConfirmation, terminalJob, terminalClosed, sameJobRun } from '../../../core/pang/desktop/desktopControls';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaControlDefaults as C } from '../../../core/eta/tokens';
import { renderKey } from '../../../core/eta/renderKey';

interface ControlCaption {value:ResourceStr}
interface ControlToggle {label:Resource;value:boolean;pending:boolean;action:(on:boolean)=>void}
@Component
export struct DesktopControls {
  client:DesktopClient|undefined=undefined;
  @Prop modelState:DeskModelState={catalog:readCatalog(),model:null};
  @Prop @Watch('resetOutput') sessionId:string='';
  @Prop viewport:number=0;
  @Prop @Watch('observeJobs') controls:DeskControls=emptyControls();
  @Prop @Watch('observeLink') online:boolean=false;
  @Prop features:string[]=[];
  @Prop usage:DeskUsage=emptyUsage();
  @Prop @Watch('observeLink') ready:boolean=false;
  @Prop error:boolean=false;
  @Prop canRemind:boolean=false;
  @Prop reminder:boolean=false;
  @Prop canExport:boolean=false;
  @Prop canCompact:boolean=false;
  @Prop running:boolean=false;
  @State private detailTab:string='';
  chooseReminder:(on:boolean)=>void=()=>{};
  onExport:()=>void=()=>{};
  onFork:()=>void=()=>{};
  onCompact:()=>void=()=>{};
  @State private permissions:boolean=false;
  @State private editing:boolean=false;
  @State private objective:string='';
  @State private selected:string='';
  @State private output:string='';
  @State private gap:boolean=false;
  @State private logState:string='';
  private reading?:DeskJob;
  private poll:number=-1;
  private generation:number=0;
  private changeDialog:CustomDialogController|undefined;

  aboutToAppear():void{if(this.features.includes('jobs'))void this.client?.jobs();}
  aboutToDisappear():void{
    this.changeDialog?.close();this.changeDialog=undefined;
    clearTimeout(this.poll);this.generation++;
  }
  private selectPermission(value:string):void{
    if(!needsPermissionConfirmation(value)){void this.client?.permission(value);return;}
    this.confirmChange(value);
  }
  private confirmChange(preset?:string):void{
    const client=this.client,id=client?.snapshot().sessionId;
    if(!client||!id||!this.ready)return;
    // The sheet owns its confirmation. Cancelling leaves the user on the
    // same controls and cannot dismiss the sheet underneath the dialog.
    this.changeDialog=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'desktop-change',
        title:preset!==undefined?$r('app.string.desktop_permission_full_confirm_title'):$r('app.string.desktop_goal_clear_confirm_title'),
        summary:preset!==undefined?$r('app.string.desktop_permission_full_confirm_body'):$r('app.string.desktop_goal_clear_confirm_body'),
        action:preset!==undefined?$r('app.string.desktop_permission_full_confirm'):$r('app.string.desktop_goal_clear'),
        confirm:():void=>{
        if(this.client!==client||!this.ready||client.snapshot().sessionId!==id)return;
        if(preset!==undefined)void client.permission(preset,true);
        else void client.goal('clear');
      }}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.changeDialog.open();
  }
  private async saveGoal():Promise<void>{
    const action=this.controls.goal&&this.controls.goal.phase!=='complete'?'edit':'create';
    if(await this.client?.goal(action,this.objective)){this.editing=false;this.objective='';}
  }
  private resetOutput():void{
    clearTimeout(this.poll);this.generation++;
    this.reading=undefined;this.selected='';this.output='';this.gap=false;this.logState='';
  }
  private observeJobs():void{
    if(!this.reading)return;
    const job=this.controls.jobs.find(item=>item.id===this.selected);
    if(!job){this.resetOutput();return;}
    if(!sameJobRun(this.reading,job)){
      this.resetOutput();
      this.selectJob(job);
    }
  }
  private observeLink():void{
    if(!this.reading)return;
    if(!this.online){
      clearTimeout(this.poll);this.generation++;
      this.logState='offline';
    }else if(this.logState==='offline'&&this.ready){
      void this.client?.jobs();
      this.retryOutput();
    }
  }
  private selectJob(job:DeskJob):void{
    const collapse=this.selected===job.id;
    this.resetOutput();
    if(collapse)return;
    this.reading=job;this.selected=job.id;
    this.retryOutput();
  }
  private retryOutput():void{
    if(!this.reading)return;
    if(!this.online){this.logState='offline';return;}
    clearTimeout(this.poll);this.generation++;
    this.output='';this.gap=false;this.logState='loading';
    void this.readOutput(this.selected,this.generation);
  }
  private async readOutput(id:string,generation:number,from?:number):Promise<void>{
    const page=await this.client?.jobOutput(id,from);
    if(generation!==this.generation||!this.reading||id!==this.selected)return;
    if(!page){this.logState=this.online?'failed':'offline';return;}
    this.logState='ready';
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
        .backgroundColor($r('app.color.miuix_secondary_variant')).borderRadius(C.SwitchHeight/2)
        .enabled(this.ready&&!model.pending).accessibilityText(model.label).onChange(model.action)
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
          Text(permissionName(option)).fontSize(T.Body).fontColor(option.value===this.controls.permission?$r('app.color.pang_accent'):$r('app.color.pang_text_primary'))
          if(option.name&&option.name!==option.value){
            Text(option.name).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).hitTestBehavior(HitTestMode.None)
          }
          if(permissionSummary(option)){
            Text(permissionSummary(option)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).hitTestBehavior(HitTestMode.None)
          }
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
          .onClick(()=>this.confirmChange())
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
  private countJobs(active:boolean):number{
    return this.controls.jobs.filter(item=>(item.status==='running')===active).length;
  }
  @Builder private jobsSection(){
    this.title($r('app.string.desktop_jobs_title'))
    if(this.countJobs(true)){this.caption({value:$r('app.string.desktop_jobs_running',this.countJobs(true))})}
    if(this.countJobs(false)){this.caption({value:$r('app.string.desktop_jobs_finished',this.countJobs(false))})}
    if(!this.controls.jobs.length){this.caption({value:$r('app.string.desktop_jobs_empty')})}
    ForEach(this.controls.jobs,(job:DeskJob)=>{
      Column({space:S.Sm}){
        Text(job.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        this.caption({value:this.status(job)})
        if(job.progress){this.caption({value:job.progress})}
        if(job.detail){this.caption({value:job.detail})}
      }.width('100%').padding(S.Md).alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_surface_sunken'))
        .constraintSize({minHeight:S.MinTouchTarget}).accessibilityGroup(true).accessibilityText(job.label)
        .borderRadius(R.Md).onClick(()=>this.selectJob(job))
      if(this.selected===job.id){
        if(terminalClosed(job)){this.caption({value:$r('app.string.terminal_session_closed')})}
        if(this.gap){this.caption({value:$r('app.string.desktop_job_output_gap')})}
        if(this.output&&(this.output.trim()||!terminalJob(job))){this.caption({value:this.output})}
        else if(this.logState==='ready'){
          this.caption({value:terminalJob(job)?$r('app.string.terminal_daemon_logs_empty'):$r('app.string.desktop_job_output_empty')})
        }
        if(this.logState==='loading'){this.caption({value:$r('app.string.desktop_loading')})}
        if(this.logState==='failed'||this.logState==='offline'){
          this.caption({value:this.logState==='failed'?$r('app.string.desktop_err_request_failed'):
            (terminalJob(job)?$r('app.string.terminal_session_restarted'):$r('app.string.desktop_err_disconnected'))})
          Button($r('app.string.desktop_retry')).id('desktop-job-log-retry').constraintSize({minHeight:S.MinTouchTarget})
            .onClick(()=>{if(this.online)this.retryOutput();else this.client?.reconnect();})
        }
        if(job.status==='running'){
          Button($r('app.string.action_stop'))
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.miuix_error')).constraintSize({minHeight:S.MinTouchTarget})
            .enabled(this.ready).onClick(()=>{void this.client?.killJob(job.id);})
        }
      }
    },(job:DeskJob)=>renderKey(job.id,job))
  }
  private teamSummary():Resource{
    if(!this.controls.team)return $r('app.string.desktop_team_off');
    if(!this.controls.tasks.length)return $r('app.string.desktop_team_on_empty');
    return $r('app.string.desktop_team_counts',this.controls.tasks.filter(t=>t.status==='completed').length,this.controls.tasks.length);
  }
  @Builder private teamSection(){
    Row({space:S.Sm}){
      Text($r('app.string.desktop_team_title')).layoutWeight(1).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      Text(this.teamSummary()).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).id('desktop-team-counts')
    }.width('100%').padding({top:S.Md})
    this.toggle({label:$r('app.string.desktop_team_enable'),value:this.controls.team,pending:false,action:(enabled:boolean)=>{void this.client?.team(enabled);}})
    this.caption({value:this.controls.team?$r('app.string.desktop_team_enable_summary'):$r('app.string.desktop_team_off_summary')})
    if(this.controls.failure){this.caption({value:this.controls.failure})}
    if(this.controls.team&&!this.controls.tasks.length){this.caption({value:$r('app.string.desktop_team_empty')})}
    ForEach(this.controls.tasks,(task:DeskTask)=>{
      Column({space:S.Sm}){
        Row({space:S.Sm}){
          Circle().width(8).height(8).fill(task.status==='completed'?$r('app.color.pang_success'):task.status==='in_progress'?
            $r('app.color.pang_accent'):task.ready?$r('app.color.pang_attention'):$r('app.color.pang_text_tertiary'))
          Text(task.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        }.width('100%')
        this.caption({value:task.status==='completed'?$r('app.string.desktop_team_completed'):
          task.status==='in_progress'?$r('app.string.desktop_team_in_progress'):$r('app.string.desktop_team_pending')})
        if(task.owner){this.caption({value:$r('app.string.desktop_team_owner',task.owner)})}
        if(task.blockedBy.length){this.caption({value:$r('app.string.desktop_team_blocked',task.blockedBy.join(', '))})}
        if(task.description){this.caption({value:task.description})}
      }.width('100%').padding(S.Md).alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md)
    },(task:DeskTask)=>renderKey(task.id,task))
  }
  @Builder private notifications(){
    EtaSwitchPreference({controlId:'desktop-session-remind',title:$r('app.string.desktop_session_remind'),
      summary:$r('app.string.desktop_session_remind_summary'),checked:this.reminder,isEnabled:this.ready,
      onCheckedChange:(on:boolean)=>this.chooseReminder(on)})
  }
  @Builder private actions(){
    if(this.features.includes('fork')){
      EtaArrowPreference({controlId:'desktop-fork',title:$r('app.string.desktop_action_branch_latest'),
        summary:$r('app.string.desktop_action_branch_latest_summary'),isEnabled:this.ready,onAction:()=>this.onFork()})
    }
    if(this.canCompact){
      if(this.features.includes('fork')){EtaPreferenceDivider({hasLeading:false})}
      EtaArrowPreference({controlId:'desktop-compact',title:$r('app.string.desktop_action_compact'),
        summary:$r('app.string.desktop_action_compact_summary'),isEnabled:this.ready&&!this.running,onAction:()=>this.onCompact()})
    }
    if(this.canExport){
      if(this.features.includes('fork')||this.canCompact){EtaPreferenceDivider({hasLeading:false})}
      EtaArrowPreference({controlId:'desktop-export',title:$r('app.string.desktop_action_export'),
        summary:$r('app.string.desktop_action_export_summary'),isEnabled:this.ready,onAction:()=>this.onExport()})
    }
  }
  build(){
    Scroll(){
      Column({space:S.Sm}){
        if(this.error){this.caption({value:$r('app.string.desktop_err_request_failed')})}
        DesktopInspect({client:this.client,usage:this.usage,features:this.features,running:this.running,
          selectTab:(part:string)=>{this.detailTab=part;}})
        if(this.sessionId&&this.modelState.catalog.groups.length){
          DesktopModelPicker({client:this.client,ready:this.ready,sessionId:this.sessionId,state:this.modelState})
        }
        if(this.features.includes('permissions')){this.permissionSection()}
        if(this.features.includes('plan')){
          this.toggle({label:$r('app.string.desktop_plan_mode'),value:this.controls.plan,pending:this.controls.planPending,action:(on:boolean)=>{void this.client?.plan(on);}})
          this.caption({value:this.controls.planPending?$r('app.string.desktop_plan_pending'):$r('app.string.desktop_plan_mode_summary')})
          if(this.controls.planReply){this.caption({value:this.controls.planReply})}
        }
        if(this.features.includes('goal')){this.goalSection()}
        if(this.features.includes('jobs')){this.jobsSection()}
        if(this.features.includes('team')&&(!this.detailTab||this.detailTab==='team')){this.teamSection()}
        if(this.sessionId&&this.canRemind){EtaPreferenceGroup({content:()=>{this.notifications()}})}
        if(this.sessionId&&(this.features.includes('fork')||this.canCompact||this.canExport)){
          EtaPreferenceGroup({content:()=>{this.actions()}})
        }
        DesktopUsageDetails({usage:this.usage})
      }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({maxHeight:this.viewport>0?this.viewport*0.8:undefined}).align(Alignment.Top).backgroundColor($r('app.color.pang_canvas'))
  }
}

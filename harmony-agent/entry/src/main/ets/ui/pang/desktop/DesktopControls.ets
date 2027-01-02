import { desktopBodyLimit } from '../../../core/pang/desktop/desktopSheet';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopSessionControls.kt @ bc97071
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { DesktopConfirmDialog } from './DesktopConfirmDialog';
import { permissionName,permissionSummary } from './DesktopPresetDialog';
import { goalPhase } from './DesktopModeStrip';
import { DesktopModelPicker } from './DesktopModelPicker';
import { DeskModelState, readCatalog } from '../../../core/pang/desktop/desktopModels';
import { DesktopUsageDetails } from './DesktopUsageDetails';
import { DesktopInspect } from './DesktopInspect';
import { DeskUsage, emptyUsage } from '../../../core/pang/desktop/desktopInspect';
import { DesktopRead } from '../../../core/pang/desktop/desktopRead';
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { DeskControls, DeskOption, DeskJob, DeskTask, emptyControls, needsPermissionConfirmation, terminalJob, terminalClosed, sameJobRun, jobResult, activeJob, appendJobLog, desktopOverview } from '../../../core/pang/desktop/desktopControls';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaControlDefaults as C } from '../../../core/eta/tokens';
import { renderKey } from '../../../core/eta/renderKey';

interface ControlCaption {value:ResourceStr}
interface ControlToggle {label:Resource;summary?:Resource;value:boolean;pending:boolean;action:(on:boolean)=>void}
@Component
export struct DesktopControls {
  client:DesktopClient|undefined=undefined;
  @Prop modelState:DeskModelState={catalog:readCatalog(),model:null};
  @Prop @Watch('resetOutput') sessionId:string='';
  @Prop viewport:number=0;
  @Prop sheetHeight:number=0;
  @Prop panel:string='';
  close:()=>void=()=>{};
  private logs:Scroller=new Scroller();
  private follow:boolean=true;
  @State private stopping:boolean=false;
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
  @State private permissionLoading:boolean=false;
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

  private foreground=true;
  private releaseForeground?:()=>void;
  private logRead?:DesktopRead;
  private nextByte?:number;
  private cancelPoll():void{
    clearTimeout(this.poll);this.generation++;this.logRead?.cancel();this.logRead=undefined;
  }
  aboutToAppear():void{
    this.releaseForeground=this.client?.observeForeground((active:boolean)=>{
      this.foreground=active;
      if(!active){this.cancelPoll();return;}
      if(this.panel!=='goal'&&this.features.includes('jobs'))void this.client?.jobs();
      if(this.reading&&this.online)this.retryOutput();
    });
  }
  aboutToDisappear():void{
    this.changeDialog?.close();this.changeDialog=undefined;
    this.releaseForeground?.();this.cancelPoll();
  }
  private async permissionCatalog():Promise<void>{
    if(this.permissionLoading)return;
    this.permissionLoading=true;
    try{await this.client?.permissions();}
    finally{this.permissionLoading=false;}
  }
  private async changePermission(value:string,confirmed:boolean=false):Promise<void>{
    if(!this.ready||this.permissionLoading)return;
    if(await this.client?.permission(value,confirmed)&&this.panel==='permissions')this.close();
  }
  private selectPermission(value:string):void{
    if(!needsPermissionConfirmation(value)){void this.changePermission(value);return;}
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
        if(preset!==undefined)void this.changePermission(preset,true);
        else void client.goal('clear').then((ok:boolean)=>{if(ok&&this.panel==='goal')this.close();});
      }}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.changeDialog.open();
  }
  private async saveGoal():Promise<void>{
    const action=this.controls.goal&&this.controls.goal.phase!=='complete'?'edit':'create';
    const close=this.panel==='goal'&&!this.controls.goal;
    if(await this.client?.goal(action,this.objective)){this.editing=false;this.objective='';if(close)this.close();}
  }
  private resetOutput():void{
    this.cancelPoll();this.nextByte=undefined;
    this.follow=true;this.stopping=false;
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
      this.cancelPoll();
      this.logState='offline';
    }else if(this.foreground&&this.logState==='offline'&&this.ready){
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
    if(!this.foreground)return;
    this.cancelPoll();
    if(this.nextByte===undefined){this.output='';this.gap=false;this.logState='loading';}
    void this.readOutput(this.selected,this.generation,this.nextByte);
  }
  private async readOutput(id:string,generation:number,from?:number):Promise<void>{
    if(!this.foreground||generation!==this.generation)return;
    this.logRead=new DesktopRead();
    const page=await this.client?.jobOutput(id,from,this.logRead);
    if(generation!==this.generation||!this.reading||id!==this.selected)return;
    if(!page){this.logState=this.online?'failed':'offline';return;}
    this.nextByte=page.next;this.logState='ready';
    const tail=appendJobLog({text:this.output,gap:this.gap},page);
    this.gap=tail.gap;
    this.output=tail.text;
    if(this.panel==='jobs'&&this.follow){
      setTimeout(()=>{if(this.generation===generation)this.logs.scrollEdge(Edge.Bottom);},0);
    }
    if(page.running)this.poll=setTimeout(()=>{void this.readOutput(id,generation,page.next);},1000);
  }
  private async stopJob(job:DeskJob):Promise<void>{
    if(!this.ready||this.stopping||job.status!=='running'||
      !sameJobRun(job,this.client?.snapshot().controls.jobs.find(item=>item.id===job.id)))return;
    const generation=this.generation;
    this.stopping=true;
    try{await this.client?.killJob(job.id);}
    finally{if(this.generation===generation)this.stopping=false;}
  }
  private listedJobs():DeskJob[]{
    const rows=this.controls.jobs.slice().reverse();
    return this.panel==='jobs'&&this.selected?rows.filter(job=>job.id===this.selected):rows;
  }
  private status(job:DeskJob):ResourceStr{
    if(job.status==='running')return job.progress.trim()||$r('app.string.desktop_job_running');
    if(job.status==='stopping')return $r('app.string.desktop_job_stopping');
    if(job.status==='failed')return job.detail.trim()||$r('app.string.desktop_job_failed');
    if(job.status==='killed')return $r('app.string.desktop_job_killed');
    if(job.status!=='completed'&&job.exit===undefined)return job.status;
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
    Row({space:model.summary?12:0}){
      Column({space:2}){
        Text(model.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        if(model.summary){Text(model.summary).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))}
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
        .id(model.summary?'desktop-plan-label':'')
        .onClick(()=>{if(this.ready&&!model.pending)model.action(!model.value);})
      Toggle({type:ToggleType.Switch,isOn:model.value})
        .width(model.summary?48:C.SwitchWidth).height(model.summary?28:C.SwitchHeight).margin(0)
        .responseRegion({x:model.summary?0:(C.SwitchWidth-S.MinTouchTarget)/2,y:((model.summary?28:C.SwitchHeight)-S.MinTouchTarget)/2,
          width:S.MinTouchTarget,height:S.MinTouchTarget})
        .selectedColor($r('app.color.eta_status_success')).switchPointColor(Color.White)
        .backgroundColor($r('app.color.miuix_secondary_variant')).borderRadius(model.summary?14:C.SwitchHeight/2)
        .enabled(this.ready&&!model.pending).accessibilityText(model.label).onChange(model.action)
    }.width('100%').constraintSize({minHeight:model.summary?64:S.MinTouchTarget})
      .padding(model.summary?{left:16,right:16,top:10,bottom:12}:0)
  }
  @Builder private permissionSection(){
    if(this.panel!=='permissions'){this.title($r('app.string.desktop_permission_title'))}
    this.caption({value:$r('app.string.desktop_permission_dialog_summary')})
    if(this.panel!=='permissions'){
      Button(this.controls.permission||$r('app.string.desktop_permission_title')).id('desktop-permission')
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .enabled(this.ready)
      .onClick(()=>{this.permissions=!this.permissions;if(this.permissions)void this.permissionCatalog();})
    }
    if(this.permissionLoading){
      LoadingProgress().width(24).height(24).alignSelf(ItemAlign.Center)
    }else if(this.permissions||this.panel==='permissions'){
      if(!this.controls.permissions.length){
        this.caption({value:$r('app.string.desktop_permission_unavailable')})
        Button($r('app.string.desktop_retry')).id('desktop-permission-retry').enabled(this.ready)
          .onClick(()=>{void this.permissionCatalog();})
      }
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
  @Builder private goalAction(label:Resource,action:string,ghost:boolean=false){
    Button({type:ButtonType.Capsule}){
      Text(label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary')).padding({top:8,bottom:8})
    }.layoutWeight(1).constraintSize({minHeight:34}).height('auto').padding(0).backgroundColor(ghost?Color.Transparent:$r('app.color.pang_control_fill'))
      .enabled(this.ready).onClick(()=>{
        if(action==='clear')this.confirmChange();
        else if(action==='edit'){this.editing=true;this.objective=this.controls.goal?.objective||'';}
        else void this.client?.goal(action);
      })
  }
  @Builder private goalSection(){
    if(this.panel!=='goal'){this.title($r('app.string.desktop_goal_title'))}
    if(this.controls.goal&&!this.editing){
      Column({space:4}){
        Text(this.controls.goal.objective).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        Row({space:4}){
          Text(goalPhase(this.controls.goal.phase)).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
          if(this.controls.goal.maxRounds>0){
            Text('·').fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
            Text($r('app.string.desktop_goal_rounds',this.controls.goal.rounds,this.controls.goal.maxRounds))
              .fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
          }
        }.width('100%')
        if(this.controls.goal.reason){this.caption({value:this.controls.goal.reason})}
      }.width('100%').constraintSize({minHeight:67}).justifyContent(FlexAlign.Center).alignItems(HorizontalAlign.Start).padding(12).borderRadius(R.Md).backgroundColor($r('app.color.pang_surface_sunken'))
      if(this.controls.goal.phase!=='complete'){
        Row({space:8}){
          if(this.controls.goal.phase==='active'){this.goalAction($r('app.string.desktop_goal_pause'),'pause')}
          else if(this.controls.goal.phase==='paused'||this.controls.goal.phase==='blocked'){
            this.goalAction($r('app.string.desktop_goal_resume'),'resume')
          }
          this.goalAction($r('app.string.desktop_goal_mark_complete'),'complete')
        }.width('100%')
      }
      Row({space:8}){
        this.goalAction($r('app.string.desktop_goal_edit'),'edit',true)
        this.goalAction($r('app.string.desktop_goal_clear'),'clear',true)
      }.width('100%')
    }else{
      if(!this.controls.goal){
        Text($r('app.string.desktop_goal_summary')).width('100%').textAlign(TextAlign.Center)
          .fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      }
      TextArea({text:this.objective,placeholder:$r('app.string.desktop_goal_hint')}).id('desktop-goal-input')
        .constraintSize({minHeight:52}).backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md)
        .accessibilityText($r('app.string.desktop_goal_hint')).onChange((text:string)=>{this.objective=text;})
      Row({space:8}){
        if(this.editing){Button($r('app.string.action_cancel')).layoutWeight(1)
          .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
          .onClick(()=>{this.editing=false;this.objective='';})}
        Button(this.controls.goal&&this.controls.goal.phase!=='complete'?$r('app.string.action_save'):$r('app.string.desktop_goal_set'))
          .layoutWeight(1).backgroundColor(this.objective.trim()?$r('app.color.pang_accent'):$r('app.color.pang_control_fill'))
          .fontColor(this.objective.trim()?$r('app.color.pang_on_accent'):$r('app.color.pang_text_secondary'))
          .constraintSize({minHeight:S.MinTouchTarget}).enabled(this.ready&&!!this.objective.trim()).onClick(()=>{void this.saveGoal();})
      }.width('100%')
    }
  }
  private countJobs(active:boolean):number{
    return this.controls.jobs.filter(item=>activeJob(item)===active).length;
  }
  @Builder private jobStatus(job:DeskJob){
    if(jobResult(job)==='running'){
      LoadingProgress().width(16).height(16).color($r('app.color.pang_accent'))
    }else if(jobResult(job)==='paused'){
      Image($r('app.media.ic_rounded_pause')).width(16).height(16).padding(2)
        .fillColor($r('app.color.pang_text_secondary')).borderRadius(8)
        .border({width:1.5,color:$r('app.color.pang_text_secondary')})
    }else{
      Image(jobResult(job)==='failed'?$r('app.media.ic_rounded_close'):$r('app.media.ic_rounded_check'))
        .width(16).height(16).padding(2).fillColor($r('app.color.pang_on_accent')).borderRadius(8)
        .backgroundColor(jobResult(job)==='failed'?$r('app.color.miuix_error'):$r('app.color.pang_success'))
    }
  }
  @Builder private jobRow(job:DeskJob){
    Row({space:12}){
      this.jobStatus(job)
      Column({space:2}){
        Text(job.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).maxLines(2)
          .textOverflow({overflow:TextOverflow.Ellipsis})
        Text(this.status(job)).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({minHeight:56}).padding({left:16,right:16,top:10,bottom:10})
      .borderRadius(R.Md).accessibilityGroup(true).accessibilityText(job.label)
      .id('desktop-job-'+job.id).onClick(()=>this.selectJob(job))
  }
  @Builder private outputContent(job:DeskJob){
    if(terminalClosed(job)){this.caption({value:$r('app.string.terminal_session_closed')})}
    if(this.gap){this.caption({value:$r('app.string.desktop_job_output_gap')})}
    if(this.output&&(this.output.trim()||!terminalJob(job))){
      Text(this.output).width('100%').fontFamily('monospace').fontSize(T.Mono)
        .fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp)
    }else if(this.logState==='ready'){
      this.caption({value:terminalJob(job)?$r('app.string.terminal_daemon_logs_empty'):$r('app.string.desktop_job_output_empty')})
    }
    if(this.logState==='loading'){this.caption({value:$r('app.string.desktop_loading')})}
    if(this.logState==='failed'||this.logState==='offline'){
      this.caption({value:this.logState==='failed'?$r('app.string.desktop_err_request_failed'):
        (terminalJob(job)?$r('app.string.terminal_session_restarted'):$r('app.string.desktop_err_disconnected'))})
      Button($r('app.string.desktop_retry')).id('desktop-job-log-retry').constraintSize({minHeight:S.MinTouchTarget})
        .onClick(()=>{if(this.online)this.retryOutput();else this.client?.reconnect();})
    }
  }
  @Builder private jobActions(job:DeskJob){
    Row({space:8}){
      if(this.panel==='jobs'){
        Button($r('app.string.desktop_jobs_back')).id('desktop-jobs-back').layoutWeight(1)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
          .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>this.resetOutput())
      }
      if(activeJob(job)){
        Button($r('app.string.action_stop')).id('desktop-stop-job').layoutWeight(1)
          .backgroundColor($r('app.color.miuix_error')).fontColor($r('app.color.pang_on_accent')).constraintSize({minHeight:S.MinTouchTarget})
          .enabled(this.ready&&!this.stopping&&job.status==='running').onClick(()=>{void this.stopJob(job);})
      }
    }.width('100%')
  }
  @Builder private jobsSection(){
    if(this.panel!=='jobs'){
      this.title($r('app.string.desktop_jobs_title'))
      if(this.countJobs(true)){this.caption({value:$r('app.string.desktop_jobs_running',this.countJobs(true))})}
      if(this.countJobs(false)){this.caption({value:$r('app.string.desktop_jobs_finished',this.countJobs(false))})}
    }
    if(!this.controls.jobs.length){this.caption({value:$r('app.string.desktop_jobs_empty')})}
    ForEach(this.listedJobs(),(job:DeskJob)=>{
      this.jobRow(job)
      if(this.selected===job.id){
        if(this.panel==='jobs'){
          Scroll(this.logs){
            Column({space:8}){this.outputContent(job)}.width('100%').alignItems(HorizontalAlign.Start).padding(10)
          }.width('100%').constraintSize({minHeight:120,maxHeight:380}).align(Alignment.TopStart)
            .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md)
            .onDidScroll(()=>{this.follow=this.logs.isAtEnd();})
        }else{this.outputContent(job)}
        if(this.panel==='jobs'||activeJob(job)){this.jobActions(job)}
      }
    },(job:DeskJob)=>renderKey(job.id,job))
  }
  @Builder private panelTitle(){
    Column(){
      Row().width(40).height(4).borderRadius(2).backgroundColor($r('app.color.pang_outline')).margin({top:9,bottom:7})
      Stack({alignContent:Alignment.End}){
        Text(this.panel==='jobs'?$r('app.string.desktop_jobs_title'):this.panel==='goal'?$r('app.string.desktop_goal_title'):
          this.panel==='permissions'?$r('app.string.desktop_permission_title'):$r('app.string.desktop_session_settings'))
          .width('100%').textAlign(TextAlign.Center).fontSize(T.Body).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).padding({left:48,right:48})
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_symbol_close')).width(14).height(14).fillColor($r('app.color.pang_text_secondary'))
        }.width(30).height(30).padding(0).margin({right:6}).backgroundColor($r('app.color.pang_control_fill'))
          .responseRegion({x:-9,y:-9,width:48,height:48}).accessibilityText($r('app.string.action_close'))
          .id('desktop-panel-close').onClick(this.close)
      }.width('100%').constraintSize({minHeight:52})
    }.width('100%').padding({left:16,right:16,bottom:12.5})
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
  private overview():boolean{return !!this.sessionId&&desktopOverview(this.modelState.catalog.groups.length,this.features);}
  private permissionLabel():ResourceStr{
    const value=this.controls.permission;
    if(!value)return $r('app.string.desktop_permission_unavailable');
    const current=this.controls.permissions.find(item=>item.value===value);
    return permissionName(current||{value,name:value,description:''});
  }
  @Builder private controlRows(){
    Column(){
      if(this.features.includes('permissions')){
        EtaArrowPreference({controlId:'desktop-permission-open',title:$r('app.string.desktop_permission_title'),
          summary:this.permissionLabel(),isEnabled:this.ready,onAction:()=>{this.panel='permissions';void this.permissionCatalog();}})
      }
      if(this.features.includes('plan')){
        this.toggle({label:$r('app.string.desktop_plan_mode'),value:this.controls.plan,pending:this.controls.planPending,
          summary:this.controls.planPending?$r('app.string.desktop_plan_pending'):$r('app.string.desktop_plan_mode_summary'),
          action:(on:boolean)=>{void this.client?.plan(on);}})
        if(this.controls.planReply){this.caption({value:this.controls.planReply})}
      }
      if(this.features.includes('goal')){
        EtaArrowPreference({controlId:'desktop-goal-open',title:$r('app.string.desktop_goal_title'),
          summary:this.controls.goal?.objective||$r('app.string.desktop_goal_none'),isEnabled:this.ready,
          onAction:()=>{this.panel='goal';}})
      }
      if(this.features.includes('jobs')&&this.controls.jobs.length){
        EtaArrowPreference({controlId:'desktop-jobs-open',title:$r('app.string.desktop_jobs_title'),
          summary:this.countJobs(true)?$r('app.string.desktop_jobs_running',this.countJobs(true)):
            $r('app.string.desktop_jobs_finished',this.controls.jobs.length),
          onAction:()=>{this.panel='jobs';void this.client?.jobs();}})
      }
    }.width('100%').alignItems(HorizontalAlign.Start).borderRadius(R.Lg)
      .backgroundColor($r('app.color.miuix_surface_container'))
  }
  @Builder private settings(){
    Scroll(){
      Column({space:S.Sm}){
        if(this.error){this.caption({value:$r('app.string.desktop_err_request_failed')})}
        DesktopInspect({client:this.client,usage:this.usage,features:this.features,running:this.running,
          selectTab:(part:string)=>{this.detailTab=part;}})
          .padding({left:this.overview()?16:0,right:this.overview()?16:0})
        if(this.sessionId&&this.modelState.catalog.groups.length){
          DesktopModelPicker({overview:this.overview(),client:this.client,ready:this.ready,sessionId:this.sessionId,state:this.modelState})
        }else if(this.sessionId&&this.modelState.catalog.checked){
          Text($r('app.string.desktop_model_empty_catalog')).id('desktop-model-empty')
            .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
            .padding({left:this.overview()?16:0,right:this.overview()?16:0,top:8,bottom:8})
        }
        if(this.overview()){
          this.controlRows()
        }else{
          if(this.features.includes('permissions')){this.permissionSection()}
          if(this.features.includes('plan')){
            this.toggle({label:$r('app.string.desktop_plan_mode'),value:this.controls.plan,pending:this.controls.planPending,action:(on:boolean)=>{void this.client?.plan(on);}})
            this.caption({value:this.controls.planPending?$r('app.string.desktop_plan_pending'):$r('app.string.desktop_plan_mode_summary')})
            if(this.controls.planReply){this.caption({value:this.controls.planReply})}
          }
          if(this.features.includes('goal')){this.goalSection()}
          if(this.features.includes('jobs')){this.jobsSection()}
        }
        if(this.features.includes('team')&&(!this.detailTab||this.detailTab==='team')){this.teamSection()}
        if(this.sessionId&&this.canRemind){EtaPreferenceGroup({content:()=>{this.notifications()}})}
        if(this.sessionId&&(this.features.includes('fork')||this.canCompact||this.canExport)){
          EtaPreferenceGroup({content:()=>{this.actions()}})
        }
        // EtaSheet inner inset + list bottom + ghost button margin. The
        // 48vp ArkUI button already contributes 2vp on either side of 44dp.
        DesktopUsageDetails({usage:this.usage})
      }.width('100%').padding({left:16,right:16,top:this.overview()?0:16,bottom:this.overview()?38:16}).alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({maxHeight:desktopBodyLimit(this.viewport,this.sheetHeight)}).align(Alignment.Top).backgroundColor(this.overview()?$r('app.color.pang_surface'):$r('app.color.pang_canvas'))
  }
  build(){
    Column(){
      if(this.panel||this.overview()){
        Column(){
          this.panelTitle()
          if(!this.panel){this.settings()}
          else{
            Scroll(){
              Column({space:this.panel==='goal'?12:this.selected?10:0}){
                if(this.error){this.caption({value:$r('app.string.desktop_err_request_failed')})}
                if(this.panel==='jobs'){this.jobsSection()}
                else if(this.panel==='permissions'){this.permissionSection()}
                else{this.goalSection()}
              }.width('100%').alignItems(HorizontalAlign.Start).padding({left:16,right:16,bottom:16})
            }.width('100%').align(Alignment.Top).constraintSize({maxHeight:Math.min(520,desktopBodyLimit(this.viewport,this.sheetHeight)??520)})
          }
        }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(28).clip(true)
      }else{
        this.settings()
      }
    }.width('100%').padding({left:this.panel||this.overview()?8:0,right:this.panel||this.overview()?8:0,bottom:this.panel||this.overview()?8:0})
  }
}

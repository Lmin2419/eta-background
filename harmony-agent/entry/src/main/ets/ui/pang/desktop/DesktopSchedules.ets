// Ported from Android ui/screens/desktop/DesktopSchedulesScreen.kt @ bc97071
import { DesktopClient, DeskState, emptyDesk } from '../../../core/pang/desktop/desktopClient';
import { DeskDelivery, DeskDraft, DeskSchedule, scheduleDraft, weekdayName } from '../../../core/pang/desktop/desktopSchedules';
import { DesktopReferenceRow, DesktopReferenceWorkspace, referenceListed } from '../../../core/pang/desktop/desktopReference';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';

@Component
export struct DesktopSchedules {
  client:DesktopClient|undefined=undefined;
  open:(id:string)=>void=()=>{};
  @Prop desk:DeskState=emptyDesk();
  @State private editing:boolean=false;
  @State private draft:DeskDraft=scheduleDraft();
  @State private issue:string='';
  @State private historyId:string='';
  @State private deliveries:DeskDelivery[]=[];
  @State private loading:boolean=false;
  @State private pruned:boolean=false;
  @State private next:string='';
  private original:DeskSchedule|undefined=undefined;
  private request:number=0;
  private days:number[]=[1,2,3,4,5,6,7];
  private get reminders():boolean{return this.desk.features.includes('schedule-reminders');}
  private get ready():boolean{return this.desk.online&&!this.desk.pending;}
  private rows():DesktopReferenceRow[]{return this.desk.rows.filter(referenceListed);}
  private begin(item?:DeskSchedule):void{
    this.original=item;this.draft=scheduleDraft(item,this.reminders);this.issue='';this.editing=true;
  }
  private async save():Promise<void>{
    this.issue=await this.client?.saveSchedule(this.draft,this.original)||'';
    if(!this.issue)this.editing=false;
  }
  private remove(item:DeskSchedule):void{
    this.getUIContext().showAlertDialog({title:$r('app.string.desktop_schedule_delete_title'),message:$r('app.string.desktop_schedule_delete_body'),
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_delete'),fontColor:$r('app.color.miuix_error'),
        action:()=>{void this.client?.scheduleAction(item,'delete');}}});
  }
  private async history(id:string,more:boolean=false):Promise<void>{
    const version=++this.request;
    if(!more){this.deliveries=[];this.next='';this.pruned=false;this.historyId=this.historyId===id?'':id;}
    if(!this.historyId){this.loading=false;return;}
    this.loading=true;
    const data=await this.client?.historyPage(id,this.next);
    if(version!==this.request)return;
    this.loading=false;
    if(!data)return;
    this.deliveries=this.deliveries.concat(data.items);
    this.pruned=data.pruned;this.next=data.next;
  }
  private problem(key:string):ResourceStr{
    if(key==='title')return $r('app.string.desktop_schedule_problem_title');
    if(key==='prompt')return $r('app.string.desktop_schedule_problem_prompt');
    if(key==='time')return $r('app.string.desktop_schedule_problem_time');
    if(key==='weekdays')return $r('app.string.desktop_schedule_problem_weekdays');
    if(key==='session')return $r('app.string.desktop_schedule_problem_session');
    if(key==='interval')return $r('app.string.desktop_schedule_problem_interval');
    if(key==='date')return $r('app.string.desktop_schedule_problem_date');
    if(key==='past')return $r('app.string.desktop_schedule_problem_past');
    if(key==='cron')return $r('app.string.desktop_schedule_problem_cron');
    if(key==='conflict')return $r('app.string.desktop_error_conflict');
    if(key==='busy')return $r('app.string.desktop_schedule_busy');
    return $r('app.string.desktop_err_request_failed');
  }
  private toggle(day:number):void{
    this.draft.weekdays=this.draft.weekdays.includes(day)?this.draft.weekdays.filter((d:number)=>d!==day):this.draft.weekdays.concat(day);
  }
  private weekday(day:number):string{
    return weekdayName(day);
  }
  private moment(stamp:string):string{return new Date(stamp).toLocaleString();}
  private rule(item:DeskSchedule):ResourceStr{
    if(item.kind==='daily')return $r('app.string.desktop_schedule_rule_daily',item.time);
    if(item.kind==='weekly')return $r('app.string.desktop_schedule_rule_weekly',item.weekdays.map((day:number)=>this.weekday(day)).join(', '),item.time);
    if(item.kind==='cron')return $r('app.string.desktop_schedule_rule_cron',item.expression);
    if(item.kind==='every')return Math.floor(item.every/60)+' '+this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.desktop_schedule_unit_minutes').id);
    if(item.kind==='rrule')return item.expression||$r('app.string.desktop_schedule_rule_custom');
    return $r('app.string.desktop_schedule_rule_once');
  }
  private target(item:DeskSchedule):ResourceStr{
    if(item.target==='new')return $r('app.string.desktop_schedule_target_new');
    if(item.target==='session'){
      const row=this.desk.rows.find((r:DesktopReferenceRow)=>r.id===item.sessionId);
      return row?.title?$r('app.string.desktop_schedule_target_session_named',row.title):$r('app.string.desktop_schedule_target_session');
    }
    return $r('app.string.desktop_schedule_target_new_once');
  }
  @Builder private caption(label:ResourceStr){
    Text(label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp)
  }
  @Builder private choice(label:ResourceStr,on:boolean,choose:()=>void){
    Button(label).height(S.MinTouchTarget).fontSize(T.Footnote).margin(2)
      .backgroundColor(on?$r('app.color.pang_accent'):$r('app.color.pang_surface_sunken'))
      .fontColor(on?Color.White:$r('app.color.pang_text_primary')).onClick(choose)
  }
  @Builder private timing(){
    this.caption($r('app.string.desktop_schedule_when'))
    Flex({wrap:FlexWrap.Wrap}){
      this.choice($r('app.string.desktop_schedule_kind_daily'),this.draft.kind==='daily',()=>{this.draft.kind='daily';})
      this.choice($r('app.string.desktop_schedule_kind_weekly'),this.draft.kind==='weekly',()=>{this.draft.kind='weekly';})
      this.choice($r('app.string.desktop_schedule_kind_every'),this.draft.kind==='every',()=>{this.draft.kind='every';})
      this.choice($r('app.string.desktop_schedule_kind_once'),this.draft.kind==='at',()=>{this.draft.kind='at';})
      this.choice($r('app.string.desktop_schedule_kind_cron'),this.draft.kind==='cron',()=>{this.draft.kind='cron';})
    }
    if(this.draft.kind==='at'){
      TextInput({text:this.draft.date,placeholder:'YYYY-MM-DD'}).onChange((v:string)=>{this.draft.date=v;})
    }
    if(this.draft.kind==='weekly'){
      Flex({wrap:FlexWrap.Wrap}){
        ForEach(this.days,(day:number)=>{
          this.choice(this.weekday(day),this.draft.weekdays.includes(day),()=>this.toggle(day))
        },(day:number)=>day.toString())
      }
    }
    if(this.draft.kind==='every'){
      TextInput({text:this.draft.interval,placeholder:$r('app.string.desktop_schedule_field_every')})
        .type(InputType.Number).onChange((v:string)=>{this.draft.interval=v;})
      Flex({wrap:FlexWrap.Wrap}){
        this.choice($r('app.string.desktop_schedule_unit_minutes'),this.draft.unit===60,()=>{this.draft.unit=60;})
        this.choice($r('app.string.desktop_schedule_unit_hours'),this.draft.unit===3600,()=>{this.draft.unit=3600;})
        this.choice($r('app.string.desktop_schedule_unit_days'),this.draft.unit===86400,()=>{this.draft.unit=86400;})
      }
    }else if(this.draft.kind==='cron'){
      TextInput({text:this.draft.cron,placeholder:$r('app.string.desktop_schedule_field_cron')}).onChange((v:string)=>{this.draft.cron=v;})
      this.caption($r('app.string.desktop_schedule_cron_hint'))
    }else if(this.draft.kind==='keep'){
      this.caption($r('app.string.desktop_schedule_keep_timing',this.original?.expression||this.original?.kind||''))
    }else{
      TextInput({text:this.draft.time,placeholder:'HH:mm'}).onChange((v:string)=>{this.draft.time=v;})
    }
  }
  @Builder private targets(){
    this.caption($r('app.string.desktop_schedule_where'))
    if(!this.reminders){
      Flex({wrap:FlexWrap.Wrap}){
        this.choice($r('app.string.desktop_schedule_target_new_once'),this.draft.target==='new_once',()=>{this.draft.target='new_once';})
        this.choice($r('app.string.desktop_schedule_target_new'),this.draft.target==='new',()=>{this.draft.target='new';})
        this.choice($r('app.string.desktop_schedule_target_session'),this.draft.target==='session',()=>{this.draft.target='session';})
      }
    }
    if(this.reminders&&this.original){
      this.caption($r('app.string.desktop_schedule_reminders_fixed'))
    }else if(this.draft.target==='session'){
      if(!this.rows().length){this.caption($r('app.string.desktop_schedule_no_sessions'))}
      ForEach(this.rows(),(row:DesktopReferenceRow)=>{
        this.choice(row.title||$r('app.string.desktop_untitled'),this.draft.sessionId===row.id,()=>{this.draft.sessionId=row.id;})
      },(row:DesktopReferenceRow)=>row.id)
    }else if(this.desk.workspaces.length){
      this.caption($r('app.string.desktop_schedule_cwd'))
      ForEach(this.desk.workspaces,(ws:DesktopReferenceWorkspace,index:number)=>{
        if(this.desk.workPaths[index]){
          this.choice(ws.title,this.draft.cwd===this.desk.workPaths[index],()=>{
            this.draft.cwd=this.draft.cwd===this.desk.workPaths[index]?'':this.desk.workPaths[index];
          })
        }
      },(ws:DesktopReferenceWorkspace)=>ws.id)
    }
  }
  @Builder private editor(){
    TextInput({text:this.draft.title,placeholder:$r('app.string.desktop_schedule_field_title')})
      .id('desktop-schedule-title').onChange((v:string)=>{this.draft.title=v;})
    TextArea({text:this.draft.prompt,placeholder:$r('app.string.desktop_schedule_field_prompt')})
      .id('desktop-schedule-prompt').onChange((v:string)=>{this.draft.prompt=v;})
    this.timing()
    this.targets()
    if(this.issue){Text(this.problem(this.issue)).fontColor($r('app.color.miuix_error'))}
    Row({space:S.Md}){
      Button($r('app.string.action_cancel')).onClick(()=>{this.editing=false;})
      Button($r('app.string.action_save')).enabled(this.ready).id('desktop-schedule-save').onClick(()=>{void this.save();})
    }
  }
  @Builder private records(item:DeskSchedule){
    if(!this.deliveries.length&&!this.loading){this.caption($r('app.string.desktop_schedule_history_empty'))}
    ForEach(this.deliveries,(entry:DeskDelivery)=>{
      this.caption(this.moment(entry.when))
      if(entry.prompt){this.caption(entry.prompt)}
      Button($r('app.string.desktop_schedule_open_session')).onClick(()=>this.open(entry.sessionId))
    },(entry:DeskDelivery)=>renderKey(entry.id,entry))
    if(this.next){Button($r('app.string.desktop_load_older')).enabled(!this.loading).onClick(()=>{void this.history(item.id,true);})}
    else if(this.pruned){this.caption($r('app.string.desktop_schedule_history_pruned'))}
    if(this.loading){this.caption($r('app.string.desktop_loading'))}
  }
  @Builder private row(item:DeskSchedule){
    Column({space:S.Sm}){
      Text(item.title).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      this.caption(item.prompt)
      this.caption(this.rule(item))
      this.caption(this.target(item))
      if(item.running){this.caption($r('app.string.desktop_schedule_running'))}
      if(item.scheduledAt&&item.status==='active'){this.caption($r('app.string.desktop_schedule_next',this.moment(item.scheduledAt)))}
      if(item.last){this.caption($r('app.string.desktop_schedule_last',this.moment(item.last)))}
      Flex({wrap:FlexWrap.Wrap}){
        if(!this.reminders&&item.status!=='ended'){
          if(!item.running){
            this.choice($r('app.string.desktop_schedule_run_now'),false,()=>{void this.client?.scheduleAction(item,'run');})
          }
          this.choice(item.status==='active'?$r('app.string.desktop_schedule_pause'):$r('app.string.desktop_schedule_resume'),
            false,()=>{void this.client?.scheduleAction(item,item.status==='active'?'pause':'resume');})
        }
        if(!this.reminders||item.status!=='ended'){
          this.choice($r('app.string.desktop_schedule_edit'),false,()=>this.begin(item))
        }
        if(!this.reminders){this.choice($r('app.string.desktop_schedule_history'),this.historyId===item.id,()=>{void this.history(item.id);})}
        this.choice($r('app.string.action_delete'),false,()=>this.remove(item))
      }.enabled(this.ready)
      if(this.historyId===item.id){this.records(item)}
    }.padding(S.Md).alignItems(HorizontalAlign.Start).width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
  }
  private group(status:string):DeskSchedule[]{return this.desk.schedules.filter((item:DeskSchedule)=>item.status===status);}
  @Builder private section(status:string,title:ResourceStr){
    if(this.group(status).length){
      this.caption(title)
      ForEach(this.group(status),(item:DeskSchedule)=>{this.row(item)},(item:DeskSchedule)=>renderKey(item.id,item))
    }
  }
  build(){
    Column({space:S.Md}){
      if(!this.desk.online){this.caption($r('app.string.desktop_schedule_offline'))}
      else if(!this.desk.features.includes('schedule')){this.caption($r('app.string.desktop_schedule_unsupported'))}
      else{
        if(this.reminders){this.caption($r('app.string.desktop_schedule_reminders_note'))}
        if(this.editing){this.editor()}
        else{
          if(this.desk.error){this.caption(this.problem(this.desk.requestError))}
          Row({space:S.Md}){
            Button($r('app.string.desktop_schedule_new')).id('desktop-schedule-create').onClick(()=>this.begin())
            Button($r('app.string.desktop_refresh')).onClick(()=>{void this.client?.schedules();})
          }
          if(!this.desk.scheduleReady){this.caption($r('app.string.desktop_loading'))}
          else if(!this.desk.schedules.length){this.caption($r('app.string.desktop_schedule_empty_summary'))}
          this.section('active',$r('app.string.desktop_schedule_group_active'))
          this.section('paused',$r('app.string.desktop_schedule_group_paused'))
          this.section('ended',$r('app.string.desktop_schedule_group_ended'))
        }
      }
    }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
  }
}

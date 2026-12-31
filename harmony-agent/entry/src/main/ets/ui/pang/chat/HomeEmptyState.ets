// Ported from ui/components/HomeEmptyState.kt and ui/app/AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationUnseen } from './ConversationUnseen';
import { LocalUnseen } from '../../../core/pang/chat/finishedUnseen';
import { StatusRing } from '../../eta/components/StatusRing';
import { FoundationController,ShellState,emptyShellState } from '../../../core/foundation/controller';
import { ConversationSummaryUi } from '../../../core/eta/conversationDrawer';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { DesktopReferenceRow } from '../../../core/pang/desktop/desktopReference';
import { HomeWorkbenchRows,HomeRunRow,combinedHomeRuns,homeWorkbenchRows,homeTasks,homeDesktopRuns,suggestionAllowed } from '../../../core/pang/chat/homeEmptyState';
import { SavedTask,renderTemplate,savedTaskInstructionLength } from '../../../core/pang/tasks/savedTasks';
import { settingText } from '../shell/SettingText';

@Component
export struct HomeEmptyWorkbench {
  controller?:FoundationController;
  @Prop @Watch('refresh') state:ShellState=emptyShellState();
  @State private rows:HomeWorkbenchRows={recent:[],running:[],runningCount:0};
  @State private tasks:SavedTask[]=[];
  @State private remote:DesktopReferenceRow[]=[];
  @State private selected:SavedTask|undefined=undefined;
  /** 参数面板挂在这一块上。面板里弹键盘时，首页不能把这一块撤掉，不然面板跟着没了。 */
  onTaskSheet:(open:boolean)=>void=()=>{};
  private sheetOpen:boolean=false;
  @State private values:string[]=[];
  @State private running:boolean=false;
  @State private failed:boolean=false;
  private releaseTasks?:()=>void;
  private releaseDesktop?:()=>void;
  aboutToAppear():void{
    this.refresh();
    const tasks=this.controller?.ports.savedTasks;
    if(tasks)this.releaseTasks=tasks.observe(()=>{this.tasks=homeTasks(tasks.snapshot().items);});
    const desk=this.controller?.ports.desktop;
    if(desk)this.releaseDesktop=desk.observe(()=>{
      const view=desk.snapshot();
      this.remote=homeDesktopRuns(view.rows,view.online&&!!view.rowsLoaded);
    });
  }
  /** 面板收起有时正赶上父页面在刷新：晚一拍再告诉它，不在刷新途中改它的状态。 */
  private sheetClosed():void{
    if(!this.sheetOpen)return;
    this.sheetOpen=false;const closed=this.onTaskSheet;setTimeout(()=>closed(false),0);
  }
  aboutToDisappear():void{this.releaseTasks?.();this.releaseDesktop?.();
    this.sheetClosed();
  }
  private refresh():void{this.rows=homeWorkbenchRows(this.state);}
  private pick(task:SavedTask):void{
    if(!this.controller||this.running||!suggestionAllowed(this.controller.snapshot()))return;
    this.values=task.parameters.map(()=>'');this.failed=false;
    if(task.parameters.length){this.sheetOpen=true;this.onTaskSheet(true);this.selected=task;}
    else void this.run(task);
  }
  private fits():boolean{return !!this.selected&&renderTemplate(this.selected,this.values)!==null;}
  private async run(task:SavedTask):Promise<void>{
    const owner=this.controller;
    if(this.running||!owner||!suggestionAllowed(owner.snapshot())||owner.snapshot().chat.id!==this.state.chat.id)return;
    this.failed=false;this.running=true;
    try{
      if(await owner.runSavedTask(task.id,task.revision,this.values.slice()))this.selected=undefined;
      else this.failed=true;
    }finally{this.running=false;}
  }
  private example():void{
    const owner=this.controller;
    if(!owner||this.running)return;
    const state=owner.snapshot();
    if(suggestionAllowed(state)&&state.chat.id===this.state.chat.id)
      owner.reuse(settingText(this.getUIContext(),'eta_prompt_phones'));
  }
  @Builder private form(){
    Scroll(){
      Column({space:12}){
        if(this.selected){
          Text(this.selected.name).width('100%').fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
          ForEach(this.selected.parameters,(key:string,index:number)=>{
            Text(key).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
            TextInput({text:this.values[index],placeholder:key}).accessibilityText(key).id('home-task-parameter-'+index)
              .width('100%').constraintSize({minHeight:48}).maxLength(savedTaskInstructionLength).enabled(!this.running)
              .onChange((text:string)=>{const values=this.values.slice();values[index]=text;this.values=values;})
          },(name:string)=>name)
          if(this.values.every((value:string)=>!!value.trim())&&!this.fits()){
            Text($r('app.string.task_parameters_too_long')).fontColor($r('app.color.pang_text_secondary'))
          }
          if(this.failed){Text($r('app.string.pang_saved_run_failed')).fontColor($r('app.color.pang_text_secondary'))}
          Row({space:12}){
            Button($r('app.string.action_cancel')).layoutWeight(1).constraintSize({minHeight:48}).enabled(!this.running)
              .onClick(()=>{this.selected=undefined;this.failed=false;})
            Button($r('app.string.common_tasks_run')).layoutWeight(1).constraintSize({minHeight:48})
              .enabled(!this.running&&this.fits()).id('home-task-run').onClick(()=>{if(this.selected)void this.run(this.selected);})
          }.width('100%')
        }
      }.width('100%').padding(16)
    }.width('100%')
  }
  @Builder private chip(task?:SavedTask){
    Button({type:ButtonType.Normal}){
      Row({space:8}){
        Image(task?$r('app.media.ic_rounded_play_arrow'):$r('app.media.ic_rounded_search')).width(18).height(18)
          .fillColor(task?$r('app.color.pang_on_accent_soft'):$r('app.color.pang_text_secondary'))
        Text(task?task.name:$r('app.string.eta_example_phones')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).constraintSize({maxWidth:220})
      }
    }.padding({left:12,right:14}).constraintSize({minHeight:44}).borderRadius(60)
      .border({width:0.5,color:$r('app.color.pang_outline')})
      .backgroundColor(task?$r('app.color.pang_accent_soft'):$r('app.color.pang_surface'))
      .id(task?'home-shortcut-'+task.id:'home-example-phones').enabled(!this.running&&!this.state.busy)
      .accessibilityDescription(task?task.instruction:settingText(this.getUIContext(),'eta_prompt_phones'))
      .onClick(()=>{if(task)this.pick(task);else this.example();})
  }
  @Builder private heading(label:Resource){
    Text(label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      .padding({left:4,top:20,bottom:8})
  }
  @Builder private row(id:string,title:ResourceStr,time:string,desktop:boolean,active:boolean=false,first:boolean=false,unseen?:LocalUnseen){
    Button({type:ButtonType.Normal}){
      Row({space:10}){
        if(desktop||active){StatusRing({diameter:12,announce:false,visible:first})}
        Text(title).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        if(unseen){ConversationUnseen({level:unseen,target:'home-recent'})}
        if(desktop){Image($r('app.media.ic_rounded_computer')).width(16).height(16).fillColor($r('app.color.pang_text_tertiary'))}
        else{Text(time).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).maxLines(1)}
      }.width('100%')
    }.width('100%').constraintSize({minHeight:52}).padding({left:14,right:14})
      .backgroundColor($r('app.color.pang_surface')).enabled(!this.state.busy)
      .id((desktop?'home-desktop-':active?'home-running-':'home-recent-')+id)
      .onClick(()=>{
        if(desktop)this.controller?.openLinePage('DesktopChat',id);
        else void this.controller?.selectConversation(id);
      })
  }
  build(){
    Column(){
      Scroll(){
        Column(){
          if(this.remote.length||this.rows.runningCount){
            this.heading($r('app.string.home_workbench_running'))
            Column(){
              ForEach(combinedHomeRuns(this.rows,this.remote).items,(row:HomeRunRow,index:number)=>{
                this.row(row.id,row.title||$r('app.string.desktop_untitled'),'',row.desktop,true,index===0)
              },(row:HomeRunRow,index:number)=>JSON.stringify([row.desktop,row.id,row.title,index===0]))
              if(combinedHomeRuns(this.rows,this.remote).more){
                Button($r('app.string.eta_tasks_view_all')).id('home-workbench-view-all').width('100%').constraintSize({minHeight:52})
                  .fontColor($r('app.color.pang_text_secondary')).backgroundColor($r('app.color.pang_surface'))
                  .enabled(!this.state.busy).onClick(()=>this.controller?.navigate('tasks'))
              }
            }.width('100%').borderRadius(16).clip(true).id('home-workbench-running')
          }
          if(this.rows.recent.length){
            this.heading($r('app.string.home_workbench_recent'))
            Column(){
              ForEach(this.rows.recent,(row:ConversationSummaryUi)=>{
                this.row(row.id,row.title,row.timeLabel,false,false,false,row.unseen)
              },(row:ConversationSummaryUi)=>JSON.stringify([row.id,row.title,row.timeLabel,row.unseen]))
            }.width('100%').borderRadius(16).clip(true).id('home-recent')
          }
          if(this.failed&&!this.selected){Text($r('app.string.pang_saved_run_failed')).fontColor($r('app.color.pang_text_secondary'))}
        }.width('100%')
      }.width('100%').layoutWeight(1).align(Alignment.Top)
      if(!this.state.chat.input&&!this.state.chat.attachments?.length){
        Scroll(){
          Row({space:8}){
            ForEach(this.tasks,(task:SavedTask)=>{this.chip(task)},(task:SavedTask)=>task.id+'-'+task.revision)
            this.chip()
          }
        }.width('100%').scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).align(Alignment.Start)
          .margin({top:8,bottom:12})
      }
    }.width('100%').constraintSize({maxWidth:560}).padding({left:16,right:16})
      .bindSheet(!!this.selected,this.form,{height:SheetSize.FIT_CONTENT,title:{title:$r('app.string.common_tasks_run')},
        onDisappear:()=>{this.selected=undefined;this.values=[];this.failed=false;this.sheetClosed();}})
  }
}

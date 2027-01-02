// Ported from ui/layout/AdaptiveWorkspace.kt and ui/app/AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { preferences } from '@kit.ArkData';
import { ScheduledPages } from './ScheduledPages';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { StoragePage } from './StoragePage';
import { TasksScreen } from './TasksScreen';
import { LocalTaskRow,localTasksFor,openLocalTask } from '../../../core/tasks/localTaskView';
import { PangShapes as R,PangSpacing as G,PangTypography as T } from '../../../core/eta/pangTokens';
import { WorkspaceMetrics as W, WorkspacePaneSizes, workspacePaneSizes } from '../../../core/pang/shell/workspaceSizing';
import { PangHomeTabs,PangHubTab } from '../../eta/components/PangHomeTabs';
import { renderKey } from '../../../core/eta/renderKey';

// All panes share the same width. Serialize commits across pane changes and
// ignore a slow read if the user has already dragged a divider.
let layoutWrites:Promise<void>=Promise.resolve();
let layoutRevision:number=0;

@Component
export struct TasksPages {
  @Consume('pangViewportVp') private windowWidth:number=0;
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  name:string='';
  argument:string='';
  @State private viewportVp:number=0;
  @StorageLink('pang-task-list-vp') private preferred:number=W.DefaultListWidth;
  @State private drag:number=0;
  private startWidth:number=0;
  private layout?:Promise<preferences.Preferences>;
  private visible:boolean=false;
  aboutToDisappear():void{this.visible=false;}
  private async restoreWidth(layout:Promise<preferences.Preferences>,revision:number):Promise<void>{
    await layoutWrites;
    const store=await layout;
    const saved=Number(await store.get('listVp',W.DefaultListWidth));
    if(this.visible&&revision===layoutRevision&&!this.drag&&saved>=W.ListMinWidth&&saved<=W.ListMaxWidth)this.preferred=saved;
  }
  aboutToAppear():void{
    if(this.name==='ScheduledTaskEditor'||this.name==='EvidenceStorage')return;
    // Seed the first layout from the window breakpoints. The measured pane
    // then follows window resizing, including a split screen or folded device.
    const ui=this.getUIContext();
    try{
      const media=ui.getMediaQuery();
      if(this.windowWidth>0)this.viewportVp=this.windowWidth;
      else if(media.matchMediaSync('(min-width: 840vp)').matches)this.viewportVp=W.RailBreakpoint;
      else if(media.matchMediaSync('(min-width: 600vp)').matches)this.viewportVp=W.DefaultListWidth+W.DetailMinWidth;
      else if(media.matchMediaSync('(max-width: 320vp)').matches)this.viewportVp=320;
    }catch(_){this.viewportVp=0;}
    try{
      const context=ui.getHostContext();
      if(context){
        this.visible=true;
        this.layout=preferences.getPreferences(context,{name:'pang_workspace_layout'});
        this.restoreWidth(this.layout,layoutRevision).catch(()=>console.warn('Could not read workspace layout'));
      }
    }catch(_){this.layout=undefined;}
  }
  private sizes():WorkspacePaneSizes{
    return workspacePaneSizes(this.viewportVp,this.drag||this.preferred,this.name!=='ScheduledTaskEditor');
  }
  private resize():void{
    if(this.drag>0){
      this.preferred=this.drag;
      layoutRevision++;
      const width=this.preferred,layout=this.layout;
      if(layout){
        layoutWrites=layoutWrites.then(async()=>{
          const store=await layout;
          await store.put('listVp',width);
          await store.flush();
        }).catch(()=>console.warn('Could not save workspace layout'));
      }
    }
    this.drag=0;
  }
  private openSchedule():void{
    if(this.state.busy||this.name==='ScheduledTasks')return;
    const pages=this.state.linePages;
    if(this.name==='ScheduledTaskDetail'&&pages.length>=2&&pages[pages.length-2].name==='ScheduledTasks'){
      this.controller?.back();
    }else this.controller?.openLinePage('ScheduledTasks');
  }
  @Builder private route(title:ResourceStr,icon:Resource,selected:boolean,id:string,action:()=>void){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image(icon).width(G.Xl).height(G.Xl).fillColor(selected?$r('app.color.pang_accent'):$r('app.color.pang_text_primary')).accessibilityLevel('no')
        Text(title).fontSize(T.Subhead).fontColor(selected?$r('app.color.pang_accent'):$r('app.color.pang_text_primary'))
          .layoutWeight(1).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
      }.width('100%').constraintSize({minHeight:50}).padding({left:G.Md,right:G.Md,top:10,bottom:10})
    }.id(id).width('100%').padding(0).backgroundColor(selected?$r('app.color.pang_surface_sunken'):$r('app.color.eta_transparent'))
      .borderRadius(R.Md).accessibilityGroup(true).accessibilitySelected(selected).enabled(!this.state.busy).onClick(action)
  }
  @Builder private links(){
    Column(){
      Text($r('app.string.hub_tab_tasks')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        .width('100%').padding({left:10,right:10,top:18,bottom:18})
      List({space:G.Xs}){
        ListItem(){
          this.route($r('app.string.route_scheduled_tasks'),$r('app.media.pang_symbol_schedule'),
            this.name==='ScheduledTasks','tasks-workspace-schedule',()=>this.openSchedule())
        }
        ForEach(this.controller?.runtime.active()?localTasksFor(this.controller,this.state).rows:[],(row:LocalTaskRow)=>{
          ListItem(){
            this.route(row.title||$r('app.string.eta_tasks'),$r('app.media.pang_symbol_task_alt'),false,
              'tasks-workspace-run-'+row.runId,()=>{if(this.controller)void openLocalTask(this.controller,row);})
          }
        },(row:LocalTaskRow)=>renderKey(row.runId,row))
      }.width('100%').layoutWeight(1).padding({bottom:G.Xxxl}).scrollBar(BarState.Auto)
    }.width('100%').height('100%').padding({left:G.Md,right:G.Md})
  }
  @Builder private pane(){
    Stack({alignContent:Alignment.End}){
      this.links()
      Column(){
        if(this.viewportVp>W.ListMinWidth+W.DetailMinWidth){
          Column().height(36).width(G.Xs).borderRadius(G.Xxs).backgroundColor($r('app.color.pang_outline_strong'))
        }
      }.width(G.Md).height('100%').justifyContent(FlexAlign.Center).id('tasks-workspace-divider').accessibilityText($r('app.string.fold37_resize'))
        .gesture(PanGesture({direction:PanDirection.Horizontal,distance:2})
          .onActionStart(()=>{this.startWidth=this.sizes().listVp;})
          .onActionUpdate((event:GestureEvent)=>{
            this.drag=workspacePaneSizes(this.viewportVp,this.startWidth+event.offsetX).listVp;
          })
          .onActionCancel(()=>{this.drag=0;})
          .onActionEnd(()=>this.resize()))
    }.width(this.sizes().listVp).height('100%').clip(true).id('tasks-workspace-list')
      .backgroundColor($r('app.color.pang_grouped_canvas')).border({width:{right:0.5},color:$r('app.color.pang_outline_strong')})
  }
  build(){
    if(this.name==='EvidenceStorage'){
      StoragePage({controller:this.controller})
    }else{
      this.workspace()
    }
  }
  @Builder private workspace(){
    Row(){
      // On the hub route AgentAppShell already owns the rail. Nested scheduled
      // pages own theirs because the shell hides its hub while a page is open.
      if(this.name!=='Tasks'&&this.sizes().railVp>0){
        Column(){
          PangHomeTabs({controller:this.controller,running:this.state.runningCount??0,
      pending:this.state.pendingDesktopCount??-1,configured:this.state.appearance.barSlots,active:'tasks',vertical:true,galleryInSidebar:true,interactive:!this.state.busy,
            onSelectDesktop:()=>{this.controller?.openLinePage('DesktopSessions');},
            onSelect:(tab:PangHubTab)=>this.controller?.navigateHub(tab)})
        }.width(W.RailWidth).height('100%').id('tasks-workspace-rail')
      }
      if(this.sizes().listVp>0){this.pane()}
      Column(){
        if(this.name==='Tasks'){TasksScreen({detailVp:this.sizes().detailVp,cover:this.viewportVp>0&&this.viewportVp<=320,showSaved:this.argument==='saved',savedTarget:this.argument.startsWith('saved:')?this.argument.slice(6):'',shell:this.state,view:localTasksFor(this.controller,this.state),controller:this.controller,blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',onBack:()=>{this.controller?.back();}})}
        else{ScheduledPages({name:this.name,argument:this.argument,controller:this.controller})}
      }.layoutWeight(1).height('100%').clip(true).id('tasks-workspace-detail')
    }.id('pang-tasks-screen').width('100%').height('100%').backgroundColor($r('app.color.pang_grouped_canvas'))
      .onAreaChange((_old,area)=>{
        const width=Number(area.width);
        if(Number.isFinite(width)&&width>=0&&this.viewportVp!==width)this.viewportVp=width;
      })
  }
}

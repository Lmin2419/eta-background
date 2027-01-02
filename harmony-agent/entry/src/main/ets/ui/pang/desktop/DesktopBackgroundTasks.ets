// Ported from HomeBackgroundTasks.kt and DesktopChatScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { BackgroundTask,taskLabel } from '../../../core/pang/desktop/desktopBackground';
import { HomeCompletion,completionTitle } from '../../../core/pang/shell/homeCompletion';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { StatusRing } from '../../eta/components/StatusRing';

@Component
export struct DesktopBackgroundTasks {
  controller:FoundationController|undefined=undefined;
  @Prop session:string='';
  @Prop busy:boolean=false;
  @Prop @Watch('changed') items:BackgroundTask[]=[];
  @StorageProp('pangTaskCapsulesVisible') @Watch('screenChanged') private screenReady:boolean=true;
  private screenChanged():void{if(!this.screenReady){this.open=false;this.clear();}}
  @State private notice:HomeCompletion|null=null;
  @State private open:boolean=false;
  private releaseLocal?:()=>void;
  private releaseDesktop?:()=>void;
  private releaseForeground?:()=>void;
  private foreground=true;
  private timer:number=-1;
  private changed():void{if(!this.items.length)this.open=false;}
  private current():boolean{
    const top=this.controller?.navigation.linePages.snapshot().slice(-1)[0];
    return this.screenReady&&this.foreground&&top?.name==='DesktopChat'&&top.argument===this.session;
  }
  private clear():void{this.notice=null;clearTimeout(this.timer);}
  private receive(notice:HomeCompletion):void{
    if(!this.current()||notice.desktop&&notice.target===this.session||notice.id===this.notice?.id)return;
    this.clear();this.notice=notice;
    this.timer=setTimeout(()=>this.clear(),6000);
  }
  aboutToAppear():void{
    this.releaseLocal=this.controller?.runtime.observeCompletions(item=>this.receive(item));
    this.releaseDesktop=this.controller?.ports.desktop?.observeCompletions(item=>this.receive(item),
      item=>this.current()&&this.notice?.id===item.id);
    this.releaseForeground=this.controller?.ports.desktop?.observeForeground(active=>{
      this.foreground=active;
      if(!active){this.open=false;this.clear();}
    });
  }
  aboutToDisappear():void{
    clearTimeout(this.timer);this.releaseLocal?.();this.releaseDesktop?.();this.releaseForeground?.();
  }
  private openTarget(desktop:boolean,id:string):void{
    const controller=this.controller;
    if(!controller||!this.current()||controller.snapshot().busy)return;
    this.open=false;
    if(desktop){if(id!==this.session)controller.openLinePage('DesktopChat',id);}
    else if(controller.ports.chats.get(id))void controller.selectConversation(id);
  }
  private openTask(task:BackgroundTask):void{
    // The order may change while a user is touching an item. The same target
    // must still be active, and a replacement local run has a different id.
    const visible=this.items.find(item=>item.id===task.id&&item.target===task.target);
    if(visible)this.openTarget(visible.desktop,visible.target);
  }
  private openNotice():void{
    const item=this.notice;
    if(!item)return;
    this.clear();this.openTarget(item.desktop,item.target);
  }
  private noticeTitle():Resource{
    const title=completionTitle(this.notice?.title||'')||$r('app.string.desktop_untitled');
    return this.notice?.failed?$r('app.string.eta_task_failed_notice',title):$r('app.string.eta_task_done_notice',title);
  }
  private label():string{
    const resources=this.getUIContext().getHostContext()!.resourceManager;
    const first=this.items[0];
    if(first?.prompt==='approval')return resources.getStringSync($r('app.string.desktop53_island_review_action').id);
    if(first?.prompt==='plan')return resources.getStringSync($r('app.string.desktop53_island_review_plan').id);
    if(first?.prompt==='question')return resources.getStringSync($r('app.string.desktop53_island_answer_question').id);
    if(this.items.length>1)return resources.getStringSync($r('app.string.eta_background_tasks_count').id,this.items.length);
    return taskLabel(first?.title||'',24)||resources.getStringSync($r('app.string.desktop_untitled').id);
  }
  @Builder private computer(){
    Image($r('app.media.pang_symbol_computer')).width(14).height(14).fillColor($r('app.color.pang_text_secondary'))
  }
  @Builder private popup(){
    Column(){
      Text($r('app.string.eta_tasks')).width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
        .padding({left:12,top:6,bottom:2})
      ForEach(this.items.slice(0,6),(item:BackgroundTask)=>{
        Row({space:8}){
          if(item.desktop){this.computer()}
          Text(taskLabel(item.title,16)||$r('app.string.desktop_untitled')).layoutWeight(1).fontSize(T.Body)
            .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }.padding({left:12,right:12}).width('100%').constraintSize({minHeight:48}).id('desktop-task-'+item.id)
          .onClick(()=>this.openTask(item)).transition(TransitionEffect.OPACITY.animation({duration:160}))
      },(item:BackgroundTask)=>JSON.stringify([item.id,item.title,item.prompt]))
      Divider().color($r('app.color.miuix_divider_line'))
      Text($r('app.string.eta_tasks_view_all')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        .width('100%').constraintSize({minHeight:48}).padding({left:12,right:12}).id('desktop-task-all')
        .onClick(()=>{this.open=false;if(this.current()&&!this.busy)this.controller?.navigate('tasks');})
    }.width(260).constraintSize({maxWidth:'100%'}).alignItems(HorizontalAlign.Start).padding(6)
  }
  build(){
    Column(){
      if(this.screenReady&&this.notice){
        Button({type:ButtonType.Capsule}){
          Row({space:6}){
            Image(this.notice.failed?$r('app.media.ic_rounded_error_outline'):$r('app.media.pang_symbol_check_circle'))
              .width(12).height(12).fillColor(this.notice.failed?$r('app.color.eta_status_error'):$r('app.color.eta_status_success'))
            if(this.notice.desktop){this.computer()}
            Text(this.noticeTitle()).fontSize(T.Footnote).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
              .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
            Text($r('app.string.eta_task_notice_open')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
          }.padding({left:10,right:12})
        }.id('desktop-done-notice').constraintSize({maxWidth:300,minHeight:32}).padding(0).margin({bottom:4})
          .backgroundColor($r('app.color.pang_surface_raised')).enabled(!this.busy).onClick(()=>this.openNotice())
          .transition(TransitionEffect.OPACITY.animation({duration:160}))
      }
      if(this.screenReady&&this.items.length){
        Button({type:ButtonType.Capsule}){
          Row({space:6}){
            StatusRing({diameter:12,status:this.items[0].prompt?'Attention':'Running',announce:false})
            if(this.items.length===1&&this.items[0].desktop){this.computer()}
            Text(this.label()).fontSize(T.Footnote).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
              .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
          }.padding({left:10,right:12})
        }.id('desktop-task-capsule').constraintSize({maxWidth:280,minHeight:32}).padding(0).margin({bottom:4})
          .backgroundColor($r('app.color.pang_surface_raised')).accessibilityText(this.label()).enabled(!this.busy)
          .onClick(()=>{this.open=!this.open;})
          .bindPopup(this.open,{builder:this.popup,placement:Placement.Bottom,enableArrow:false,
            popupColor:$r('app.color.pang_surface'),onStateChange:(event)=>{this.open=event.isVisible;}})
          .transition(TransitionEffect.OPACITY.combine(TransitionEffect.scale({x:0.9,y:0.9})).animation({duration:180}))
      }
    }.width('100%').alignItems(HorizontalAlign.Center)
  }
}

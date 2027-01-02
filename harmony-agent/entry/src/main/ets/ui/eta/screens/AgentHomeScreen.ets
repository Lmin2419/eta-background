// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/home/AgentHomeScreen.kt,
// ui/components/AgentChatBody.kt (EmptyChatState/SuggestionCard) @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { homeTextLength,homeSpacing } from '../../../core/pang/shell/homeType50';
import { HomeEmptyWorkbench } from '../../pang/chat/HomeEmptyState';
import { workbenchVisible } from '../../../core/pang/chat/homeEmptyState';
import { ChatFindControls } from '../../pang/chat/ChatFind';
import { HomeCompletion, completionTitle, showCompletion } from '../../../core/pang/shell/homeCompletion';
import { runningAtHome } from '../../../core/pang/shell/homeRunning';
import { HomeRunningStrip } from '../../pang/shell/HomeRunningStrip';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { homeGreetingPeriod } from '../../../core/eta/homeGreeting';
import { EtaFontFamilies } from '../../../platform/EtaFonts';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { SelectionViewport } from '../../../core/pang/chat/selectionViewport';
import { failedNoticeRetryAllowed } from '../../../core/pang/chat/failedNoticeRetry';
import { AgentChatInputBar } from '../components/AgentChatInputBar';
import { AgentChatBody } from '../components/AgentChatBody';
import { AgentConversationLoading } from '../components/AgentConversationLoading';
import { ProjectEmptyChatState } from '../../pang/library/ProjectEmptyChatState';
import { ChatMessageSelectionBar } from '../../pang/data/ChatMessageSelectionBar';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
@Component
export struct AgentHomeScreen {
  @Prop @Watch('syncChat') state: ShellState = emptyShellState();
  @Prop @Watch('syncChat') keyboardVisible: boolean = false;
  @State private taskSheet: boolean = false;
  @Prop browserHeight:number=0;
  onComposerHeight:(vp:number)=>void=(_vp:number):void=>{};
  controller: FoundationController | undefined = undefined;
  private shownMutation:string='';
  private selecting:boolean=false;
  private selectionViewport:SelectionViewport=new SelectionViewport();
  @State private selectionHeight:number=0;
  @StorageProp('pangTaskCapsulesVisible') @Watch('screenChanged') private screenReady:boolean=true;
  private screenChanged():void{
    if(!this.screenReady){clearTimeout(this.noticeTimer);this.notice=null;}
  }
  @State private notice:HomeCompletion|null=null;
  private noticeTimer:number=-1;
  private releaseLocal?:()=>void;
  private releaseDesktop?:()=>void;
  aboutToAppear():void{
    this.syncHomeScale();
    this.releaseLocal=this.controller?.runtime.observeCompletions(notice=>this.receive(notice));
    this.releaseDesktop=this.controller?.ports.desktop?.observeCompletions(notice=>this.receive(notice),
      item=>this.screenReady&&this.notice?.id===item.id&&this.state.ready&&this.state.screen==='chat'&&!this.state.linePages.length);
  }
  aboutToDisappear():void{
    clearTimeout(this.noticeTimer);this.releaseLocal?.();this.releaseDesktop?.();
  }
  private receive(item:HomeCompletion):void{
    if(!this.screenReady||!showCompletion(item,this.state,this.notice))return;
    clearTimeout(this.noticeTimer);this.notice=item;
    this.noticeTimer=setTimeout(()=>{this.notice=null;},6000);
  }
  private openNotice():void{
    const item=this.notice,controller=this.controller;
    if(!item||!controller||this.state.busy)return;
    clearTimeout(this.noticeTimer);this.notice=null;
    if(item.desktop)controller.openLinePage('DesktopChat',item.target);
    else if(controller.ports.chats.get(item.target))void controller.selectConversation(item.target);
  }
  private noticeText():Resource{
    const title=completionTitle(this.notice?.title||'')||$r('app.string.desktop_untitled');
    return this.notice?.failed?$r('app.string.eta_task_failed_notice',title):$r('app.string.eta_task_done_notice',title);
  }
  @Builder private noticeCapsule(){
    if(this.notice){
      Button({type:ButtonType.Capsule}){
        Row({space:6}){
          Image(this.notice.failed?$r('app.media.ic_rounded_error_outline'):$r('app.media.pang_symbol_check_circle'))
            .width(12).height(12).fillColor(this.notice.failed?$r('app.color.eta_status_error'):$r('app.color.eta_status_success'))
          if(this.notice.desktop){Image($r('app.media.pang_symbol_computer')).width(14).height(14).fillColor($r('app.color.pang_text_secondary'))}
          Text(this.noticeText()).fontSize(T.Footnote).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
            .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
          Text($r('app.string.eta_task_notice_open')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
        }.padding({left:10,right:12})
      }.id('home-done-notice').constraintSize({maxWidth:300,minHeight:32}).padding(0).backgroundColor($r('app.color.pang_surface_raised'))
        .accessibilityText(this.noticeText()).enabled(!this.state.busy).onClick(()=>this.openNotice())
        .transition(TransitionEffect.OPACITY.animation({duration:160}))
    }
  }
  private syncChat():void{
    if(this.notice&&!this.notice.desktop&&this.notice.target===this.state.chat.id){
      clearTimeout(this.noticeTimer);this.notice=null;
    }
    this.showMutation();
    const selection=this.state.chat.messageSelection;
    this.selectionHeight=this.selectionViewport.update(selection.active,selection.pageToken,this.keyboardVisible);
    if(selection.active&&!this.selecting)hideKeyboard(this.getUIContext());
    this.selecting=selection.active;
  }
  private showMutation():void{
    const target=this.state.mutation;if(!target){this.shownMutation='';return;}
    const key=target.conversationId+target.messageId+target.kind;if(key===this.shownMutation)return;this.shownMutation=key;
    const deleting=target.kind==='delete';
    const summary:ResourceStr=target.laterTurns>0?this.getUIContext().getHostContext()!.resourceManager.getIntPluralStringValueSync(
      deleting?$r('app.plural.conversation_delete_later_turns').id:$r('app.plural.conversation_regenerate_later_turns').id,target.laterTurns,target.laterTurns):
      deleting?$r('app.string.conversation_delete_message_body'):$r('app.string.conversation_regenerate_current_turn');
    this.getUIContext().showAlertDialog({title:deleting?$r('app.string.conversation_delete_message_title'):$r('app.string.conversation_regenerate_title'),message:summary,
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>this.controller?.dismissMessageMutation()},
      secondaryButton:{value:deleting?$r('app.string.action_delete'):$r('app.string.action_regenerate'),fontColor:deleting?$r('app.color.miuix_error'):$r('app.color.miuix_primary'),action:()=>{void this.controller?.confirmMessageMutation();}},
      cancel:()=>this.controller?.dismissMessageMutation()});
  }
  @State private homeFontScale:number=1;
  private syncHomeScale():void{
    const ui=this.getUIContext();
    const value=ui.px2vp(ui.fp2px(1));
    if(Number.isFinite(value)&&value>0&&this.homeFontScale!==value)this.homeFontScale=value;
  }
  private largeSpacing():number{
    return homeSpacing(this.homeFontScale);
  }
  private homeType(base:number,style:number):string{
    return homeTextLength(base,style,this.homeFontScale);
  }
  private greeting(): Resource {
    switch(homeGreetingPeriod(this.state.greetingHour??new Date().getHours())){
      case 'morning':return $r('app.string.eta_good_morning');
      case 'afternoon':return $r('app.string.eta_good_afternoon');
      case 'evening':return $r('app.string.eta_good_evening');
      case 'late':return $r('app.string.eta_good_late');
    }
  }
  private failedRetryAllowed():boolean {
    return failedNoticeRetryAllowed({ready:this.state.ready,busy:this.state.busy,active:this.state.chat.active,
      editing:!!this.state.chat.messageEdit,mutationPending:!!(this.state.mutation||this.state.paneMutation),
      visible:this.state.screen==='chat'&&!this.state.drawer&&!this.state.localPanel&&this.state.sheet==='none',
      actionsEnabled:!this.state.chat.active&&!this.state.chat.messageEdit&&!this.state.chat.messageSelection.active});
  }
  /** 键盘是给输入框用的。首页任务的参数面板自己弹出的键盘不算。 */
  private typing(): boolean { return this.keyboardVisible&&!this.taskSheet; }
  private idleHome(): boolean {
    return this.browserHeight===0&&this.state.ready&&!this.state.chat.active&&this.state.chat.rows.length===0&&!this.typing();
  }
  @Builder private empty() {
    if(!this.typing()&&this.state.chat.projectId&&this.state.chat.projectName&&!this.state.chat.characterName){
      ProjectEmptyChatState({controller:this.controller,projectId:this.state.chat.projectId,projectName:this.state.chat.projectName})
    }else if (!this.typing()&&this.state.chat.characterName) {
      Column(){
        if(this.state.chat.portrait){
          Image(this.state.chat.portrait).width(64).height(64).objectFit(ImageFit.Cover).borderRadius(32)
            .accessibilityText(this.state.chat.characterName).id('pang-role-chat-avatar')
        }else{
          Text(Array.from(this.state.chat.characterName)[0]).fontSize(T.Headline).width(64).height(64).borderRadius(32)
            .textAlign(TextAlign.Center).fontColor($r('app.color.pang_on_accent_soft')).backgroundColor($r('app.color.pang_accent_soft'))
        }
        Text(this.state.chat.characterName).fontSize(T.Display).lineHeight(T.DisplayLineHeight+'fp').padding({top:16})
          .textAlign(TextAlign.Center).fontColor($r('app.color.pang_text_primary')).id('pang-home-greeting-title').onAreaChange(()=>{this.syncHomeScale();})
        Text($r('app.string.chat_character_story_start')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      }.width('100%').padding({left:16,right:16,bottom:14}).id('pang-home-greeting')
    }else if (!this.typing()) {
      Column({space:S.Dp12}) {
        Stack(){Image($r('app.media.pang_paw')).width(42).height(42).objectFit(ImageFit.Contain).id('pang-home-paw')}.width(S.Dp52).height(S.Dp52)
        Text(this.greeting()).padding({top:S.Dp2}).fontSize(this.homeType(T.Greeting,T.Greeting)).letterSpacing((-0.25*this.largeSpacing())+'vp').lineHeight(this.homeType(T.GreetingLineHeight,T.Greeting)).fontFamily(EtaFontFamilies.BrandRegular)
          .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).width('100%').id('pang-home-greeting-title').onAreaChange(()=>{this.syncHomeScale();})
      }.width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp14}).id('pang-home-greeting')
    }
  }
  build() {
    Column() {
      if(this.idleHome()){
        // Both elastic spacers belong to the outer Column, not to the greeting itself.
        Blank().layoutWeight(1)
        this.empty()
      }else{
        // ArkUI overlay() installs a full-viewport hit target even when its
        // builder returns nothing. Mount only the actual notification button.
        Stack({alignContent:Alignment.Bottom}) {
          if(!this.state.ready){AgentConversationLoading({failed:this.state.initialLoadFailed,onRetry:()=>{void this.controller?.initialize();}})}
          else if(this.state.chat.rows.length===0&&!this.state.chat.active){Column(){}.width('100%').height('100%')}
          else {AgentChatBody({chat:this.state.chat,controller:this.controller,mutationPending:!!(this.state.mutation||this.state.paneMutation),failedRetryAllowed:this.failedRetryAllowed(),showTurnStats:this.state.appearance.showTurnStats})
            .height(this.selectionHeight>0?this.selectionHeight:'100%').constraintSize({maxHeight:'100%',maxWidth:640})}
          if(this.screenReady&&this.notice){this.noticeCapsule()}
        }.width('100%').layoutWeight(1)
          .onAreaChange((_old,area)=>{this.selectionHeight=this.selectionViewport.measure(Number(area.width),Number(area.height));})
      }
      if(this.browserHeight>0){Blank().width(1).height(this.browserHeight).flexShrink(0)}
      if(this.state.ready&&this.state.chat.messageSelection.active){ChatMessageSelectionBar({selection:this.state.chat.messageSelection,controller:this.controller})}
      else if(this.state.chat.find){ChatFindControls({controller:this.controller,find:this.state.chat.find})}
      else if(this.state.ready){
        // One live editor for empty and populated conversations; only the surrounding layout changes.
        Column(){AgentChatInputBar({state:this.state,controller:this.controller,keyboardVisible:this.keyboardVisible,homeFontScale:this.homeFontScale})}.width('100%').constraintSize({maxWidth:720})
          .padding({left:this.idleHome()?S.Dp16:S.Dp12,right:this.idleHome()?S.Dp16:S.Dp12,top:this.idleHome()?S.Dp8:S.Dp0,bottom:this.idleHome()?S.Dp8+2*this.largeSpacing():S.Dp12}).backgroundColor($r('app.color.pang_canvas')).id('pang-home-composer-shell')
          .onAreaChange((_before:Area,current:Area)=>{this.syncHomeScale();this.onComposerHeight(Number(current.height));})
      }
      if(this.idleHome()){
        // Keep the lower spacer independent of the running/finished slot's height.
        Column(){
          if(this.screenReady&&this.notice){this.noticeCapsule()}
          else{this.running()}
          if(workbenchVisible(this.state)){
            HomeEmptyWorkbench({controller:this.controller,state:this.state,onTaskSheet:(open:boolean)=>{this.taskSheet=open;}}).layoutWeight(1)
          }
        }.layoutWeight(1).width('100%')
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas')).id('pang-home-layout')
  }
  // A positional @Builder argument would retain the first run after a
  // background stop. Read current props for both visibility and contents.
  @Builder private running(){
    if(this.screenReady&&runningAtHome(this.controller,this.state,this.keyboardVisible).length>0){
      Column(){
        HomeRunningStrip({item:runningAtHome(this.controller,this.state,this.keyboardVisible)[0],busy:this.state.busy,onOpen:()=>{
          if(runningAtHome(this.controller,this.state,this.keyboardVisible).length)this.controller?.navigate('tasks');
        }})
      }.width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp10}).id('home-running-strip')
    }
  }
}

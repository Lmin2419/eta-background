// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppShell.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { homeTouchHeight } from '../../../core/pang/shell/compactWindow49';
import { HistoryUnseen } from '../../pang/chat/ConversationUnseen';
import { ChatFindHeader } from '../../pang/chat/ChatFind';
import { ChatFindView } from '../../../core/pang/chat/chatFind';
import { FoundationController } from '../../../core/foundation/controller';
import { AppRouteName } from '../../../core/eta/routes';
import { AgentContextUsageUi } from '../../../core/eta/modelPicker';
import { pangContextRing } from '../../../core/pang/chat/contextRing';
import { AgentContextUsageButton } from '../components/AgentChatModelControls';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangSpacing as G, PangMotion, PangTypography as F } from '../../../core/eta/pangTokens';
import { AdaptiveTopAppBar } from '../components/AdaptiveTopAppBar';
import { MiuixBackButton } from '../components/MiuixBackButton';
import { TopBarBackdrop } from '../components/TopBarBackdrop';
import { etaRouteTitle } from './RouteTitles';

@Component
export struct AgentTopBar {
  @StorageProp('pangWindowUnitRatio51') private unitRatio:number=1;
  private homeTouch():number{
    return this.route===AppRouteName.Home&&!this.diagnostics&&!this.conversationTitle?
      homeTouchHeight(this.unitRatio):G.MinTouchTarget;
  }
  @Prop find:ChatFindView|undefined=undefined;
  @Prop canFind:boolean=false;
  @Prop portrait:string='';
  @Prop conversationTitle: string = '';
  @Prop conversationModel: string = '';
  @Prop currentModelName:string='';
  @Prop modelButtonId:string='';
  @Prop queuedModel:boolean=false;
  @Prop @Watch('notifyModelChange') changedModel:string='';
  private notifyModelChange():void{
    if(this.changedModel)this.getUIContext().getPromptAction().showToast({message:$r('app.string.eta_model_changed',this.changedModel)});
  }
  @Prop canChooseModel: boolean = false;
  onChooseModel: () => void = () => {};
  @Prop canCompact:boolean=false;
  onBrowser:(()=>void)|undefined=undefined;
  onCompact:()=>void=()=>{};
  controller:FoundationController|undefined=undefined;
  @Prop statsConversationId:string='';
  @Prop backgroundCompacting:boolean=false;
  @Prop contextUsage:AgentContextUsageUi={contextTokens:null,contextWindow:null};
  @Prop route: AppRouteName = AppRouteName.Home;
  @Prop isWide: boolean = false;
  @Prop diagnostics: boolean = false;
  @Prop isEnabled: boolean = true;
  onBack: () => void = () => {};
  onOpenPane: () => void = () => {};
  onNewConversation: () => void = () => {};
  @Prop canSelectMessages:boolean=false;
  @Prop selectionPageToken:number=0;
  @Prop selectionConversationId:string='';
  onSelectMessages:(token:number,conversationId:string)=>void=()=>{};
  private openedSelectionToken:number=0;
  private openedSelectionConversation:string='';
  // 能不能搜要用 @Prop：首页在数据读完前就画出来了，普通成员之后不会再刷新。
  @Prop localSearch: boolean = false;
  onOpenLocalSearch: () => void = () => {};
  @State private menuOpen: boolean = false;
  // Use a short fade: the default spring can leave an invisible touch mask.
  // Keep the current page in place until the native menu mask has gone.
  // Back and outside-tap dismissals have no pending choice.
  private menuChoice:'new'|'select'|'compact'|'find'|'share'|'browser'|''='';
  private openMenu():void{
    if(this.menuOpen||this.menuChoice||!this.isEnabled)return;
    this.openedSelectionToken=this.selectionPageToken;
    this.openedSelectionConversation=this.selectionConversationId;
    this.menuOpen=true;
  }
  private choose(choice:'new'|'select'|'compact'|'find'|'share'|'browser'):void{
    if(!this.menuOpen||this.menuChoice||!this.isEnabled)return;
    this.menuChoice=choice;
    this.menuOpen=false;
  }
  private finishMenu():void{
    const choice=this.menuChoice;
    this.menuChoice='';
    this.menuOpen=false;
    if(!choice||!this.isEnabled||this.route!==AppRouteName.Home||this.diagnostics)return;
    if(this.openedSelectionConversation&&this.openedSelectionConversation!==this.selectionConversationId)return;
    if(choice==='new')this.onNewConversation();
    else if(choice==='select'&&this.canSelectMessages)this.onSelectMessages(this.openedSelectionToken,this.openedSelectionConversation);
    else if(choice==='compact'&&this.canCompact)this.onCompact();
    else if(choice==='browser')this.onBrowser?.();
    else if(choice==='share'){
      const prompt=this.getUIContext().getPromptAction();
      void this.controller?.shareConversation(this.openedSelectionConversation).then(opened=>{
        if(!opened)prompt.showToast({message:$r('app.string.hig_share_chat_failed')});
      });
    }
    else if(choice==='find'&&this.canFind)this.controller?.openChatFind(this.selectionConversationId);
  }
  aboutToDisappear():void{this.menuChoice='';}
  @Builder private navigationIcon() {
    if (this.route === AppRouteName.Home && !this.diagnostics) {
      Button({ type: ButtonType.Normal }) {
        Stack({alignContent:Alignment.TopEnd}){
          if(this.conversationTitle.length===0){
            Stack({alignContent:Alignment.Center}){
              Image($r('app.media.pang_symbol_menu')).width(S.Dp22).height(S.Dp22)
                .fillColor($r('app.color.miuix_on_background')).matchTextDirection(true)
            }.width(S.Dp40).height(S.Dp40).borderRadius(S.Dp20).backgroundColor($r('app.color.pang_bar_button_fill'))
          }else{
            Stack(){
              Image($r('app.media.pang_symbol_chevron_left')).width(S.Dp22).height(S.Dp22)
                .fillColor($r('app.color.miuix_on_background')).matchTextDirection(true)
            }.width(S.Dp40).height(S.Dp40).borderRadius(S.Dp20).backgroundColor($r('app.color.pang_bar_button_fill'))
          }
          HistoryUnseen({controller:this.controller})
        }
      }.width(this.homeTouch()).height(this.homeTouch()).padding(S.Dp0).borderRadius(this.homeTouch()/2)
        .backgroundColor($r('app.color.eta_transparent'))
        .offset({x:this.conversationTitle?4:0,y:this.conversationTitle?2:0}).id('eta-history-open').accessibilityText($r('app.string.action_conversation_history'))
        .accessibilityDescription($r('app.string.sidebar_open'))
        .enabled(this.isEnabled).onClick(this.onOpenPane)
    } else { MiuixBackButton({ onAction: this.onBack }) }
  }
  @Builder private menu() {
    Menu() {
      MenuItem({ content: $r('app.string.action_new_conversation'), startIcon: $r('app.media.ic_rounded_add_comment') }).id('eta-new-conversation-menu')
        .enabled(this.isEnabled).onClick(() => { this.choose('new'); })
      if(this.canSelectMessages){MenuItem({content:$r('app.string.message_selection_start'),startIcon:$r('app.media.ic_rounded_checklist')}).id('pang-select-messages-more')
        .enabled(this.isEnabled).onClick(()=>{this.choose('select');})}
      if(this.conversationTitle&&this.controller?.canShareConversation()){
        MenuItem({content:$r('app.string.hig_share_conversation'),startIcon:$r('app.media.pang_chat_ios_share')})
          .id('chat-share-document').enabled(this.isEnabled).onClick(()=>this.choose('share'))
      }
      if(this.canFind&&this.conversationTitle){
        MenuItem({content:$r('app.string.find_chat_messages'),startIcon:$r('app.media.ic_rounded_search')})
          .id('chat-find-open').enabled(this.isEnabled).onClick(()=>{this.choose('find');})
      }
      if(this.canCompact){
        MenuItem({content:$r('app.string.context_compact_action'),startIcon:$r('app.media.ic_rounded_compress')})
          .id('context-compact-more').enabled(this.isEnabled).onClick(()=>this.choose('compact'))
      }
      if(this.onBrowser&&this.conversationTitle){
        MenuItem({content:$r('app.string.action_open_browser'),startIcon:$r('app.media.ic_rounded_language')})
          .id('pang-chat-browser').enabled(this.isEnabled).onClick(()=>this.choose('browser'))
      }
      // Terminal / Kimi Web require the C-class Linux environment and are hidden.
      // Auto-read only exists when a speech provider is configured; speech is not connected yet.
    }
  }
  @Builder private actions() {
    if (this.route === AppRouteName.Home && !this.diagnostics) {
      if(this.onBrowser&&!this.conversationTitle){
        Button({type:ButtonType.Normal}){
          Image($r('app.media.ic_rounded_language')).width(S.Dp22).height(S.Dp22).fillColor($r('app.color.pang_text_primary'))
        }.id('pang-chat-browser').accessibilityText($r('app.string.action_open_browser'))
          .width(this.homeTouch()).height(this.homeTouch()).padding(0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(this.isEnabled).onClick(()=>this.onBrowser?.())
      }
      if(this.portrait){
        Image(this.portrait).width(32).height(32).objectFit(ImageFit.Cover).borderRadius(16).id('pang-bound-avatar')
      }
      if(this.conversationTitle.length>0&&(this.backgroundCompacting||pangContextRing(this.contextUsage))){
        AgentContextUsageButton({usage:this.contextUsage,controller:this.controller,conversationId:this.statsConversationId,
          backgroundCompacting:this.backgroundCompacting,canCompact:this.canCompact,onCompact:this.onCompact})
      }
      if(this.conversationTitle.length===0&&this.localSearch){
        Button({type:ButtonType.Normal}){
          Stack({alignContent:Alignment.Center}){
            Image($r('app.media.pang_symbol_search')).width(S.Dp22).height(S.Dp22).fillColor($r('app.color.pang_text_primary'))
          }.width(S.Dp40).height(S.Dp40).borderRadius(S.Dp20).backgroundColor($r('app.color.pang_bar_button_fill'))
        }.width(this.homeTouch()).height(this.homeTouch()).padding(S.Dp0).borderRadius(this.homeTouch()/2)
          .backgroundColor($r('app.color.eta_transparent')).id('pang-home-local-search').accessibilityText($r('app.string.hub_settings_search'))
          .enabled(this.isEnabled).onClick(()=>this.onOpenLocalSearch())
      }else{
      Button({ type: ButtonType.Normal }) {
        Stack(){
          Image($r('app.media.pang_symbol_more_horiz')).width(S.Dp22).height(S.Dp22).fillColor($r('app.color.miuix_on_background'))
        }.width(S.Dp40).height(S.Dp40).borderRadius(S.Dp20).backgroundColor($r('app.color.pang_bar_button_fill'))
      }.width(this.homeTouch()).height(this.homeTouch()).padding(S.Dp0).borderRadius(this.homeTouch()/2)
        .backgroundColor($r('app.color.eta_transparent')).offset({x:this.conversationTitle?-4:0,y:this.conversationTitle?2:0}).id('eta-conversation-more').accessibilityText($r('app.string.action_more'))
        .enabled(this.isEnabled).onClick(() => { this.openMenu(); })
        .bindMenu(this.menuOpen, this.menu, {
          backgroundColor:$r('app.color.pang_surface_raised'),backgroundBlurStyle:BlurStyle.NONE,
          outlineColor:$r('app.color.pang_outline'),outlineWidth:S.Dp1,
          transition:TransitionEffect.opacity(0).animation({duration:PangMotion.Micro,curve:Curve.EaseOut}),
          onDisappear:()=>this.finishMenu()
        })
      }
    }
  }
  // HomeConversationTopBar.kt uses a single model action with a heading and
  // a middle-ellipsized caption. CappedFontScale applies to toolbar text only.
  @Builder private conversationHeading() {
    Column() {
      Text(this.conversationTitle).id('pang-chat-title').fontSize(F.Headline).lineHeight(F.HeadlineLineHeight+'fp').fontWeight(600).offset({y:3})
        .maxFontScale(1.3).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).width('100%')
      Row({space:S.Dp4}){
      Text(this.conversationModel||$r('app.string.model_not_selected')).id('pang-chat-subtitle').flexShrink(1).fontSize(F.Caption).lineHeight(F.CaptionLineHeight+'fp')
        .maxFontScale(1.3).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).ellipsisMode(EllipsisMode.CENTER)
        .fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
      if(this.queuedModel){
        Text($r('app.string.eta_model_next_turn')).id('pang-chat-model-next-turn').fontSize(F.Caption).lineHeight(F.CaptionLineHeight+'fp')
          .maxFontScale(1.3).maxLines(1).fontColor($r('app.color.pang_text_secondary'))
      }
      }.offset({y:3}).id(this.modelButtonId).width('100%').justifyContent(FlexAlign.Center)
        .enabled(this.isEnabled&&this.canChooseModel).accessibilityRole(AccessibilityRoleType.BUTTON)
        .accessibilityText($r('app.string.model_switch_current',this.currentModelName||this.conversationModel))
        .onClick(()=>{if(this.isEnabled&&this.canChooseModel&&!this.menuOpen)this.onChooseModel();})
    }.width('100%').height('100%').padding({left:S.Dp4,right:S.Dp4}).justifyContent(FlexAlign.Center)
      .id('pang-chat-title-model').enabled(this.isEnabled)
      .accessibilityRole(AccessibilityRoleType.BUTTON).accessibilityText(this.conversationTitle)
      .accessibilityDescription($r('app.string.model_switch_current',this.conversationModel))
      .onClick(()=>{
        if(!this.isEnabled||this.menuOpen)return;
        if(this.canChooseModel)this.onChooseModel();
        else this.getUIContext().getPromptAction().showToast({message:this.conversationModel?$r('app.string.eta_model_locked'):$r('app.string.model_not_selected')});
      })
  }
  @Builder private bar() {
    AdaptiveTopAppBar({ title: this.diagnostics ? $r('app.string.background_diagnostics_title') : (this.route===AppRouteName.Home&&this.conversationTitle?this.conversationTitle:etaRouteTitle(this.route)),
      homeActionSize:this.homeTouch()>G.MinTouchTarget?this.homeTouch():0,
      hasCompactTitle:this.conversationTitle.length>0,compactTitle:()=>{this.conversationHeading();},
      wide: this.isWide, compact: this.route === AppRouteName.Home && !this.diagnostics, navigationIcon: () => { this.navigationIcon(); }, actions: () => { this.actions(); } })
  }
  build(){
    if(this.find){ChatFindHeader({controller:this.controller,find:this.find})}
    else{TopBarBackdrop({pageKind:'chat',content:()=>{this.bar();}})}
  }
}

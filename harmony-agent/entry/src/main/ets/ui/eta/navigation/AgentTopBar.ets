// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppShell.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AppRouteName } from '../../../core/eta/routes';
import { AgentContextUsageUi } from '../../../core/eta/modelPicker';
import { pangContextRing } from '../../../core/pang/chat/contextRing';
import { AgentContextUsageButton } from '../components/AgentChatModelControls';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangSpacing as G } from '../../../core/eta/pangTokens';
import { AdaptiveTopAppBar } from '../components/AdaptiveTopAppBar';
import { MiuixBackButton } from '../components/MiuixBackButton';
import { TopBarBackdrop } from '../components/TopBarBackdrop';
import { etaRouteTitle } from './RouteTitles';

@Component
export struct AgentTopBar {
  @Prop portrait:string='';
  @Prop conversationTitle: string = '';
  @Prop canCompact:boolean=false;
  onBrowser:(()=>void)|undefined=undefined;
  onCompact:()=>void=()=>{};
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
  @Builder private navigationIcon() {
    if (this.route === AppRouteName.Home && !this.diagnostics) {
      Button({ type: ButtonType.Normal }) {
        if(this.conversationTitle.length===0){
          Stack({alignContent:Alignment.Center}){
            Image($r('app.media.pang_symbol_menu')).width(S.Dp22).height(S.Dp22)
              .fillColor($r('app.color.miuix_on_background')).matchTextDirection(true)
          }.width(S.Dp40).height(S.Dp40).borderRadius(S.Dp20).backgroundColor($r('app.color.pang_bar_button_fill'))
        }else{
          Image($r('app.media.pang_symbol_menu')).width(S.Dp24).height(S.Dp24)
            .fillColor($r('app.color.miuix_on_background')).matchTextDirection(true)
        }
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(S.Dp0).borderRadius(G.MinTouchTarget/2)
        .backgroundColor(this.conversationTitle.length===0?$r('app.color.eta_transparent'):$r('app.color.pang_bar_button_fill'))
        .id('eta-history-open').accessibilityText($r('app.string.action_conversation_history'))
        .enabled(this.isEnabled).onClick(this.onOpenPane)
    } else { MiuixBackButton({ onAction: this.onBack }) }
  }
  @Builder private menu() {
    Menu() {
      MenuItem({ content: $r('app.string.action_new_conversation'), startIcon: $r('app.media.ic_rounded_add_comment') }).id('eta-new-conversation-menu')
        .enabled(this.isEnabled).onClick(() => { this.menuOpen = false; this.onNewConversation(); })
      if(this.canSelectMessages){MenuItem({content:$r('app.string.message_selection_start'),startIcon:$r('app.media.ic_rounded_checklist')}).id('pang-select-messages-more')
        .enabled(this.isEnabled).onClick(()=>{this.menuOpen=false;this.onSelectMessages(this.openedSelectionToken,this.openedSelectionConversation);})}
      if(this.canCompact){
        MenuItem({content:$r('app.string.context_compact_action'),startIcon:$r('app.media.ic_rounded_compress')})
          .id('context-compact-more').onClick(()=>{this.menuOpen=false;this.onCompact();})
      }
      // Terminal / Kimi Web require the C-class Linux environment and are hidden.
      // Auto-read only exists when a speech provider is configured; speech is not connected yet.
    }
  }
  @Builder private actions() {
    if (this.route === AppRouteName.Home && !this.diagnostics) {
      if(this.onBrowser){
        Button({type:ButtonType.Normal}){
          Image($r('app.media.ic_rounded_language')).width(S.Dp22).height(S.Dp22).fillColor($r('app.color.pang_text_primary'))
        }.id('pang-chat-browser').accessibilityText($r('app.string.action_open_browser'))
          .width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(this.isEnabled).onClick(()=>this.onBrowser?.())
      }
      if(this.portrait){
        Image(this.portrait).width(32).height(32).objectFit(ImageFit.Cover).borderRadius(16).id('pang-bound-avatar')
      }
      if(this.conversationTitle.length>0&&pangContextRing(this.contextUsage)){
        AgentContextUsageButton({usage:this.contextUsage,canCompact:this.canCompact,onCompact:this.onCompact})
      }
      if(this.conversationTitle.length===0&&this.localSearch){
        Button({type:ButtonType.Normal}){
          Stack({alignContent:Alignment.Center}){
            Image($r('app.media.pang_symbol_search')).width(S.Dp22).height(S.Dp22).fillColor($r('app.color.pang_text_primary'))
          }.width(S.Dp40).height(S.Dp40).borderRadius(S.Dp20).backgroundColor($r('app.color.pang_bar_button_fill'))
        }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(S.Dp0).borderRadius(G.MinTouchTarget/2)
          .backgroundColor($r('app.color.eta_transparent')).id('pang-home-local-search').accessibilityText($r('app.string.hub_settings_search'))
          .enabled(this.isEnabled).onClick(()=>this.onOpenLocalSearch())
      }else{
      Button({ type: ButtonType.Normal }) {
        Image($r('app.media.pang_symbol_more_horiz')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_background'))
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(S.Dp0).borderRadius(G.MinTouchTarget/2)
        .backgroundColor($r('app.color.pang_bar_button_fill')).id('eta-conversation-more').accessibilityText($r('app.string.action_more'))
        .enabled(this.isEnabled).onClick(() => { this.openedSelectionToken=this.selectionPageToken;this.openedSelectionConversation=this.selectionConversationId;this.menuOpen = true; })
        .bindMenu(this.menuOpen, this.menu, { onDisappear: () => { this.menuOpen = false; } })
      }
    }
  }
  @Builder private bar() {
    AdaptiveTopAppBar({ title: this.diagnostics ? $r('app.string.background_diagnostics_title') : (this.route===AppRouteName.Home&&this.conversationTitle?this.conversationTitle:etaRouteTitle(this.route)),
      wide: this.isWide, compact: this.route === AppRouteName.Home && !this.diagnostics, navigationIcon: () => { this.navigationIcon(); }, actions: () => { this.actions(); } })
  }
  build() { TopBarBackdrop({ pageKind:'chat', content: () => { this.bar(); } }) }
}

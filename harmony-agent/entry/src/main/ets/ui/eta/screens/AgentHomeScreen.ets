// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/home/AgentHomeScreen.kt,
// ui/components/AgentChatBody.kt (EmptyChatState/SuggestionCard) @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { homeGreetingPeriod } from '../../../core/eta/homeGreeting';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { AgentChatInputBar } from '../components/AgentChatInputBar';
import { AgentChatBody } from '../components/AgentChatBody';
import { AgentConversationLoading } from '../components/AgentConversationLoading';
@Component
export struct AgentHomeScreen {
  @Prop @Watch('showMutation') state: ShellState = emptyShellState();
  @Prop keyboardVisible: boolean = false;
  controller: FoundationController | undefined = undefined;
  private shownMutation:string='';
  private showMutation():void{
    const target=this.state.mutation;if(!target){this.shownMutation='';return;}
    const key=target.conversationId+target.messageId+target.kind;if(key===this.shownMutation)return;this.shownMutation=key;
    const deleting=target.kind==='delete';
    const summary:ResourceStr=target.laterTurns>0?this.getUIContext().getHostContext()!.resourceManager.getIntPluralStringValueSync(
      deleting?$r('app.plural.conversation_delete_later_turns').id:$r('app.plural.conversation_regenerate_later_turns').id,target.laterTurns,target.laterTurns):
      deleting?$r('app.string.conversation_delete_message_body'):$r('app.string.conversation_regenerate_current_turn');
    this.getUIContext().showAlertDialog({title:deleting?$r('app.string.conversation_delete_message_title'):$r('app.string.conversation_regenerate_title'),message:summary,
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>this.controller?.dismissMessageMutation()},
      secondaryButton:{value:deleting?$r('app.string.action_delete'):$r('app.string.action_regenerate'),fontColor:deleting?$r('app.color.miuix_error'):$r('app.color.miuix_primary'),action:()=>{void this.controller?.confirmMessageMutation();}},
      cancel:()=>this.controller?.dismissMessageMutation()});
  }
  private greeting(): Resource {
    switch(homeGreetingPeriod(new Date().getHours())){
      case 'morning':return $r('app.string.eta_good_morning');
      case 'afternoon':return $r('app.string.eta_good_afternoon');
      case 'evening':return $r('app.string.eta_good_evening');
      case 'late':return $r('app.string.eta_good_late');
    }
  }
  private idleHome(): boolean {
    return this.state.ready&&!this.state.chat.active&&this.state.chat.rows.length===0&&!this.keyboardVisible;
  }
  @Builder private empty() {
    if (!this.keyboardVisible) {
      Column({space:S.Dp8}) {
        Image($r('app.media.pang_glyph')).width(S.Dp48).height(S.Dp48).fillColor($r('app.color.miuix_on_surface'))
        Text(this.greeting()).fontSize(T.Greeting).fontFamily('serif').fontColor($r('app.color.miuix_on_surface')).textAlign(TextAlign.Center)
        Text($r('app.string.ui_how_can_i_help_you_e75391')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).textAlign(TextAlign.Center)
      }.width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp20}).id('pang-home-greeting')
    }
  }
  build() {
    Column() {
      if(this.idleHome()){
        // Both elastic spacers belong to the outer Column, not to the greeting itself.
        Blank().layoutWeight(1)
        this.empty()
      }else{
        Column() {
          if(!this.state.ready){AgentConversationLoading({failed:!!this.state.error,onRetry:()=>{void this.controller?.initialize();}})}
          else if(this.state.chat.rows.length===0&&!this.state.chat.active){Blank().layoutWeight(1)}
          else {AgentChatBody({chat:this.state.chat,controller:this.controller})}
        }.width('100%').layoutWeight(1)
      }
      if(this.state.ready){
        // One live editor for empty and populated conversations; only the surrounding layout changes.
        Column(){AgentChatInputBar({state:this.state,controller:this.controller})}.width('100%')
          .padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp12}).backgroundColor($r('app.color.pang_canvas')).id('pang-home-composer-shell')
      }
      if(this.idleHome()){
        Blank().layoutWeight(1)
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas')).id('pang-home-layout')
  }
}

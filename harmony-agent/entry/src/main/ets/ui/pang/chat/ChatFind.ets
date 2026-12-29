// Ported from ui/components/ChatFind.kt. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { TypedText } from '../../../core/eta/typedText';
import { ChatFindView,emptyChatFind } from '../../../core/pang/chat/chatFind';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from '../../eta/components/EtaControls';

@Component
export struct ChatFindHeader{
  @Prop find:ChatFindView=emptyChatFind();
  controller?:FoundationController;
  private typed:TypedText=new TypedText();
  build(){
    Column(){
      Row(){
      Image($r('app.media.ic_rounded_search')).width(S.Dp22).height(S.Dp22)
        .fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
      TextInput({text:this.typed.show(this.find.query),placeholder:$r('app.string.find_chat_hint')})
        .id('chat-find-input').layoutWeight(1).fontSize(F.Body1).fontColor($r('app.color.pang_text_primary'))
        .placeholderColor($r('app.color.pang_text_secondary')).defaultFocus(true).enterKeyType(EnterKeyType.Search)
        .backgroundColor($r('app.color.eta_transparent')).cancelButton({style:CancelButtonStyle.INPUT})
        .onChange((value:string)=>this.controller?.findInChat?.edit(this.typed.typed(value)))
        .onSubmit(()=>this.controller?.findInChat?.move(1))
    }.width('100%').padding({left:S.Dp12,right:S.Dp4}).constraintSize({minHeight:S.Dp44})
      .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(S.Dp16)
    }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp6,bottom:S.Dp6})
  }
}

@Component
export struct ChatFindControls{
  @Prop find:ChatFindView=emptyChatFind();
  controller?:FoundationController;
  private status():ResourceStr{
    if(this.find.size)return $r('app.string.hig_match_number',this.find.current+1,this.find.size);
    if(this.find.loading)return $r('app.string.conversation_loading');
    if(this.find.query.trim()&&!this.find.failed)return $r('app.string.trace_res_no_matches');
    return '';
  }
  @Builder private arrow(next:boolean){
    Button({type:ButtonType.Normal}){
      Image(next?$r('app.media.ic_rounded_arrow_downward'):$r('app.media.ic_rounded_arrow_upward'))
        .fillColor($r('app.color.pang_text_primary')).width(S.Dp22).height(S.Dp22)
    }.width(S.Dp44).height(S.Dp44).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .id(next?'chat-find-next':'chat-find-previous')
      .accessibilityText(next?$r('app.string.hig_next_match'):$r('app.string.hig_previous_match'))
      .enabled(this.find.size>0&&!this.find.loading).onClick(()=>this.controller?.findInChat?.move(next?1:-1))
  }
  build(){
    Row(){
      this.arrow(false)
      this.arrow(true)
      Row(){
        Text(this.status()).id('chat-find-count').fontSize(F.Footnote1)
          .fontColor($r('app.color.pang_text_secondary')).flexShrink(1)
        if(this.find.more){Text('+').fontSize(F.Footnote1).fontColor($r('app.color.pang_text_secondary'))}
      }.layoutWeight(1)
      if(this.find.failed){
        EtaTextButton({text:$r('app.string.action_retry'),onAction:()=>this.controller?.findInChat?.retry()})
      }
      EtaTextButton({text:$r('app.string.action_done'),controlId:'chat-find-done',onAction:()=>this.controller?.closeChatFind()})
    }.width('100%').constraintSize({minHeight:S.Dp44}).padding({left:S.Dp12,right:S.Dp12})
  }
}

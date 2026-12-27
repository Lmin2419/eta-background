// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MessageSelection.kt and AgentChatBody.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Local selected-text preview and cancel only.
import { FoundationController } from '../../../core/foundation/controller';
import { ChatMessageSelectionView,emptyChatMessageSelection } from '../../../core/pang/data/presentedChatSelection';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';

@Component
export struct ChatMessageSelectionBar {
  @Prop selection:ChatMessageSelectionView=emptyChatMessageSelection();
  controller:FoundationController|undefined=undefined;
  private mountedId:string='';
  private mountedSession:number=0;
  aboutToAppear():void{this.mountedId=this.selection.conversationId;this.mountedSession=this.selection.session;}
  private countLabel():ResourceStr {
    const count=this.selection.selectedIds.length;
    try{const value=this.getUIContext().getHostContext()!.resourceManager.getIntPluralStringValueSync($r('app.plural.message_selection_count').id,count,count);if(typeof value==='string'&&value.trim())return value;}catch(_){}
    // Exact localized Android plural pattern as a direct string when the
    // platform plural service is unavailable (particularly Previewer).
    return $r('app.string.pang_message_selection_count_fallback',String(count));
  }
  build(){
    Column({space:S.Dp8}){
      EtaTextButton({controlId:'pang-selected-long-image-open',text:$r('app.string.longimage39_preview'),isEnabled:this.selection.selectedIds.length>0,fill:true,onAction:()=>{
        this.controller?.openSelectedLongImage(this.selection.pageToken,this.mountedId,this.mountedSession);
      }})
      Row(){Text(this.countLabel()).id('pang-message-selection-count').fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        EtaTextButton({controlId:'pang-message-selection-cancel',text:$r('app.string.action_cancel'),onAction:()=>this.controller?.cancelMessageSelection(this.mountedId,this.mountedSession)})
      }.width('100%').height(S.Dp56).padding({left:S.Dp18,right:S.Dp8}).borderRadius(S.Dp28).backgroundColor($r('app.color.pang_surface_sunken'))
    }.width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp12}).backgroundColor($r('app.color.pang_canvas')).id('pang-message-selection-bar')
  }
}

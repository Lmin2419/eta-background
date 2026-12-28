// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatQueueStrip.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { QueuedMessageUi } from '../../../core/eta/model/conversation';
import { EtaComponentSizes as S, EtaQueueDefaults as Q, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { renderKey } from '../../../core/eta/renderKey';
import { attachmentLabel } from '../../../core/pang/media/attachmentKeys';
import { maskPangQueuePreview } from '../../../core/pang/chat/queuePreview';
import { PangTypography as T, PangShapes as SH, PangSpacing as G, PangMotion as PM } from '../../../core/eta/pangTokens';
@Component
export struct AgentChatQueueStrip {
  @Prop @Watch('reset') items:QueuedMessageUi[]=[];
  @Prop streaming:boolean=false;
  onSteer:(id:string)=>void=()=>{};
  onRecall:(id:string)=>void=()=>{};
  onRemove:(id:string)=>void=()=>{};
  @State private expanded:boolean=false;
  private reset():void{if(this.items.length<=1)this.expanded=false;}
  @Builder private preview(item:QueuedMessageUi,index:number){
    Text(maskPangQueuePreview(item.content||attachmentLabel(item.attachments?.[0]||''))).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      .constraintSize({minHeight:G.MinTouchTarget}).padding(S.Dp4).borderRadius(S.Dp6).layoutWeight(1).id('pang-chat-queue-preview-'+index).onClick(()=>this.onRecall(item.id))
  }
  @Builder private actions(item:QueuedMessageUi){Row(){
    if(!item.immediateInterrupt){Button({type:ButtonType.Normal}){Image(this.streaming?$r('app.media.pang_symbol_bolt'):$r('app.media.pang_symbol_arrow_upward')).width(S.Dp15).height(S.Dp15).fillColor($r('app.color.pang_text_secondary'))}
      .width(G.MinTouchTarget).height(G.MinTouchTarget).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.chat_queue_steer_now')).onClick(()=>this.onSteer(item.id))}
    Button({type:ButtonType.Normal}){Image($r('app.media.pang_symbol_close')).width(S.Dp14).height(S.Dp14).fillColor($r('app.color.miuix_on_surface_variant_actions'))}
      .width(G.MinTouchTarget).height(G.MinTouchTarget).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.chat_queue_remove')).onClick(()=>this.onRemove(item.id))
  }}
  build(){if(this.items.length){Column(){
    Row(){Row({space:S.Dp6}){
      Image($r('app.media.pang_symbol_schedule')).width(S.Dp16).height(S.Dp16).fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
      Text(this.items[0].immediateInterrupt?$r('app.string.chat_queue_interrupting'):$r('app.string.chat_queue_status'))
        .fontSize(T.Footnote).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_secondary'))
      if(this.items.length>1){
        Text(String(this.items.length)).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).padding({left:S.Dp6,right:S.Dp6,top:S.Dp2,bottom:S.Dp2})
          .backgroundColor($r('app.color.pang_control_fill')).borderRadius(S.Dp24).id('pang-chat-queue-count')
        Image($r('app.media.pang_symbol_keyboard_arrow_down')).width(S.Dp14).height(S.Dp14).fillColor($r('app.color.pang_text_secondary')).rotate({angle:this.expanded?Q.ChevronExpandedDegrees:S.Dp0})
      }
    }.padding({left:S.Dp2,right:S.Dp2,top:S.Dp4,bottom:S.Dp4}).borderRadius(SH.Xs).id('pang-chat-queue-expand')
      .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).accessibilityGroup(true)
      .accessibilityDescription(this.items.length>1?
        this.getUIContext().getHostContext()?.resourceManager.getStringSync((this.expanded?$r('app.string.speech_collapse'):$r('app.string.speech_expand')).id)||'':'')
      .onClick(this.items.length>1?()=>{this.getUIContext().animateTo({duration:PM.Micro},()=>{this.expanded=!this.expanded;});}:undefined)
      if(!this.expanded){Blank().width(S.Dp8);this.preview(this.items[0],0);this.actions(this.items[0])}else{Blank()}
    }.padding({left:S.Dp12,right:S.Dp6,top:S.Dp4,bottom:S.Dp4}).width('100%')
    if(this.expanded){Scroll(){Column(){ForEach(this.items,(item:QueuedMessageUi,index:number)=>{Column(){
      Divider().strokeWidth(S.Dp0_5).color($r('app.color.eta_queue_divider')).margin({left:S.Dp12,right:S.Dp12})
      Row({space:S.Dp8}){Text(String(index+1)).fontSize(F.Footnote2).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface_variant_summary'));this.preview(item,index);this.actions(item)}
        .padding({left:S.Dp14,right:S.Dp6,top:S.Dp3,bottom:S.Dp3}).width('100%').id('pang-chat-queue-item-'+index)
    }},(item:QueuedMessageUi)=>renderKey(item.id,item))}.width('100%')}.width('100%').constraintSize({maxHeight:Q.QueueExpandedMaxHeight}).scrollBar(BarState.Auto).padding({bottom:S.Dp4})}
  }.width('100%').id('pang-chat-queue-strip').backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(this.expanded?SH.Md:S.Dp48).clip(true)}}
}

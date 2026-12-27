// Ported local plaintext viewer layout from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// The host supplies only a fresh validated selected-text page receipt. No URI,
// file reading, browser/link interpretation, sending or saving is performed.
import { LocalTextPage } from '../../../core/pang/media/selectedTextPreview';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangSpacing as P,PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct SelectedTextDocumentViewer {
  pages:readonly LocalTextPage[]=[];
  onClose:()=>void=()=>{};
  @State private index:number=0;
  private scroller:Scroller=new Scroller();
  private current():LocalTextPage|undefined{return this.pages[this.index];}
  private move(delta:number):void{
    const next=this.index+delta;
    if(next<0||next>=this.pages.length)return;
    this.index=next;
    try{this.scroller.scrollEdge(Edge.Top);}catch(_){}
  }
  build(){
    Column(){
      Row(){
        Text(this.current()?.slice.displayName||'').fontSize(T.Headline).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1).id('pang-selected-text-name')
        Button({type:ButtonType.Normal}){
          Image($r('app.media.ic_rounded_close')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
        }.width(P.MinTouchTarget).height(P.MinTouchTarget).padding(S.Dp0)
          .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.action_close'))
          .id('pang-selected-text-close').onClick(()=>this.onClose())
      }.width('100%').padding({left:P.Lg,right:S.Dp6})
      if(this.current()){
        Scroll(this.scroller){
          Column(){
            ForEach(this.current()?.slice.text.split('\n')||[],(line:string,i:number)=>{
              Text(line).fontSize(T.Body).lineHeight(T.BodyLineHeight)
                .fontColor($r('app.color.pang_text_primary')).width('100%')
                .padding({top:S.Dp3,bottom:S.Dp3}).id('pang-selected-text-line-'+((this.current()?.first||1)+i))
            },(_line:string,i:number)=>String((this.current()?.first||1)+i))
          }.width('100%').padding(P.Lg).alignItems(HorizontalAlign.Start)
        }.width('100%').layoutWeight(1).align(Alignment.TopStart).scrollBar(BarState.Auto).id('pang-selected-text-scroll')
        if((this.current()?.slice.count||0)>1){
          Row(){
            // Read the changing page index inside each Button's native update
            // closure. A Builder's by-value enabled argument stayed at page one.
            Button({type:ButtonType.Normal}){
              Image($r('app.media.ic_rounded_chevron_left')).width(S.Dp24).height(S.Dp24)
                .fillColor(this.index>0?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
            }.width(P.MinTouchTarget).height(P.MinTouchTarget).padding(S.Dp0)
              .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.doc_previous'))
              .enabled(this.index>0).id('pang-selected-text-prev').onClick(()=>this.move(-1))
            Text($r('app.string.doc_line_number',this.current()?.first||1,this.current()?.slice.count||1))
              .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
              .layoutWeight(1).id('pang-selected-text-position')
            Button({type:ButtonType.Normal}){
              Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp24).height(S.Dp24)
                .fillColor(this.index+1<this.pages.length&&this.pages[this.index]?.slice.more===true?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
            }.width(P.MinTouchTarget).height(P.MinTouchTarget).padding(S.Dp0)
              .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.doc_next'))
              .enabled(this.index+1<this.pages.length&&this.pages[this.index]?.slice.more===true)
              .id('pang-selected-text-next').onClick(()=>this.move(1))
          }.width('100%').padding({left:P.Sm,right:P.Sm})
        }
      }else{
        Text($r('app.string.doc_unavailable')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          .padding(P.Lg).layoutWeight(1).id('pang-selected-text-unavailable')
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
      .id('pang-selected-text-viewer')
  }
}

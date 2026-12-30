// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { PreviewCell, PreviewRow } from '../../../core/pang/media/tablePreview';

@Component
export struct AttachmentTable {
  @Prop @Watch('rewind') rows:PreviewRow[]=[];
  private scroller:Scroller=new Scroller();
  private attached:boolean=false;
  private rewind():void {
    if(this.attached)this.scroller.scrollTo({xOffset:0,yOffset:0});
  }
  @Builder private row(cells:PreviewCell[]){
    Row(){
      ForEach(cells,(cell:PreviewCell)=>{
        Column(){
          Text(cell.text).id('attachment-table-cell-'+(cell.address||'origin')).width('100%')
            .fontSize(T.Subhead).lineHeight(T.SubheadLineHeight+'fp').wordBreak(WordBreak.BREAK_ALL)
            .fontColor($r('app.color.pang_text_primary')).copyOption(CopyOptions.LocalDevice)
        }.width(cell.rowHeading?S.Dp64:132).alignSelf(ItemAlign.Stretch).padding(S.Dp10).margin(S.Dp1)
          .backgroundColor(cell.label?$r('app.color.pang_surface_sunken'):
            cell.target?$r('app.color.pang_accent_soft'):$r('app.color.pang_surface'))
      })
    }.alignItems(VerticalAlign.Top)
  }
  build(){
    Scroll(this.scroller){
      Column(){
        ForEach(this.rows,(row:PreviewRow)=>{this.row(row.cells)})
      }.padding(S.Dp12)
    }.id('attachment-table-grid').align(Alignment.TopStart).width('100%')
      .scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto)
      .onAppear(()=>{this.attached=true;}).onDisappear(()=>{this.attached=false;})
  }
}

// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { sheetRelease } from '../../../core/pang/chat/sheetRelease';

// Use a native bottom sheet for window insets, dismissal and keyboard handling.
// The centered handle owns only its own vertical drag, never body scrolling.
@Component
export struct EtaSheetFrame {
  @Require @Prop title:Resource;
  @Prop closeId:string='eta-sheet-close';
  @Prop expanded:boolean=false;
  @Prop viewport:number=0;
  @Prop allowDismiss:boolean=true;
  @Prop scrollInsideBody:boolean=false;
  onExpanded:(value:boolean)=>void=(_value:boolean):void=>{};
  onDismiss:()=>void=():void=>{};
  @BuilderParam body:()=>void;
  private frameHeight:number=1;
  @State private headerHeight:number=44;
  private release(event:GestureEvent):void{
    const action=sheetRelease(this.expanded,this.allowDismiss,event.offsetY,this.frameHeight,event.velocityY);
    if(action==='dismiss')this.onDismiss();
    if(action==='expand'||action==='collapse')this.onExpanded(action==='expand');
  }
  @Builder private header(){
    Button({type:ButtonType.Normal}){
      Row(){}.width(40).height(4).borderRadius(2).backgroundColor($r('app.color.pang_outline'))
    }.width('50%').height(24).padding(0).backgroundColor($r('app.color.eta_transparent')).id('eta-sheet-resize')
      .accessibilityText(this.expanded?$r('app.string.hig_sheet_half'):$r('app.string.hig_sheet_expand'))
      .onClick(()=>this.onExpanded(!this.expanded))
      .gesture(PanGesture({direction:PanDirection.Vertical}).onActionEnd((event:GestureEvent)=>this.release(event)))
    Row({space:8}){
      if(this.allowDismiss){Blank().width(44)}
      Text(this.title).fontColor($r('app.color.pang_text_primary')).fontSize(T.Headline)
        .fontWeight(FontWeight.Medium).textAlign(TextAlign.Center).layoutWeight(1)
      if(this.allowDismiss){
        Button({type:ButtonType.Circle}){
          Stack(){
            Image($r('app.media.ic_rounded_close')).width(16).height(16).fillColor($r('app.color.pang_text_secondary'))
          }.width(30).height(30).borderRadius(15).backgroundColor($r('app.color.pang_surface_sunken'))
        }.width(44).height(44).backgroundColor($r('app.color.eta_transparent')).padding(0)
          .accessibilityText($r('app.string.action_close')).id(this.closeId).onClick(()=>this.onDismiss())
      }
    }.width('100%').constraintSize({minHeight:44}).flexShrink(0)
      .onAreaChange((_old:Area,value:Area)=>{this.headerHeight=Number(value.height);})
  }
  private bodyLimit():number|undefined {
    // Measure against the host, never against the FIT_CONTENT sheet itself.
    return this.viewport>0?Math.max(1,this.viewport-10-(this.expanded?0:8)-16-24-16-this.headerHeight):undefined;
  }
  build(){
    Column(){
      Column(){
        this.header()
        if(this.scrollInsideBody){
          // Keep fixed controls outside their list's scroll and IME offset.
          Column(){this.body()}.width('100%').alignItems(HorizontalAlign.Start).flexShrink(1)
            .constraintSize({maxHeight:this.bodyLimit()}).margin({top:16})
        }else{
          Scroll(){this.body()}.width('100%').align(Alignment.Top).flexShrink(1)
            .constraintSize({maxHeight:this.bodyLimit()}).margin({top:16}).id('eta-sheet-body')
        }
      }.width('100%').height(this.expanded?'100%':undefined).constraintSize({maxWidth:600,maxHeight:'100%'})
        .padding({left:16,right:16,bottom:16}).backgroundColor($r('app.color.pang_surface_raised'))
        .borderRadius({topLeft:R.Xl,topRight:R.Xl,bottomLeft:this.expanded?0:R.Xl,bottomRight:this.expanded?0:R.Xl})
        .clip(true).onAreaChange((_old:Area,value:Area)=>{this.frameHeight=Number(value.height);})
    }.width('100%').padding({left:this.expanded?0:8,right:this.expanded?0:8,bottom:this.expanded?0:8})
  }
}

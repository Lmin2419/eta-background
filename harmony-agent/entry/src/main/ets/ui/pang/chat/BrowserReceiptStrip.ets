// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/BrowserReceiptStrip.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BrowserReceipt,BrowserReceiptOwner } from '../../../core/eta/browser/browserStrip';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct BrowserReceiptStrip {
  @Prop @Watch('refresh') ownerId:string='';
  @Consume('pangBrowserReceiptOwner') private owner:BrowserReceiptOwner={read:(_id:string):BrowserReceipt[]=>[],open:(_id:string):void=>{}};
  @State private rows:BrowserReceipt[]=[];
  private release:(()=>void)|undefined=undefined;
  aboutToAppear():void{this.refresh();this.release=this.owner.watch?.(()=>this.refresh());}
  aboutToDisappear():void{this.release?.();this.release=undefined;this.rows=[];}
  private refresh():void{this.rows=this.owner.read(this.ownerId);}
  private label(action:string):Resource{
    switch(action){
      case 'input':return $r('app.string.tool_input_text');
      case 'click':return $r('app.string.tool_tap');
      case 'open':return $r('app.string.action_open');
      case 'scroll':return $r('app.string.tool_scroll');
      case 'snapshot':return $r('app.string.tool_browser_preview');
      case 'back':return $r('app.string.browser_back');
      default:return $r('app.string.tool_browser_use');
    }
  }
  @Builder private tile(item:BrowserReceipt,index:number){
    Column({space:4}){
      Stack(){
        if(item.preview&&!item.sensitive){
          Image(item.preview).width('100%').height('100%').objectFit(ImageFit.Cover).accessibilityText(this.label(item.action))
          if(item.x!==undefined&&item.y!==undefined){
            Stack(){
              Row(){}.width(4.8).height(4.8).borderRadius(3).backgroundColor($r('app.color.pang_accent'))
            }.width(16).height(16).borderRadius(8).backgroundColor($r('app.color.pang_accent_soft'))
              .border({width:1.4,color:$r('app.color.pang_accent')}).position({x:item.x*108-8,y:item.y*68-8})
          }
        }else{
          Column({space:3}){
            Image(item.sensitive?$r('app.media.ic_rounded_lock'):$r('app.media.ic_rounded_language')).width(16).height(16)
              .fillColor($r('app.color.pang_text_secondary'))
            if(item.sensitive){
              Text($r('app.string.browser_stage_sensitive_hidden')).fontSize(T.Micro).fontColor($r('app.color.pang_text_secondary'))
                .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).id('browser-receipt-sensitive')
            }
          }
        }
      }.height(68).width('100%').borderRadius(6).clip(true).backgroundColor($r('app.color.miuix_surface_container_high'))
      Text(this.label(item.action)).fontSize(T.Micro).lineHeight(T.MicroLineHeight).width('100%')
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.pang_text_primary'))
    }.width(118).padding(5).backgroundColor($r('app.color.miuix_surface_container')).borderRadius(10)
      .border({width:0.5,color:$r('app.color.pang_outline')}).id('browser-receipt-'+String(index+1))
      .accessibilityText($r('app.string.ui_open_current_browser_58358e')).onClick(()=>this.owner.open(this.ownerId))
  }
  build(){
    if(this.rows.length){
      Column({space:6}){
        Row(){
          Text($r('app.string.browser_stage_receipt_strip')).layoutWeight(1).fontSize(F.Footnote2)
            .fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_secondary'))
          Text(String(this.rows.length)).fontSize(F.Footnote2).fontColor($r('app.color.pang_text_secondary'))
        }.width('100%')
        Scroll(){
          Row({space:8}){
            ForEach(this.rows,(item:BrowserReceipt,index:number)=>{this.tile(item,index)},(item:BrowserReceipt,index:number)=>item.id+'-'+index+'-'+Boolean(item.preview))
          }.padding({right:4})
        }.scrollable(ScrollDirection.Horizontal).width('100%').align(Alignment.Start).scrollBar(BarState.Off)
      }.width('100%').id('browser-receipt-strip')
    }
  }
}

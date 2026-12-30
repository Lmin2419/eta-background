// DesktopSessionsScreen.kt, ListEmptyState.kt and EtaShimmer.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct DesktopEmptyState {
  @Prop title:ResourceStr='';
  @Prop summary:ResourceStr='';
  @Prop label:ResourceStr='';
  @Prop controlId:string='';
  @Prop search:boolean=false;
  @Prop available:boolean=true;
  onAction:()=>void=()=>{};
  build(){
    Column(){
      Image(this.search?$r('app.media.pang_paw_thinking'):$r('app.media.pang_paw_listening'))
        .width(56).height(56).objectFit(ImageFit.Contain).accessibilityLevel('no')
      Text(this.title).fontSize(T.Headline).lineHeight(T.HeadlineLineHeight+'fp').fontWeight(600)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).margin({top:16})
      if(this.summary){
        Text(this.summary).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight+'fp').textAlign(TextAlign.Center)
          .fontColor($r('app.color.pang_text_secondary')).margin({top:6})
      }
      Button(this.label).id(this.controlId).constraintSize({minHeight:44})
        .responseRegion({x:0,y:-2,width:'100%',height:S.MinTouchTarget})
        .fontSize(T.Callout).fontWeight(FontWeight.Normal).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
        .padding({left:16,right:16}).margin({top:20}).enabled(this.available).onClick(()=>this.onAction())
    // The surrounding screen already supplies 16 of the 24 horizontal vp.
    }.width('100%').padding({top:32,bottom:32,left:8,right:8})
  }
}

@Component
export struct DesktopRegistryLoading {
  build(){
    Column({space:18}){
      ForEach(['62%','48%','70%','55%','66%','42%'],(width:string)=>{
        Row({space:24}){
          Row(){
            Row().width(width).height(12).borderRadius(6).backgroundColor($r('app.color.pang_control_fill'))
          }.layoutWeight(1)
          Row().width(36).height(10).borderRadius(5).backgroundColor($r('app.color.pang_control_fill'))
        }.width('100%').padding({left:12,right:12,top:4,bottom:4})
      },(width:string)=>width)
    }.width('100%').padding({top:8}).id('desktop-list-loading').accessibilityLevel('no-hide-descendants')
  }
}

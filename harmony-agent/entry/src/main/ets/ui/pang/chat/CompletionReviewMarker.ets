// Ported from ui/components/ChatMessageItem.kt InfoMarker @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
@Component
export struct CompletionReviewMarker {
  @Prop failures:number=0;
  @State private expanded:boolean=false;
  build(){
    Column(){
      Row(){
        Image($r('app.media.ic_rounded_checklist')).width(16).height(16).margin({right:6})
          .fillColor($r('app.color.miuix_on_surface_variant_summary'))
        Text($r('app.string.completion_review_marker')).fontSize(12).maxLines(2).flexShrink(1)
          .textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        Image($r('app.media.ic_rounded_chevron_right')).width(16).height(16)
          .rotate({angle:this.expanded?90:0}).fillColor($r('app.color.miuix_on_surface_variant_summary'))
      }.padding({left:12,right:12,top:6,bottom:6}).borderRadius(999)
        .backgroundColor($r('app.color.miuix_surface_container_high'))
        .id('chat-completion-review').onClick(()=>{this.expanded=!this.expanded;})
      if(this.expanded){
        Text($r('app.plural.completion_review_details',this.failures,this.failures)).fontSize(13).margin({top:6})
          .fontColor($r('app.color.miuix_on_surface_variant_summary')).copyOption(CopyOptions.LocalDevice)
          .id('chat-completion-review-details')
      }
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}

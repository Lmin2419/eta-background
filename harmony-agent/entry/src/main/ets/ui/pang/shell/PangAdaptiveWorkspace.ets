// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptiveWorkspace.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { WorkspaceMetrics as W, WorkspacePaneSizes, workspacePaneSizes } from '../../../core/pang/shell/workspaceSizing';
import { EmptyEtaSlot } from '../../eta/components/EtaCard';

@Component
export struct PangAdaptiveWorkspace {
  @Prop @Watch('publishDetailWidth') showList:boolean=true;
  @Prop @Watch('publishDetailWidth') preferredListVp:number=W.DefaultListWidth;
  @BuilderParam listContent:()=>void=EmptyEtaSlot;
  @BuilderParam railContent:()=>void=EmptyEtaSlot;
  @BuilderParam detailContent:()=>void=EmptyEtaSlot;
  initialViewportVp:number=0;
  @Prop canResize:boolean=true;
  onMeasureWidth:(width:number)=>void=()=>{};
  @State @Watch('publishDetailWidth') private viewportVp:number=0;
  // A route may add or remove the list before the previous frame node is remeasured.
  @Provide('pangDetailWidthVp') private detailWidthVp:number=0;
  private publishDetailWidth():void{this.detailWidthVp=this.sizes().detailVp;}
  aboutToAppear():void{this.viewportVp=this.initialViewportVp;this.publishDetailWidth();}

  onResizeEnd:(width:number)=>void=()=>{};
  @State @Watch('publishDetailWidth') private draggingVp:number=0;
  private startWidth:number=0;
  private sizes():WorkspacePaneSizes{return workspacePaneSizes(this.viewportVp,this.draggingVp||this.preferredListVp,this.showList);}
  build(){
    Row(){
      if(this.sizes().railVp>0){
        Column(){this.railContent()}
          .id('pang-workspace-rail').width(this.sizes().railVp).height('100%').clip(true)
      }
      if(this.sizes().listVp>0){
        Stack({alignContent:Alignment.End}){
          Column(){this.listContent()}.width('100%').height('100%')
          Column(){
            if(this.viewportVp>W.ListMinWidth+W.DetailMinWidth){
              Column().height(36).width(3).borderRadius(2).backgroundColor($r('app.color.pang_outline_strong'))
            }
          }.width(12).height('100%').justifyContent(FlexAlign.Center).id('pang-workspace-divider')
            .accessibilityText($r('app.string.fold37_resize'))
            .enabled(this.canResize&&this.viewportVp>W.ListMinWidth+W.DetailMinWidth)
            .gesture(PanGesture({direction:PanDirection.Horizontal,distance:2})
              .onActionStart(()=>{this.startWidth=this.sizes().listVp;})
              .onActionUpdate((event:GestureEvent)=>{
                this.draggingVp=workspacePaneSizes(this.viewportVp,this.startWidth+event.offsetX).listVp;
              })
              .onActionCancel(()=>{this.draggingVp=0;})
              .onActionEnd(()=>{
                if(this.draggingVp>0)this.onResizeEnd(this.draggingVp);
                this.draggingVp=0;
              }))
        }
          .id('pang-workspace-list').width(this.sizes().listVp).height('100%').clip(true)
          .backgroundColor($r('app.color.pang_grouped_canvas'))
          .border({width:{right:0.5},color:$r('app.color.pang_outline_strong')})
      }
      // One detail slot, not one per breakpoint. Never key or duplicate the editor.
      Column(){this.detailContent()}
        .id('pang-workspace-detail').layoutWeight(1).height('100%').clip(true)
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
      .onAreaChange((_old,area)=>{
        const width=Number(area.width);
        if(Number.isFinite(width)&&width>0&&width!==this.viewportVp){
          this.viewportVp=width;
          this.onMeasureWidth(width);
        }
      })
  }
}

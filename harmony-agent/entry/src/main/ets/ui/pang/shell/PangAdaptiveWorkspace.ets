// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptiveWorkspace.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Component candidate: the permanent detail slot and fixed list/rail sizing.
// Persisted divider resizing, route projection, and fold lifecycle are not yet integrated.
import { WorkspaceMetrics as W, WorkspacePaneSizes, workspacePaneSizes } from '../../../core/pang/shell/workspaceSizing';
import { EmptyEtaSlot } from '../../eta/components/EtaCard';

@Component
export struct PangAdaptiveWorkspace {
  @Prop showList:boolean=true;
  @Prop preferredListVp:number=W.DefaultListWidth;
  @BuilderParam listContent:()=>void=EmptyEtaSlot;
  @BuilderParam railContent:()=>void=EmptyEtaSlot;
  @BuilderParam detailContent:()=>void=EmptyEtaSlot;
  @State private viewportVp:number=0;
  private sizes():WorkspacePaneSizes{return workspacePaneSizes(this.viewportVp,this.preferredListVp,this.showList);}
  build(){
    Row(){
      if(this.sizes().railVp>0){
        Column(){this.railContent()}
          .id('pang-workspace-rail').width(this.sizes().railVp).height('100%').clip(true)
      }
      if(this.sizes().listVp>0){
        Column(){this.listContent()}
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
        if(Number.isFinite(width)&&width>=0&&width!==this.viewportVp)this.viewportVp=width;
      })
  }
}

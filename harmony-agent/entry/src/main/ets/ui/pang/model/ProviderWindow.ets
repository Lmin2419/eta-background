// AgentAppTheme.kt @ bc970716, compactWindowDensity. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { providerWindowScale } from '../../../core/pang/model/providerWindow';
import { EmptyEtaSlot } from '../../eta/components/EtaCard';

@Component
export struct ProviderWindow {
  @BuilderParam body:()=>void=EmptyEtaSlot;
  @State private factor:number=1;
  build(){
    Stack({alignContent:Alignment.TopStart}){
      Column(){this.body()}.width(100/this.factor+'%').height(100/this.factor+'%')
        .scale({x:this.factor,y:this.factor,centerX:'0%',centerY:'0%'})
    }.width('100%').height('100%').clip(true)
      .onAreaChange((_old,area)=>{
        const next=providerWindowScale(Number(area.width));
        if(this.factor!==next)this.factor=next;
      })
  }
}

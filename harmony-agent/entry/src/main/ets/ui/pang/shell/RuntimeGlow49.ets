import { VisibleMotion } from '../../../platform/WindowMotion';
import { breath } from '../../../core/eta/windowMotion';
// Ported from ui/AppearanceSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AppearanceSettings,defaultAppearance } from '../../../core/eta/appearanceSettings';
import { glowColors } from '../../../core/eta/appearanceColors';

@Component
export struct RuntimeGlow49 {
  @Prop settings:AppearanceSettings=defaultAppearance();
  @Prop shape:number=2;
  @Prop seed:number=-1;
  @State private opacityValue:number=.42;
  private motion:VisibleMotion=new VisibleMotion();
  aboutToDisappear():void{this.motion.stop();}
  private stops():Array<[ResourceColor,number]>{
    const tones=glowColors(this.settings,this.seed<0?null:this.seed);
    const result:Array<[ResourceColor,number]>=[];
    for(let i=0;i<tones.length;i++)result.push([tones[i],i/(tones.length-1)]);
    return result;
  }
  build(){
    Stack({alignContent:Alignment.TopStart}){
      Row().width('100%').height(3).linearGradient({angle:90,colors:this.stops()})
      if(this.shape===0){
        Row().width('100%').height(3).linearGradient({angle:270,colors:this.stops()}).align(Alignment.BottomStart)
          .position({x:0,y:'100%'}).translate({y:-3})
        Column().height('100%').width(3).linearGradient({angle:180,colors:this.stops()})
        Column().height('100%').width(3).linearGradient({angle:0,colors:this.stops()})
          .position({x:'100%',y:0}).translate({x:-3})
      }
    }.width('100%').height('100%').id(this.shape===0?'pang-glow-edge':'pang-glow-top')
      .opacity(this.opacityValue).hitTestBehavior(HitTestMode.None).accessibilityLevel('no-hide-descendants')
      .onVisibleAreaChange([0],(visible:boolean,ratio:number)=>{
        this.motion.setVisible(this.getUIContext(),visible&&ratio>0,
          (time:number|null)=>{this.opacityValue=.42+.34*breath(time,1700);});
      })
  }
}

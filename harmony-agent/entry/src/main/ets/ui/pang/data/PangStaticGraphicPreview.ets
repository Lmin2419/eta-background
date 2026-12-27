// Native static geometry subset for the app-local selected graphic artifact.
// Only numeric-derived percentage coordinates and checked opaque RGB fill values
// reach native Rect/Circle. No source, browser, image loader, or input actions.
import { StaticGraphicViewShape,StaticGraphicView } from '../../../core/pang/data/staticGraphic';
import { PangSpacing as S,PangShapes as R } from '../../../core/eta/pangTokens';
@Component
export struct PangStaticGraphicPreview {
  @Prop view:StaticGraphicView|null=null;
  build(){
    if(this.view){
      Column(){
        Stack({alignContent:Alignment.TopStart}){
          ForEach(this.view.shapes,(shape:StaticGraphicViewShape,index:number)=>{
            if(shape.kind==='rect'){
              Rect().width(shape.width).height(shape.height).fill(shape.fill)
                .position({x:shape.x,y:shape.y}).hitTestBehavior(HitTestMode.None)
                .id('pang-static-graphic-rect-'+index)
            }else{
              Circle().width(shape.width).height(shape.height).fill(shape.fill)
                .position({x:shape.x,y:shape.y}).hitTestBehavior(HitTestMode.None)
                .id('pang-static-graphic-circle-'+index)
            }
          },(shape:StaticGraphicViewShape,index:number)=>JSON.stringify([index,shape.kind,shape.x,shape.y,shape.width,shape.height,shape.fill]))
        }.width('100%').constraintSize({maxWidth:Math.min(420,320*this.view.ratio)})
          .aspectRatio(this.view.ratio).backgroundColor($r('app.color.pang_surface')).clip(true)
          .id('pang-static-graphic-canvas').alignSelf(ItemAlign.Center)
      }.width('100%').padding(S.Md).backgroundColor($r('app.color.pang_surface_raised'))
        .borderRadius(R.Md).id('pang-static-graphic-preview')
    }
  }
}

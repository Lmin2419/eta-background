// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DocumentPivot, DocumentTransform, moveDocumentImage, originalDocumentView } from '../../../core/pang/media/documentImage';

@Component
export struct DocumentZoomImage {
  @Prop @Watch('resetPage') source:string='';
  @Prop @Watch('resetPage') pageNumber:number=1;
  @Prop label:string='';
  onInvalid:(source:string)=>void=()=>{};
  @State private pose:DocumentTransform=originalDocumentView();
  private started:DocumentTransform|undefined=undefined;
  private pivot:DocumentPivot={x:0,y:0};
  private viewWidth:number=0;
  private viewHeight:number=0;
  private resetPage():void{
    this.started=undefined;
    this.pose=originalDocumentView();
  }
  private start(x:number,y:number):void{
    this.started=this.pose;
    this.pivot={x:x,y:y};
  }
  private move(factor:number,x:number,y:number):void{
    if(this.started)this.pose=moveDocumentImage(this.viewWidth,this.viewHeight,this.started,factor,this.pivot,{x:x,y:y});
  }
  @Builder private bitmap(source:string){
    Image(source).id('pang-attachment-image').width('100%').height('100%').objectFit(ImageFit.Contain)
      .scale({x:this.pose.scale,y:this.pose.scale}).translate({x:this.pose.x,y:this.pose.y})
      .accessibilityText(this.label).onError(()=>{this.onInvalid(source);})
  }
  build(){
    Stack(){
      this.bitmap(this.source)
    }.width('100%').height('100%').clip(true)
      .onAreaChange((_old,area)=>{
        this.viewWidth=Number(area.width);this.viewHeight=Number(area.height);
        this.started=undefined;
        this.pose=moveDocumentImage(this.viewWidth,this.viewHeight,this.pose,1,this.pivot,this.pivot);
      })
      .gesture(GestureGroup(GestureMode.Exclusive,
        PinchGesture().onActionStart((event:GestureEvent)=>this.start(event.pinchCenterX,event.pinchCenterY))
          .onActionUpdate((event:GestureEvent)=>this.move(event.scale,event.pinchCenterX,event.pinchCenterY))
          .onActionEnd(()=>{this.started=undefined;}).onActionCancel(()=>{this.started=undefined;}),
        PanGesture().onActionStart(()=>this.start(0,0))
          .onActionUpdate((event:GestureEvent)=>{if(this.pose.scale>1)this.move(1,event.offsetX,event.offsetY);})
          .onActionEnd(()=>{this.started=undefined;}).onActionCancel(()=>{this.started=undefined;})
      ))
  }
}

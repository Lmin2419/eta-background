// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ChatImageViewer.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatImagePixels } from './ChatImagePixels';
import { common } from '@kit.AbilityKit';
import { adjacentPhoto,boundImagePan,imageScale } from '../../../core/pang/chat/chatImage';
import { saveChatPhoto } from '../../../platform/pang/media/ChatGallery';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';

@Component
export struct ChatImageViewer {
  @Prop @Watch('reset') source:string='';
  @Prop label:string='';
  @Prop pending:boolean=false;
  @Prop remote:boolean=false;
  @Prop sourceIssue:ResourceStr='';
  @Prop index:number=0;
  @Prop count:number=1;
  @Prop closeId:string='pang-attachment-close';
  onDismiss:()=>void=()=>{};
  onRetry?:()=>void;
  onEdit?:()=>void;
  onShare?:()=>void;
  onExport?:()=>void;
  onSaveFailed?:()=>void;
  onPage?:(index:number)=>void;
  @State private showTools:boolean=true;
  @State private saving:boolean=false;
  @State private decodeFailed:boolean=false;
  @State private zoom:number=1;
  @State private panX:number=0;
  @State private panY:number=0;
  private baseZoom:number=1;
  private baseX:number=0;
  private baseY:number=0;
  private aspect:number=1;
  private viewWidth:number=0;
  private viewHeight:number=0;
  private mounted:boolean=false;
  aboutToAppear():void{this.mounted=true;}
  aboutToDisappear():void{this.mounted=false;}
  private reset():void{this.zoom=1;this.panX=0;this.panY=0;this.decodeFailed=false;}
  private place(scale:number,x:number,y:number):void{
    this.zoom=imageScale(scale);
    const bounded=boundImagePan(this.viewWidth,this.viewHeight,this.aspect,this.zoom,x,y);
    this.panX=bounded.x;this.panY=bounded.y;
  }
  private toggleZoom(event:GestureEvent):void{
    const x=event.fingerList[0]?.localX??this.viewWidth/2;
    const y=event.fingerList[0]?.localY??this.viewHeight/2;
    this.getUIContext().animateTo({duration:260,curve:Curve.EaseOut},()=>{
      if(this.zoom>1.05)this.place(1,0,0);
      else this.place(2.5,(this.viewWidth/2-x)*1.5,(this.viewHeight/2-y)*1.5);
    });
  }
  private turnPage(event:GestureEvent):void{
    const target=adjacentPhoto(this.index,this.count,this.viewWidth,event.offsetX,event.offsetY,event.velocityX);
    if(target!==undefined)this.onPage?.(target);
  }
  private endPan(event:GestureEvent):void{
    if(this.zoom>1)return;
    if(this.panY>=this.viewHeight*0.18&&this.panY>Math.abs(event.offsetX)){this.onDismiss();return;}
    this.turnPage(event);
    this.getUIContext().animateTo({duration:180,curve:Curve.EaseOut},()=>this.place(1,0,0));
  }
  private async save():Promise<void>{
    if(this.saving||!this.source||this.pending||this.decodeFailed||this.sourceIssue)return;
    this.saving=true;
    const ui=this.getUIContext(),source=this.source;
    try{
      const saved=await saveChatPhoto(ui.getHostContext() as common.UIAbilityContext,source);
      if(this.mounted&&saved){
        EtaHaptics.perform(EtaHaptic.Confirm);
        ui.getPromptAction().showToast({message:$r('app.string.ui_misc_image_saved_gallery')});
      }
    }catch(_){
      this.onSaveFailed?.();
      if(this.mounted)ui.getPromptAction().showToast({message:$r('app.string.ui_misc_save_failed_retry')});
    }finally{if(this.mounted)this.saving=false;}
  }
  @Builder private photo(){
    Stack(){
      ChatImagePixels({source:this.source,controlId:'pang-attachment-image',limit:2560,fit:ImageFit.Contain,
        label:this.label,description:this.showTools?$r('app.string.image_hide_controls'):$r('app.string.image_show_controls'),
        onAspect:(aspect:number)=>{this.aspect=aspect;},onFailed:()=>{this.decodeFailed=true;this.showTools=true;}})
        .width('100%').height('100%').scale({x:this.zoom,y:this.zoom}).translate({x:this.panX,y:this.panY})
    }.width('100%').height('100%').clip(true)
      .onAreaChange((_old,area)=>{this.viewWidth=Number(area.width);this.viewHeight=Number(area.height);
        this.place(this.zoom,this.panX,this.panY);})
      .gesture(GestureGroup(GestureMode.Exclusive,
        PinchGesture().onActionStart(()=>{this.baseZoom=this.zoom;this.baseX=this.panX;this.baseY=this.panY;})
          .onActionUpdate((event:GestureEvent)=>{
            const ratio=imageScale(this.baseZoom*event.scale)/this.baseZoom;
            this.place(this.baseZoom*ratio,this.baseX*ratio+(this.viewWidth/2-event.pinchCenterX)*(ratio-1),
              this.baseY*ratio+(this.viewHeight/2-event.pinchCenterY)*(ratio-1));
          }).onActionEnd(()=>{if(this.zoom<1)this.place(1,0,0);}).onActionCancel(()=>this.place(Math.max(1,this.zoom),this.panX,this.panY)),
        PanGesture({direction:PanDirection.All}).onActionStart(()=>{this.baseX=this.panX;this.baseY=this.panY;})
          .onActionUpdate((event:GestureEvent)=>{
            if(this.zoom>1)this.place(this.zoom,this.baseX+event.offsetX,this.baseY+event.offsetY);
            else if(event.offsetY>Math.abs(event.offsetX))this.panY=Math.max(0,event.offsetY);
          }).onActionEnd((event:GestureEvent)=>this.endPan(event))
          .onActionCancel(()=>this.place(Math.max(1,this.zoom),this.panX,this.panY)),
        TapGesture({count:2}).onAction((event:GestureEvent)=>this.toggleZoom(event)),
        TapGesture().onAction(()=>{this.showTools=!this.showTools;})
      ))
  }
  @Builder private actionLabel(icon:Resource,text:Resource){
    Row({space:5}){
      Image(icon).height(16).width(16).fillColor(Color.White)
      Text(text).fontSize(13).fontWeight(FontWeight.Medium).fontColor(Color.White)
    }.padding({left:12,right:12,top:7,bottom:7})
  }
  @Builder private actions(){
    Row({space:6}){
      Button(){
        this.actionLabel($r('app.media.ic_rounded_download'),this.saving?$r('app.string.ui_misc_saving'):$r('app.string.action_save'))
      }.constraintSize({minHeight:44,minWidth:48}).padding(0).id('chat-image-save')
        .accessibilityText(this.saving?$r('app.string.ui_misc_saving'):$r('app.string.action_save'))
        .backgroundColor(Color.Transparent).enabled(!this.saving).onClick(()=>{void this.save();})
      if(this.onShare){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_chat_ios_share')).width(20).height(20).fillColor(Color.White)
        }.width(48).height(48).padding(0).id('chat-image-share').backgroundColor(Color.Transparent)
          .accessibilityText($r('app.string.imagegen_card_action_share')).onClick(()=>this.onShare?.())
      }
      if(this.onExport){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_cloud_download')).width(20).height(20).fillColor(Color.White)
        }.width(48).height(48).padding(0).id('chat-image-export').backgroundColor(Color.Transparent)
          .accessibilityText($r('app.string.port_image_export')).onClick(()=>this.onExport?.())
      }
      if(this.onEdit){
        Button(){
          this.actionLabel($r('app.media.ic_rounded_edit'),$r('app.string.ui_misc_continue_editing'))
        }.constraintSize({minHeight:44,minWidth:48}).padding(0).id('chat-image-continue')
          .accessibilityText($r('app.string.ui_misc_continue_editing')).backgroundColor(Color.Transparent)
          .onClick(()=>{this.onEdit?.();this.onDismiss();})
      }
    }.padding({left:10,right:10,top:6,bottom:6}).backgroundColor($r('app.color.chat_photo_controls')).borderRadius(40)
  }
  build(){
    Stack(){
      if(this.pending){LoadingProgress().width(40).height(40).color(Color.White)}
      else if(this.sourceIssue||this.decodeFailed||!this.source){
        Column({space:16}){
          Text(this.sourceIssue||(this.remote?$r('app.string.chat_image_remote_failed'):$r('app.string.doc_invalid')))
            .id('chat-image-error').fontColor(Color.White).textAlign(TextAlign.Center)
          if(this.onRetry){
            Button($r('app.string.action_retry')).id('chat-image-retry').constraintSize({minHeight:48})
              .onClick(()=>{this.decodeFailed=false;this.onRetry?.();})
          }
        }.width('100%').height('100%').justifyContent(FlexAlign.Center).padding(24)
          .onAreaChange((_old,area)=>{this.viewWidth=Number(area.width);this.viewHeight=Number(area.height);})
          .gesture(PanGesture({direction:PanDirection.Horizontal}).onActionEnd((event:GestureEvent)=>this.turnPage(event)))
      }else{
        this.photo()
        if(this.showTools){
          Row(){this.actions()}.width('100%').justifyContent(FlexAlign.Center).position({left:0,bottom:20})
        }
      }
      if(this.showTools||this.pending||this.sourceIssue||this.decodeFailed||!this.source){
        Row(){
          Button({type:ButtonType.Circle}){
            Image($r('app.media.pang_symbol_close')).width(24).height(24).fillColor(Color.White)
          }.width(48).height(48).padding(0).id(this.closeId).backgroundColor(Color.Transparent)
            .accessibilityText($r('app.string.action_close')).onClick(this.onDismiss)
          if(this.count>1){
            Text(String(this.index+1)+' / '+String(this.count)).fontColor(Color.White).id('chat-image-position')
          }
          Row().width(48)
        }.width('100%').justifyContent(FlexAlign.SpaceBetween).padding(8).position({left:0,top:0})
      }
    }.width('100%').height('100%').backgroundColor(Color.Black).id('chat-image-viewer')
  }
}

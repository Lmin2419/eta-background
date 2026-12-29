// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ChatCommandPanel.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { display } from '@kit.ArkUI';
import { ChatCommand } from '../../../core/pang/chat/chatCommand';
import { PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct ChatCommandPanel {
  @Prop items:ChatCommand[]=[];
  @Prop @Watch('scrollToActive') active:number=0;
  onChoose:(item:ChatCommand)=>void=()=>{};
  dismiss:()=>void=()=>{};
  private scroll:Scroller=new Scroller();
  private scrollToActive():void{
    if(this.active>=0&&this.active<this.items.length)this.scroll.scrollToIndex(this.active,false,ScrollAlign.AUTO);
  }
  private maxListHeight():number{
    try{return Math.max(96,Math.min(220,this.getUIContext().px2vp(display.getDefaultDisplaySync().height)/4));}
    catch(_){return 180;}
  }
  private kind(item:ChatCommand):Resource{
    if(item.kind==='Character')return $r('app.string.command_character');
    return item.kind==='Skill'?$r('app.string.command_skill'):$r('app.string.command_task');
  }
  build(){
    Column(){
      Row(){
        Text($r('app.string.command_panel')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
          .padding({left:16}).layoutWeight(1)
        Button($r('app.string.action_close')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .backgroundColor(Color.Transparent).constraintSize({minHeight:48,minWidth:48})
          .padding({left:12,right:12}).focusable(false).onClick(this.dismiss)
      }.width('100%')
      if(!this.items.length){
        Text($r('app.string.command_empty')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
          .width('100%').padding({left:16,bottom:12}).id('chat-command-none')
      }else{
        List({scroller:this.scroll}){
          ForEach(this.items,(item:ChatCommand,index:number)=>{
            ListItem(){
              Row({space:8}){
                Text(item.name).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).maxLines(2)
                  .textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
                Text(this.kind(item)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
              }.width('100%').constraintSize({minHeight:48}).padding({left:10,right:10,top:4,bottom:4}).borderRadius(12)
                .backgroundColor(this.active===index?$r('app.color.pang_surface_sunken'):$r('app.color.pang_surface'))
                .id('chat-command-'+index).accessibilityGroup(true).accessibilitySelected(this.active===index)
                .focusable(false).onClick(()=>this.onChoose(item))
            }
          },(item:ChatCommand,index:number)=>JSON.stringify([index,item.key,item.name,item.draft]))
        }.width('100%').constraintSize({maxHeight:this.maxListHeight()}).padding({left:6,right:6,bottom:6})
      }
    }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(16).id('chat-command-panel')
  }
}

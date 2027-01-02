// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ChatCommandPanel.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { listContentFade53 } from '../../eta/components/EtaListMotion53';
import { panelText53,panelListHeight53,panelExpansion53,panelRowTop53 } from './ComposerPanelSize53';
import { ChatCommand } from '../../../core/pang/chat/chatCommand';
import { PangShapes, PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct ChatCommandPanel {
  @Prop @Watch('scrollToActive') items:ChatCommand[]=[];
  @Prop failed:boolean=false;
  @StorageProp('pangWindowHeight49') private windowHeight:number=0;
  @Prop loading:boolean=false;
  retry:()=>void=()=>{};
  @Prop @Watch('scrollToActive') active:number=0;
  onChoose:(item:ChatCommand)=>void=()=>{};
  dismiss:()=>void=()=>{};
  private scroll:Scroller=new Scroller();
  private listMounted:boolean=false;
  private scrollToActive():void{
    if(this.active<0||this.active>=this.items.length)return;
    // A retry can replace an empty error row with the list in this same frame.
    if(this.listMounted)this.scroll.scrollToIndex(this.active,false,ScrollAlign.AUTO);
  }
  private kind(item:ChatCommand):Resource{
    if(item.kind==='Character')return $r('app.string.command_character');
    return item.kind==='Skill'?$r('app.string.command_skill'):$r('app.string.command_task');
  }
  build(){
    Column(){
      Row(){
        Text($r('app.string.command_panel')).fontSize(panelText53(this.getUIContext(),T.Subhead)).fontColor($r('app.color.pang_text_secondary'))
          .layoutWeight(1)
        Button($r('app.string.action_close')).fontWeight(FontWeight.Normal).fontSize(panelText53(this.getUIContext(),T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
          .backgroundColor(Color.Transparent).constraintSize({minHeight:48,minWidth:48})
          .padding({left:12,right:12}).focusable(false).onClick(this.dismiss)
      }.width('100%').padding({left:15,right:3})
      if(this.failed){
        Row({space:8}){
          Text($r('app.string.chat_commands_read_failed')).id('chat-command-unavailable').layoutWeight(1)
            .fontSize(panelText53(this.getUIContext(),T.Subhead)).fontColor($r('app.color.miuix_error'))
          Button($r('app.string.action_retry')).id('chat-command-retry').enabled(!this.loading)
            .fontSize(panelText53(this.getUIContext(),T.Footnote)).fontColor($r('app.color.pang_accent')).backgroundColor(Color.Transparent)
            .constraintSize({minHeight:48,minWidth:48}).focusable(false).focusOnTouch(false).onClick(this.retry)
        }.width('100%').padding({left:16,right:4,bottom:this.items.length?0:6})
      }
      if(!this.items.length&&!this.failed){
        Text($r('app.string.command_empty')).fontSize(panelText53(this.getUIContext(),T.Subhead)).fontColor($r('app.color.pang_text_secondary'))
          .width('100%').padding({left:16,bottom:12}).id('chat-command-none')
      }else if(this.items.length){
        List({scroller:this.scroll}){
          ForEach(this.items,(item:ChatCommand,index:number)=>{
            ListItem(){
              Row({space:8}){
                Text(item.name).fontSize(panelText53(this.getUIContext(),T.Body)).lineHeight(panelText53(this.getUIContext(),T.BodyLineHeight))
                  .fontColor($r('app.color.pang_text_primary')).maxLines(2)
                  .textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
                Text(this.kind(item)).padding({top:3*panelExpansion53(this.getUIContext())}).fontSize(panelText53(this.getUIContext(),T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
              }.width('100%').constraintSize({minHeight:48}).padding({left:10,right:10,top:panelRowTop53(this.getUIContext()),bottom:4}).borderRadius(PangShapes.Md)
                .backgroundColor(this.active===index?$r('app.color.pang_surface_sunken'):$r('app.color.pang_surface'))
                .id('chat-command-'+index).accessibilityGroup(true).accessibilitySelected(this.active===index)
                .focusable(false).focusOnTouch(false).onClick(()=>this.onChoose(item))
                .transition(listContentFade53(true))
            }
          },(item:ChatCommand,index:number)=>JSON.stringify([index,item.key,item.name,item.draft]))
        }.width('100%').constraintSize({maxHeight:panelListHeight53(this.getUIContext(),this.windowHeight)}).padding({left:5,right:5,bottom:5})
          .onAppear(()=>{this.listMounted=true;}).onDisAppear(()=>{this.listMounted=false;})
      }
    }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(PangShapes.Lg)
      .border({width:1,color:$r('app.color.pang_outline')}).id('chat-command-panel')
  }
}

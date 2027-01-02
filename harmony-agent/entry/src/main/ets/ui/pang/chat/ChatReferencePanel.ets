// Ported from ui/components/ChatCommandPanel.kt and composer/ReferenceEditor.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ReferenceItem } from '../../../core/pang/chat/referenceCatalog53';
import { ReferenceKind } from '../../../core/pang/chat/referenceTokens53';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { conversationSize } from './ConversationSize';
import { settingText } from '../shell/SettingText';

export function referenceType53(kind:ReferenceKind):string{
  if(kind==='chat')return 'composer_reference_chat';
  if(kind==='file')return 'composer_reference_file';
  return kind==='memory'?'composer_reference_memory':'composer_reference_mcp';
}

@Component
export struct ChatReferencePanel {
  @Prop @Watch('move') rows:ReferenceItem[]=[];
  @Prop @Watch('move') active:number=0;
  @Prop blocked:boolean=false;
  @Prop heightVp:number=0;
  choose:(row:ReferenceItem)=>void=()=>{};
  dismiss:()=>void=()=>{};
  private scroll:Scroller=new Scroller();
  private mounted:boolean=false;
  @State private moreBelow:boolean=true;
  private move():void{
    if(!this.mounted||this.active<0||this.active>=this.rows.length)return;
    this.scroll.scrollToIndex(this.active,false,ScrollAlign.AUTO);
  }
  private announce(row:ReferenceItem):Resource{
    return $r('app.string.composer_reference_announce',settingText(this.getUIContext(),referenceType53(row.kind)),
      row.more?settingText(this.getUIContext(),'composer_reference_more'):row.title);
  }
  private tag(row:ReferenceItem):string{
    if(row.more)return 'chat-reference-more-'+row.kind;
    return 'chat-reference-'+(row.kind==='chat'?'conversation':row.kind);
  }
  build(){
    Column(){
      Row(){
        Text(this.blocked?$r('app.string.composer_reference_limit'):$r('app.string.composer_reference_header'))
          .fontSize(conversationSize(this.getUIContext(),T.Subhead)).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
        Button($r('app.string.action_close')).fontSize(conversationSize(this.getUIContext(),T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
          .backgroundColor(Color.Transparent).constraintSize({minHeight:48}).padding({left:12,right:12})
          .focusable(false).focusOnTouch(false).id('chat-reference-close').onClick(this.dismiss)
      }.width('100%').padding({left:15,right:3})
      List({scroller:this.scroll}){
        ForEach(this.rows,(row:ReferenceItem)=>{
          ListItem(){
            Row({space:8}){
              Text(row.more?$r('app.string.composer_reference_more'):row.title).layoutWeight(1)
                .fontSize(conversationSize(this.getUIContext(),T.Body)).fontColor($r('app.color.pang_text_primary')).maxLines(2)
                .textOverflow({overflow:TextOverflow.Ellipsis})
              Text(settingText(this.getUIContext(),referenceType53(row.kind)))
                .fontSize(conversationSize(this.getUIContext(),T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
            }.width('100%').constraintSize({minHeight:48}).padding({left:10,right:10,top:4,bottom:4}).borderRadius(12)
              .backgroundColor(this.rows[this.active]?.key===row.key?$r('app.color.pang_surface_sunken'):$r('app.color.pang_surface'))
              .id(this.tag(row)).accessibilityGroup(true).accessibilityText(this.announce(row))
              .accessibilitySelected(this.rows[this.active]?.key===row.key)
              .focusable(false).focusOnTouch(false).onClick(()=>this.choose(row))
          }
        },(row:ReferenceItem)=>JSON.stringify([row.key,row.title]))
      }.width('100%').constraintSize({maxHeight:Math.max(96,Math.min(220,this.heightVp/4))})
        // ArkUI counts the one-vp border in layout, Compose draws it over the six-dp inset.
        .padding({left:5,right:5,bottom:5}).scrollBar(this.moreBelow?BarState.On:BarState.Off)
        .scrollBarWidth(2).scrollBarColor($r('app.color.pang_text_tertiary'))
        .onScrollIndex((_first:number,last:number)=>{this.moreBelow=last<this.rows.length-1||!this.scroll.isAtEnd();})
        .onDidScroll(()=>{this.moreBelow=!this.scroll.isAtEnd();})
        .onReachEnd(()=>{this.moreBelow=false;})
        .onAppear(()=>{this.mounted=true;}).onDisAppear(()=>{this.mounted=false;})
        .id(this.moreBelow?'chat-reference-scroll-hint':'chat-reference-list')
    }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(16)
      .border({width:1,color:$r('app.color.pang_outline')}).id('chat-reference-panel')
  }
}

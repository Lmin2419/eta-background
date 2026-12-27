// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/hub/PangDrawer.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationDrawerGroup, ConversationSummaryUi } from '../../../core/eta/conversationDrawer';
import { projectPangSidebar, PangSidebarProjection } from '../../../core/pang/chat/conversationPane';
import { PangSpacing as G, PangTypography as T, PangShapes as SH } from '../../../core/eta/pangTokens';
import { EtaFontFamilies } from '../../../platform/EtaFonts';
import { TypedText } from '../../../core/eta/typedText';
import { renderKey } from '../../../core/eta/renderKey';
@Builder
function EmptySidebarRow(_item:ConversationSummaryUi){}
@Component
export struct PangSidebar {
  @Prop @Watch('refresh') groups:ConversationDrawerGroup[]=[];
  @Require @BuilderParam rowContent:(item:ConversationSummaryUi)=>void=EmptySidebarRow;
  @Prop query:string='';
  onFilter:((text:string)=>void)|undefined=undefined;
  private typed:TypedText=new TypedText();
  onClose:()=>void=()=>{};
  onOpenHistory:()=>void=()=>{};
  onOpenSearch:()=>void=()=>{};
  onOpenSettings:()=>void=()=>{};
  onNew:()=>void=()=>{};
  onOpenGallery:(()=>void)|undefined=undefined;
  @State private projection:PangSidebarProjection={pinned:[],recent:[],archiveCount:0};
  aboutToAppear():void{this.refresh();}
  private refresh():void{this.projection=projectPangSidebar(this.groups);}
  @Builder private circle(icon:Resource,label:Resource,id:string,action:()=>void,primary:boolean=false){
    Button({type:ButtonType.Normal}){
      Stack(){Image(icon).width(G.Xl).height(G.Xl).fillColor(primary?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))}
        .width(G.Huge).height(G.Huge).borderRadius(G.Huge/2).backgroundColor(primary?$r('app.color.pang_primary_button'):$r('app.color.pang_surface_sunken'))
    }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor($r('app.color.eta_transparent')).id(id)
      .accessibilityText(label).onClick(action)
  }
  @Builder private heading(title:Resource){Text(title).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
    .constraintSize({minHeight:36}).padding({left:G.Sm,top:G.Xs})}
  @Builder private recentHeading(){
    Row(){
      Text($r('app.string.history_recent')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
      Button({type:ButtonType.Normal}){
        Row({space:G.Xs}){
          Text($r('app.string.sidebar_view_all')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          Image($r('app.media.ic_rounded_chevron_right')).width(G.Lg).height(G.Lg).fillColor($r('app.color.pang_text_secondary'))
        }
      }.constraintSize({minHeight:G.MinTouchTarget}).padding({left:G.Sm,right:G.Xs}).backgroundColor($r('app.color.eta_transparent'))
        .id('pang-sidebar-view-all').accessibilityText($r('app.string.sidebar_view_all')).onClick(this.onOpenHistory)
    }.width('100%').constraintSize({minHeight:36}).padding({left:G.Sm,top:G.Xs})
  }
  @Builder private historyLink(){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image($r('app.media.pang_symbol_history')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_primary'))
        Text($r('app.string.sidebar_view_all')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Image($r('app.media.ic_rounded_chevron_right')).width(G.Lg).height(G.Lg).fillColor($r('app.color.pang_text_secondary'))
      }.width('100%')
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding(G.Md).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-sidebar-view-all').accessibilityText($r('app.string.sidebar_view_all')).onClick(this.onOpenHistory)
  }
  @Builder private galleryLink(){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image($r('app.media.pang_symbol_image')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_primary'))
        Text($r('app.string.library39_title')).id('pang-hub-tab-gallery').fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      }.width('100%')
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding(G.Md).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-sidebar-gallery').accessibilityText($r('app.string.library39_title')).onClick(()=>this.onOpenGallery?.())
  }
  @Builder private footer(){
    Row({space:G.Xs}){
      this.circle($r('app.media.pang_symbol_settings'),$r('app.string.route_settings'),'eta-settings-open',this.onOpenSettings)
      Button({type:ButtonType.Normal}){
        Row({space:G.Sm}){
          Image($r('app.media.pang_symbol_search')).width(18).height(18).fillColor($r('app.color.pang_text_secondary'))
          Text($r('app.string.hub_settings_search')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }.width('100%')
      }.layoutWeight(1).constraintSize({minHeight:G.MinTouchTarget}).borderRadius(G.MinTouchTarget/2).padding({left:14,right:14})
        .backgroundColor($r('app.color.pang_surface_sunken')).id('pang-sidebar-search').accessibilityText($r('app.string.hub_settings_search')).onClick(this.onOpenSearch)
      this.circle($r('app.media.pang_symbol_edit_square'),$r('app.string.eta_new_session'),'pang-sidebar-new',this.onNew,true)
    }.width('100%').padding(G.Sm)
  }
  build(){
    Column(){
      Row(){
        Text('PANG').fontSize(T.BrandTitle).lineHeight(T.BrandTitleLineHeight).fontFamily(EtaFontFamilies.BrandMedium).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        this.circle($r('app.media.pang_symbol_chevron_left'),$r('app.string.sidebar_close'),'pang-sidebar-close',this.onClose)
      }.width('100%').padding({left:G.Xl,right:G.Sm,top:G.Sm,bottom:G.Xs})
      if(this.onFilter){
        Search({value:this.typed.show(this.query),placeholder:$r('app.string.conversation_search_hint')})
          .id('eta-conversation-search').searchButton('').fontColor($r('app.color.pang_text_primary'))
          .backgroundColor($r('app.color.pang_surface_sunken')).margin({left:G.Md,right:G.Md})
          .onChange((value:string)=>this.onFilter?.(this.typed.typed(value)))
      }
      Column(){
      List({space:0}){
        if(this.projection.pinned.length>0){
          ListItem(){this.heading($r('app.string.sidebar_pinned'))}
          ForEach(this.projection.pinned,(item:ConversationSummaryUi)=>{ListItem(){this.rowContent(item)}},(item:ConversationSummaryUi)=>renderKey(item.id,item))
        }
        if(this.projection.recent.length===0){ListItem(){this.historyLink()}}
        else{ListItem(){this.recentHeading()}}
        ForEach(this.projection.recent,(item:ConversationSummaryUi)=>{ListItem(){this.rowContent(item)}},(item:ConversationSummaryUi)=>renderKey(item.id,item))
        if(this.onOpenGallery){
          ListItem(){this.heading($r('app.string.sidebar_more'))}
          ListItem(){this.galleryLink()}
        }
      }.width('100%').layoutWeight(1).padding({left:G.Md,right:G.Md,top:G.Xs,bottom:G.Xs}).scrollBar(BarState.Off).id('pang-sidebar-list')
      }.id('eta-conversation-list').layoutWeight(1).width('100%')
      this.footer()
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas')).id('pang-sidebar')
  }
}

// Ported from WorkspaceList and WorkspaceLink in
// app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptiveWorkspace.kt and the Chat list
// in ui/app/AgentAppRoot.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationSummary } from '../../../core/conversations';
import { PangSpacing as G, PangTypography as T, PangShapes as SH } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';

interface WorkspaceRow {
  title:ResourceStr;
  accessibilityLabel:ResourceStr;
  icon:Resource;
  id:string;
  selected:boolean;
  action:()=>void;
}
@Component
export struct PangWorkspaceConversationList {
  @Prop items:ConversationSummary[]=[];
  @Prop selectedId:string='';
  @Prop interactive:boolean=true;
  onNew:()=>void=()=>{};
  onSearch:()=>void=()=>{};
  onSettings:()=>void=()=>{};
  onSelect:(id:string)=>void=()=>{};
  // ArkUI resolves Resource accessibility labels natively. The Previewer host
  // context does not expose ResourceManager for runtime getStringSync here.
  private threadLabel(item:ConversationSummary):Resource{
    const title=item.title.trim()||item.preview;
    return title?$r('app.string.pang_workspace_a11y_chat_thread',title):$r('app.string.pang_workspace_a11y_chat_new');
  }
  @Builder private link(row:WorkspaceRow){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image(row.icon).width(G.Xl).height(G.Xl).fillColor(row.selected?$r('app.color.pang_brand'):$r('app.color.pang_text_primary')).accessibilityLevel('no')
        Text(row.title).fontSize(T.Subhead).fontColor(row.selected?$r('app.color.pang_brand'):$r('app.color.pang_text_primary'))
          .layoutWeight(1).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
      }.width('100%').constraintSize({minHeight:50}).padding({left:G.Md,right:G.Md,top:10,bottom:10})
    }.width('100%').padding(0).backgroundColor(row.selected?$r('app.color.pang_surface_sunken'):$r('app.color.eta_transparent')).borderRadius(SH.Md)
      .id(row.id).accessibilityText(row.accessibilityLabel).accessibilitySelected(row.selected).enabled(this.interactive).onClick(row.action)
  }
  @Builder private thread(item:ConversationSummary){
    this.link({title:item.title.trim()||item.preview||$r('app.string.action_new_conversation'),accessibilityLabel:this.threadLabel(item),icon:$r('app.media.pang_symbol_chat'),
      id:'pang-workspace-thread-'+item.id,selected:this.selectedId===item.id,action:()=>this.onSelect(item.id)})
  }
  build(){
    Column(){
      Text($r('app.string.fold37_recent')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        .width('100%').padding({left:10,right:10,top:18,bottom:18})
      List({space:G.Xs}){
        ListItem(){this.link({title:$r('app.string.action_new_conversation'),accessibilityLabel:$r('app.string.pang_workspace_a11y_chat_new'),icon:$r('app.media.pang_symbol_add'),id:'pang-workspace-new',selected:false,action:this.onNew})}
        ListItem(){this.link({title:$r('app.string.hub_settings_search'),accessibilityLabel:$r('app.string.pang_workspace_a11y_chat_search'),icon:$r('app.media.pang_symbol_search'),id:'pang-workspace-search',selected:false,action:this.onSearch})}
        ListItem(){this.link({title:$r('app.string.route_settings'),accessibilityLabel:$r('app.string.pang_workspace_a11y_chat_settings'),icon:$r('app.media.pang_symbol_settings'),id:'pang-workspace-settings',selected:false,action:this.onSettings})}
        ForEach(this.items.filter(item=>!item.archived),(item:ConversationSummary)=>{ListItem(){this.thread(item)}},
          (item:ConversationSummary)=>renderKey(item.id,{item,selected:this.selectedId===item.id}))
      }.width('100%').layoutWeight(1).padding({bottom:G.Xxxl}).scrollBar(BarState.Auto)
    }.width('100%').height('100%').padding({left:G.Md,right:G.Md})
  }
}

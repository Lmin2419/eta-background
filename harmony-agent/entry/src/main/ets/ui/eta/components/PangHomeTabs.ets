// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/hub/MainHub.kt and PangTabBar.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Three actual PANG routes plus the local gallery in place of the unavailable desktop route. Settings remains in the sidebar.
import { PangSpacing as G } from '../../../core/eta/pangTokens';
export type PangHubTab='chat'|'projects'|'gallery'|'tasks';
export class PangHomeTabMetrics {
  static readonly BarHeight:number=64;
  static readonly PillWidth:number=56;
  static readonly PillHeight:number=36;
  static readonly RailPillHeight:number=48;
  static readonly IconSize:number=24;
  static readonly MaxBarWidth:number=480;
  static readonly RailWidth:number=80;
  static readonly WideThreshold:number=840;
}
@Component
export struct PangHomeTabs {
  @Prop active:PangHubTab='chat';
  @Prop vertical:boolean=false;
  @Prop interactive:boolean=true;
  onSelect:(target:PangHubTab)=>void=()=>{};
  private icon(target:PangHubTab):Resource{
    if(target==='chat')return this.active===target?$r('app.media.pang_symbol_chat_filled'):$r('app.media.pang_symbol_chat');
    if(target==='projects')return this.active===target?$r('app.media.pang_symbol_folder_filled'):$r('app.media.pang_symbol_folder');
    if(target==='gallery')return this.active===target?$r('app.media.pang_symbol_image_filled'):$r('app.media.pang_symbol_image');
    return $r('app.media.pang_symbol_task_alt');
  }
  private label(target:PangHubTab):Resource{
    if(target==='chat')return $r('app.string.hub_tab_chat');
    if(target==='projects')return $r('app.string.pang_project_title');
    if(target==='gallery')return $r('app.string.library39_title');
    return $r('app.string.hub_tab_tasks');
  }
  @Builder private cell(target:PangHubTab){
    Button({type:ButtonType.Normal}){
      Stack(){
        Image(this.icon(target)).width(PangHomeTabMetrics.IconSize).height(PangHomeTabMetrics.IconSize)
          .fillColor(this.active===target?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
      }.width(PangHomeTabMetrics.PillWidth).height(this.vertical?PangHomeTabMetrics.RailPillHeight:PangHomeTabMetrics.PillHeight)
        .constraintSize({maxWidth:'100%'}).borderRadius((this.vertical?PangHomeTabMetrics.RailPillHeight:PangHomeTabMetrics.PillHeight)/2)
        .backgroundColor(this.active===target?$r('app.color.pang_surface_sunken'):$r('app.color.eta_transparent'))
    }.width(this.vertical?PangHomeTabMetrics.RailWidth:'100%')
      .height(this.vertical?PangHomeTabMetrics.PillWidth:PangHomeTabMetrics.BarHeight).layoutWeight(this.vertical?0:1)
      .constraintSize({minHeight:G.MinTouchTarget}).padding(0).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-hub-tab-'+target).accessibilityText(this.label(target)).accessibilitySelected(this.active===target)
      .enabled(this.interactive).onClick(()=>{if(this.active!==target)this.onSelect(target);})
  }
  build(){
    if(this.vertical){
      Column({space:G.Sm}){
        this.cell('chat')
        this.cell('projects')
        this.cell('gallery')
        this.cell('tasks')
      }.width(PangHomeTabMetrics.RailWidth).height('100%').padding({top:G.Lg,bottom:G.Lg})
        .backgroundColor(this.active==='chat'?$r('app.color.pang_canvas'):$r('app.color.pang_grouped_canvas'))
    }else{
      Row(){
        Row(){
          this.cell('chat')
          this.cell('projects')
          this.cell('gallery')
          this.cell('tasks')
        }.width('100%').constraintSize({maxWidth:PangHomeTabMetrics.MaxBarWidth}).height(PangHomeTabMetrics.BarHeight)
      }.width('100%').padding({left:G.Sm,right:G.Sm}).justifyContent(FlexAlign.Center)
        .backgroundColor(this.active==='chat'?$r('app.color.pang_canvas'):$r('app.color.pang_grouped_canvas'))
    }
  }
}

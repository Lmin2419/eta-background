// SettingsSearch.kt and GlobalSearch.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { GlobalMatches, GlobalRow, SearchKind, SearchReturn, emptyMatches,globalKey } from '../../../core/pang/shell/globalSearch';
import { settingText } from './SettingText';
import { PangSettingsCategoryKey, PangSettingsCategory, searchSettings } from '../../../core/pang/shell/settingsCategories';
import { localConversationSearch, authoritativeLocalSearchRows } from '../../../core/pang/shell/localSearch';
import { ConversationSummary } from '../../../core/conversations';
import { PangTypography as T, PangSpacing as G } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
import { FrameCallback } from '@kit.ArkUI';
class SearchScrollFrame extends FrameCallback {
  private run:()=>void;
  constructor(run:()=>void){super();this.run=run;}
  onFrame(_time:number):void{this.run();}
}
@Component
export struct PangLocalSearch {
  controller?:FoundationController;
  private scroll:Scroller=new Scroller();
  private restore?:SearchReturn;
  @Prop pending:boolean=false;
  @Prop conversations:ConversationSummary[]=[];
  @Prop availableSettingRows:string[]=[];
  @Prop resultQuery:string='';
  @Prop ready:boolean=false;
  @Prop failed:boolean=false;
  onSelectConversation:((id:string)=>void)|undefined=undefined;
  onSearchChange:((query:string)=>void)|undefined=undefined;
  onOpenSetting:((category:PangSettingsCategoryKey,row:string)=>void)|undefined=undefined;
  onBack:()=>void=()=>{};
  @State private query:string='';
  @State private expanded:string[]=[];
  @State private matches:GlobalMatches=emptyMatches();
  @State private actionFailed:boolean=false;
  private disposed:boolean=false;
  aboutToAppear():void{
    this.disposed=false;
    this.restore=this.controller?.restoredSearch();
    if(this.restore){
      this.query=this.restore.query;this.expanded=this.restore.expanded.slice();
      this.matches=this.controller?.globalMatches(this.query)??emptyMatches();
    }
  }
  aboutToDisappear():void{this.disposed=true;}
  private reanchor():void{
    const prior=this.restore;
    if(!prior||this.pending||this.disposed||prior.query!==this.query)return;
    this.getUIContext().postFrameCallback(new SearchScrollFrame(()=>{
      if(this.disposed||this.restore!==prior)return;
      this.restore=undefined;
      this.scroll.scrollTo({xOffset:0,yOffset:prior.offset,animation:false});
    }));
  }
  private chatRows():GlobalRow[]{
    return this.rows().map((row:ConversationSummary):GlobalRow=>({kind:'chat',id:row.id,name:row.title,revision:row.updatedAt}));
  }
  private hasRows():boolean{
    return this.rows().length+this.matches.tasks.length+this.matches.skills.length+this.matches.creations.length>0;
  }
  private matchingReady():boolean{return this.ready&&(!this.onSearchChange||this.resultQuery===this.query);}
  private rows():ConversationSummary[]{
    if(!this.onSelectConversation||!this.matchingReady()||!this.query.trim())return [];
    if(this.onSearchChange)return authoritativeLocalSearchRows(this.conversations,this.query,this.resultQuery,this.ready);
    return localConversationSearch(this.conversations,this.query);
  }
  private change(value:string):void{
    if(value===this.query)return;
    this.restore=undefined;this.expanded=[];this.query=value;this.actionFailed=false;
    this.matches=this.controller?.globalMatches(value)??emptyMatches();
    this.scroll.scrollTo({xOffset:0,yOffset:0,animation:false});
    this.onSearchChange?.(value);
  }
  private close():void{this.onSearchChange?.('');this.onBack();}
  private settingRows():PangSettingsCategory[]{return this.onOpenSetting?searchSettings(this.availableSettingRows,this.query,(key:string)=>this.localLabel(key)):[];}
  private localLabel(key:string):string{return settingText(this.getUIContext(),key);}
  private async openResult(row:GlobalRow):Promise<void>{
    if(!this.controller){this.select(row.id);return;}
    const origin:SearchReturn={query:this.query,key:globalKey(row),expanded:this.expanded.slice(),offset:this.scroll.currentOffset().yOffset};
    this.getUIContext().getFocusController().clearFocus();
    try{
      const format=this.localLabel('command_skill_draft');
      const ok=await this.controller.openSearchResult(row,origin,(name:string)=>format?format.replace('%1$s',()=>name):'');
      if(!ok&&!this.disposed&&this.query===origin.query){
        this.matches=this.controller.globalMatches(this.query);this.actionFailed=true;
      }
    }catch(_){
      this.controller.log('ui','global search open');
      if(!this.disposed)this.actionFailed=true;
    }
  }
  private select(id:string):void{
    if(this.rows().some(row=>row.id===id)){this.onSearchChange?.('');this.onSelectConversation?.(id);}
  }
  private open(category:PangSettingsCategoryKey,key:string):void{
    if(this.settingRows().some(group=>group.key===category&&group.sections.some(section=>section.rows.includes(key)))){this.onSearchChange?.('');this.onOpenSetting?.(category,key);}
  }
  @Builder private heading(title:Resource){
    Text(title).width('100%').padding({left:20,top:12,bottom:4}).fontSize(T.Footnote)
      .fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Start)
  }
  private group(kind:SearchKind):GlobalRow[]{
    if(kind==='chat')return this.chatRows();
    if(kind==='task')return this.matches.tasks;
    if(kind==='skill')return this.matches.skills;
    return this.matches.creations;
  }
  @Builder private results(kind:SearchKind,title:Resource){
    if(this.group(kind).length>0){
      this.heading(title)
      ForEach(this.expanded.includes(kind)?this.group(kind):this.group(kind).slice(0,3),(row:GlobalRow)=>{
        Button({type:ButtonType.Normal}){
          Text(row.name||$r('app.string.desktop_untitled')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          .width('100%').textAlign(TextAlign.Start).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        }.width('100%').padding({left:22,right:22,top:10,bottom:10}).constraintSize({minHeight:48})
          .backgroundColor($r('app.color.eta_transparent')).id('pang-local-search-'+globalKey(row)).onClick(()=>{void this.openResult(row);})
      },(row:GlobalRow)=>JSON.stringify(row))
      if(!this.expanded.includes(kind)&&this.group(kind).length>3){
        Text($r('app.string.search_show_all',this.group(kind).length)).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
          .width('100%').textAlign(TextAlign.Start).constraintSize({minHeight:48}).padding({left:22,right:22,top:10,bottom:10})
          .id('pang-local-search-more-'+kind).onClick(()=>{this.expanded=this.expanded.concat([kind]);})
      }
    }
  }
  @Builder private settingResult(category:PangSettingsCategoryKey,key:string){
    Button({type:ButtonType.Normal}){
      Text(this.localLabel(key)).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%').textAlign(TextAlign.Start)
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding({left:G.Xl,right:G.Xl,top:G.Sm,bottom:G.Sm})
      .backgroundColor($r('app.color.eta_transparent')).id('pang-local-search-setting-'+key).onClick(()=>this.open(category,key))
  }
  @Builder private header(){
    Row({space:G.Md}){
      Search({value:this.query,placeholder:this.controller?$r('app.string.library39_global_search_hint'):$r('app.string.hub_settings_search_hint')}).searchButton('').backgroundColor($r('app.color.pang_surface_sunken'))
        .onChange((value:string)=>this.change(value)).onSubmit(()=>this.getUIContext().getFocusController().clearFocus())
        .layoutWeight(1).id('pang-local-search-input')
      Button({type:ButtonType.Normal}){Text($r('app.string.action_cancel')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))}
        .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).padding(0).backgroundColor($r('app.color.eta_transparent')).onClick(()=>this.close())
    }.width('100%').padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Sm})
  }
  @Builder private contents(){Column(){
    if(this.query.trim().length>0){
      this.results('chat',$r('app.string.search_chats'))
      this.results('task',$r('app.string.search_tasks'))
      this.results('skill',$r('app.string.search_skills'))
      this.results('creation',$r('app.string.library39_title'))
      if(this.matches.failedTasks){Text($r('app.string.common_tasks_load_failed')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding(G.Lg)}
      if(this.matches.failedCreations){Text($r('app.string.library39_failed')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding(G.Lg)}
      if(this.actionFailed){Text($r('app.string.shell49_result_failed')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding(G.Lg).id('pang-local-search-retry')}
      if(this.hasRows()&&this.settingRows().length>0){this.heading($r('app.string.search_settings_group'))}
      if(this.failed){Text($r('app.string.search_chats_unavailable')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding(G.Lg)}
      ForEach(this.settingRows(),(category:PangSettingsCategory)=>{
        EtaPreferenceGroupTitle({title:this.localLabel(category.titleKey)})
        ForEach(category.sections.flatMap(section=>section.rows),(key:string)=>{this.settingResult(category.key,key)},(key:string)=>key)
      },(category:PangSettingsCategory)=>category.key+':'+category.sections.flatMap(section=>section.rows).join('/'))
      if(this.matchingReady()&&!this.pending&&!this.failed&&!this.matches.failedTasks&&!this.matches.failedCreations&&!this.hasRows()&&this.settingRows().length===0){
        Text($r('app.string.hub_settings_search_empty')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).padding(G.Xl)
      }
    }
  }.width('100%').onAreaChange(()=>this.reanchor())}
  build(){MiuixScaffoldPage({title:$r('app.string.hub_settings_search'),compactTitle:true,alignContentTop:true,scroller:this.scroll,fixedHeader:()=>{this.header();},pageColor:$r('app.color.pang_grouped_canvas'),content:()=>{this.contents()},onBack:()=>this.close()})}
}

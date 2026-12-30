// SettingsSearch.kt and GlobalSearch.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { GlobalMatches, GlobalRow, SearchKind, SearchReturn, restoredSearchOffset, emptyMatches,globalKey } from '../../../core/pang/shell/globalSearch';
import { settingText } from './SettingText';
import { PangSettingsCategoryKey, PangSettingsCategory, searchSettings } from '../../../core/pang/shell/settingsCategories';
import { localConversationSearch, authoritativeLocalSearchRows } from '../../../core/pang/shell/localSearch';
import { ConversationSummary } from '../../../core/conversations';
import { PangTypography as T, PangSpacing as G } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { HapticSetting49 } from './HapticSetting49';
import { EtaPreferenceGroup } from '../../eta/components/EtaPreferenceStyle';
import { EtaFrameLoop } from '../../../platform/EtaFrameLoop';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
@Component
export struct PangLocalSearch {
  controller?:FoundationController;
  @Prop hapticEnabled:boolean=true;
  @Prop saving:boolean=false;
  initialQuery:string='';
  readMatches?: (query:string)=>GlobalMatches;
  onOpenResult?: (row:GlobalRow)=>void;
  private read(query:string):GlobalMatches{
    return this.readMatches?.(query)??this.controller?.globalMatches(query)??emptyMatches();
  }
  @State private fontRatio:number=1;
  private updateScale():void{
    const ui=this.getUIContext(),value=ui.px2vp(ui.fp2px(16))/16;
    if(Number.isFinite(value)&&value>0&&this.fontRatio!==value)this.fontRatio=value;
  }
  // Android 14's non-linear scaling enlarges headings and captions at
  // different rates. Continue to scale above the 200% sample.
  private font(base:number,atDouble:number):number{
    return base+(atDouble-base)*Math.max(0,Math.min(1,this.fontRatio-1));
  }
  private large():boolean{return this.fontRatio>1.37;}
  private scroll:Scroller=new Scroller();
  private restore?:SearchReturn;
  @Prop @Watch('reanchor') pending:boolean=false;
  private layoutFrame?:EtaFrameLoop;
  private rowTops:Map<string,number>=new Map<string,number>();
  @Prop conversations:ConversationSummary[]=[];
  @Prop availableSettingRows:string[]=[];
  @Prop resultQuery:string='';
  @Prop ready:boolean=false;
  @Prop failed:boolean=false;
  onSelectConversation:((id:string)=>void)|undefined=undefined;
  onSearchChange:((query:string)=>void)|undefined=undefined;
  onOpenSetting:((category:PangSettingsCategoryKey,row:string,origin:SearchReturn)=>void)|undefined=undefined;
  onBack:()=>void=()=>{};
  @State private query:string='';
  @State private editing:boolean=false;
  @State private expanded:string[]=[];
  @State private matches:GlobalMatches=emptyMatches();
  @State private actionFailed:boolean=false;
  private disposed:boolean=false;
  aboutToAppear():void{
    this.disposed=false;this.updateScale();
    this.restore=this.controller?.restoredSearch();
    if(this.initialQuery){this.query=this.initialQuery;this.matches=this.read(this.initialQuery);}
    if(this.restore){
      this.query=this.restore.query;this.expanded=this.restore.expanded.slice();
      this.matches=this.controller?.globalMatches(this.query)??emptyMatches();
    }
  }
  aboutToDisappear():void{
    this.disposed=true;this.layoutFrame?.stop();this.layoutFrame=undefined;this.rowTops.clear();
  }
  private rememberPosition(key:string,setting:boolean=false):SearchReturn{
    const state:SearchReturn={query:this.query,key,expanded:this.expanded.slice(),offset:0};
    try{
      state.offset=this.scroll.currentOffset().yOffset;
      if(setting)state.atEnd=state.offset>0&&this.scroll.isAtEnd();
      else state.rowTop=this.rowTops.get(key);
    }catch(_){}
    return state;
  }
  private reanchor():void{
    const prior=this.restore;
    if(!prior||this.pending||this.disposed||prior.query!==this.query||this.layoutFrame)return;
    this.layoutFrame=new EtaFrameLoop(this.getUIContext(),():boolean=>{
      this.layoutFrame=undefined;
      if(this.disposed||this.pending||this.restore!==prior||prior.query!==this.query)return false;
      this.restore=undefined;
      try{
        if(prior.atEnd)this.scroll.scrollEdge(Edge.Bottom);
        else this.scroll.scrollTo({xOffset:0,yOffset:restoredSearchOffset(prior,this.rowTops.get(prior.key)),animation:false});
      }catch(_){this.controller?.log('ui','search.return');}
      return false;
    });
    this.layoutFrame.start();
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
    this.restore=undefined;this.rowTops.clear();this.expanded=[];this.query=value;this.actionFailed=false;
    this.matches=this.read(value);
    try{this.scroll.scrollTo({xOffset:0,yOffset:0,animation:false});}catch(_){}
    this.onSearchChange?.(value);
  }
  private close():void{this.onSearchChange?.('');this.onBack();}
  private settingRows():PangSettingsCategory[]{return this.onOpenSetting?searchSettings(this.availableSettingRows,this.query,(key:string)=>this.localLabel(key)):[];}
  private localLabel(key:string):string{return settingText(this.getUIContext(),key);}
  private async openResult(row:GlobalRow):Promise<void>{
    if(this.onOpenResult){hideKeyboard(this.getUIContext());this.onOpenResult(row);return;}
    if(!this.controller){this.select(row.id);return;}
    const origin=this.rememberPosition(globalKey(row));
    hideKeyboard(this.getUIContext());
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
    if(this.settingRows().some(group=>group.key===category&&group.sections.some(section=>section.rows.includes(key)))){
      const origin=this.rememberPosition('setting-'+key,true);
      hideKeyboard(this.getUIContext());
      this.onOpenSetting?.(category,key,origin);
    }
  }
  @Builder private heading(title:Resource){
    Text(title).width('100%').padding({left:20,top:12,bottom:4}).fontSize(this.font(T.Footnote,12.5)).lineHeight(this.large()?'18.5fp':'19fp')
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
          Text(row.name||$r('app.string.desktop_untitled')).fontSize(this.font(T.Body,14.5)).lineHeight(this.large()?'21.5fp':'24fp').fontColor($r('app.color.pang_text_primary'))
          .width('100%').textAlign(TextAlign.Start).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        }.width('100%').padding({left:22,right:22,top:10,bottom:10}).constraintSize({minHeight:48})
          .backgroundColor($r('app.color.eta_transparent')).id('pang-local-search-'+globalKey(row))
          .onAreaChange((_old:Area,area:Area)=>{this.rowTops.set(globalKey(row),Number(area.position.y));})
          .onClick(()=>{void this.openResult(row);})
      },(row:GlobalRow)=>JSON.stringify(row))
      if(!this.expanded.includes(kind)&&this.group(kind).length>3){
        Text($r('app.string.search_show_all',this.group(kind).length)).fontSize(this.font(15,13.5)).lineHeight('20fp').fontColor($r('app.color.pang_text_secondary'))
          .width('100%').textAlign(TextAlign.Start).constraintSize({minHeight:48}).padding({left:22,right:22,top:9,bottom:11})
          .id('pang-local-search-more-'+kind).onClick(()=>{this.expanded=this.expanded.concat([kind]);})
      }
    }
  }
  @Builder private settingResult(category:PangSettingsCategoryKey,key:string){
    if(key==='settings_haptics_title'&&this.controller){
      Column(){
        EtaPreferenceGroup(){
          HapticSetting49({controller:this.controller,fontRatio:this.fontRatio,hapticOn:this.hapticEnabled,available:this.ready&&!this.saving})
        }
      }.width('100%')
    }else{
    Button({type:ButtonType.Normal}){
      Text(this.localLabel(key)).fontSize(this.font(T.Body,14.5)).lineHeight(this.large()?'21.5fp':'24fp').fontColor($r('app.color.pang_text_primary')).width('100%').textAlign(TextAlign.Start)
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding({left:G.Xl,right:G.Xl,top:G.Sm,bottom:G.Sm})
      .backgroundColor($r('app.color.eta_transparent')).id('pang-local-search-setting-'+key).onClick(()=>this.open(category,key))
  }
  }
  @Builder private header(){
    Row({space:8}){
      Row(){
        Image($r('app.media.pang_symbol_search')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))
          .margin({left:14,right:8}).accessibilityLevel('no')
        TextInput({text:this.query,placeholder:this.controller?$r('app.string.library39_global_search_hint'):$r('app.string.hub_settings_search_hint')})
          .layoutWeight(1).id('pang-local-search-input').enterKeyType(EnterKeyType.Search)
          .fontSize(this.font(15.5,13.5)).fontColor($r('app.color.pang_text_primary')).padding({left:0,right:0,top:4,bottom:0})
          .height(Math.max(44,20+20*this.fontRatio)).backgroundColor($r('app.color.eta_transparent'))
          .defaultFocus(!this.restore).onFocus(()=>{this.editing=true;}).onBlur(()=>{this.editing=false;})
          .onChange((value:string)=>this.change(value)).onSubmit(()=>hideKeyboard(this.getUIContext()))
        if(this.query){
          Button({type:ButtonType.Normal}){
            Image($r('app.media.pang_symbol_close')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))
          }.id('pang-clear-search').width(this.large()?44:46).height(44).margin({right:this.large()?0:5}).padding(0)
            .accessibilityText($r('app.string.eta_clear_search')).backgroundColor($r('app.color.eta_transparent'))
            .onClick(()=>this.change(''))
        }
      }.layoutWeight(1).borderRadius(36).backgroundColor($r('app.color.pang_control_fill'))
      if(this.editing){
      Button({type:ButtonType.Normal}){Text($r('app.string.action_cancel')).fontSize(this.font(T.Body,13.5)).lineHeight(this.large()?'21.5fp':'24fp').fontColor($r('app.color.pang_text_primary'))}
        .constraintSize({minHeight:44,minWidth:G.MinTouchTarget}).padding({left:this.large()?8:4,right:this.large()?8:12})
        .id('pang-search-cancel').backgroundColor($r('app.color.eta_transparent'))
        .onClick(()=>{this.change('');hideKeyboard(this.getUIContext());})
      }
    }.width('100%').padding({left:16,right:16,top:12,bottom:8}).onAreaChange(()=>this.updateScale()).backgroundColor($r('app.color.pang_grouped_canvas'))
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
        Text(this.localLabel(category.titleKey)).width('100%').fontSize(this.font(13,12.5)).lineHeight(this.large()?'17fp':'19fp')
          .padding({left:32,top:5,bottom:5}).fontColor($r('app.color.pang_text_secondary'))
        ForEach(category.sections.flatMap(section=>section.rows),(key:string)=>{this.settingResult(category.key,key)},(key:string)=>key)
      },(category:PangSettingsCategory)=>category.key+':'+category.sections.flatMap(section=>section.rows).join('/'))
      if(this.matchingReady()&&!this.pending&&!this.failed&&!this.matches.failedTasks&&!this.matches.failedCreations&&!this.hasRows()&&this.settingRows().length===0){
        Text($r('app.string.hub_settings_search_empty')).fontSize(this.font(T.Body,14.5)).lineHeight(this.large()?'21.5fp':'24fp').fontColor($r('app.color.pang_text_secondary')).padding(G.Xl)
      }
    }
  }.width('100%').onAreaChange(()=>this.reanchor())}
  build(){MiuixScaffoldPage({title:$r('app.string.hub_settings_search'),compactTitle:true,settingsInsets:true,chevronBack:true,toolbarTitleSize:this.font(17,15),alignContentTop:true,scroller:this.scroll,fixedHeader:()=>{this.header();},pageColor:$r('app.color.pang_grouped_canvas'),content:()=>{this.contents()},onBack:()=>this.close()})}
}

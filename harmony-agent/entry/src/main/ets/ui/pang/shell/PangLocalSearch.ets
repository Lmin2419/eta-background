// SettingsSearch.kt and GlobalSearch.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSettingsCategoryKey, PangSettingsCategory, searchSettings } from '../../../core/pang/shell/settingsCategories';
import { localConversationSearch, visibleLocalSearchRows, authoritativeLocalSearchRows } from '../../../core/pang/shell/localSearch';
import { ConversationSummary } from '../../../core/conversations';
import { PangTypography as T, PangSpacing as G } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
@Component
export struct PangLocalSearch {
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
  @State private expanded:boolean=false;
  private matchingReady():boolean{return this.ready&&(!this.onSearchChange||this.resultQuery===this.query);}
  private rows():ConversationSummary[]{
    if(!this.onSelectConversation||!this.matchingReady()||!this.query.trim())return [];
    if(this.onSearchChange)return authoritativeLocalSearchRows(this.conversations,this.query,this.resultQuery,this.ready);
    return localConversationSearch(this.conversations,this.query);
  }
  private change(value:string):void{
    if(value===this.query)return;
    this.expanded=false;this.query=value;
    this.onSearchChange?.(value);
  }
  private close():void{this.onSearchChange?.('');this.onBack();}
  private settingRows():PangSettingsCategory[]{return this.onOpenSetting?searchSettings(this.availableSettingRows,this.query,(key:string)=>this.localLabel(key)):[];}
  private label(key:string):ResourceStr{
    switch(key){
      case 'settings_cat_models':return $r('app.string.settings_cat_models');
      case 'settings_conversation_memory':return $r('app.string.settings_conversation_memory');
      case 'settings_cat_tools':return $r('app.string.settings_cat_tools');
      case 'settings_cat_general':return $r('app.string.settings_cat_general');
      case 'settings_cat_about':return $r('app.string.settings_cat_about');
      case 'ui_model_provider_e8c7f5':return $r('app.string.ui_model_provider_e8c7f5');
      case 'ui_memory_b55ff5':return $r('app.string.ui_memory_b55ff5');
      case 'appearance_title':return $r('app.string.appearance_title');
      case 'settings_language':return $r('app.string.settings_language');
      case 'pang_backup_inventory_title':return $r('app.string.pang_backup_inventory_title');
      case 'pang_import_title':return $r('app.string.pang_import_title');
      case 'pang_local_diag_title':return $r('app.string.pang_local_diag_title');
      case 'pang_role_title':return $r('app.string.pang_role_title');
      case 'ui_about_version_title':return $r('app.string.ui_about_version_title');
      default:return '';
    }
  }
  private localLabel(key:string):string{
    const value=this.label(key);if(typeof value==='string')return value;
    try{return this.getUIContext().getHostContext()?.resourceManager.getStringSync(value.id)||'';}catch(_){return '';}
  }
  private select(id:string):void{
    if(this.rows().some(row=>row.id===id)){this.onSearchChange?.('');this.onSelectConversation?.(id);}
  }
  private open(category:PangSettingsCategoryKey,key:string):void{
    if(this.settingRows().some(group=>group.key===category&&group.sections.some(section=>section.rows.includes(key)))){this.onSearchChange?.('');this.onOpenSetting?.(category,key);}
  }
  @Builder private chatResult(row:ConversationSummary){
    Button({type:ButtonType.Normal}){
      Text(row.title).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%').textAlign(TextAlign.Start)
        .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding({left:G.Xl,right:G.Xl,top:G.Sm,bottom:G.Sm})
      .backgroundColor($r('app.color.eta_transparent')).id('pang-local-search-chat-'+row.id).onClick(()=>this.select(row.id))
  }
  @Builder private settingResult(category:PangSettingsCategoryKey,key:string){
    Button({type:ButtonType.Normal}){
      Text(this.label(key)).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%').textAlign(TextAlign.Start)
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding({left:G.Xl,right:G.Xl,top:G.Sm,bottom:G.Sm})
      .backgroundColor($r('app.color.eta_transparent')).id('pang-local-search-setting-'+key).onClick(()=>this.open(category,key))
  }
  @Builder private contents(){Column(){
    Row({space:G.Md}){
      Search({value:this.query,placeholder:$r('app.string.hub_settings_search')}).searchButton('').backgroundColor($r('app.color.pang_surface_sunken'))
        .onChange((value:string)=>this.change(value)).layoutWeight(1).id('pang-local-search-input')
      Button({type:ButtonType.Normal}){Text($r('app.string.action_cancel')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))}
        .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).padding(0).backgroundColor($r('app.color.eta_transparent')).onClick(()=>this.close())
    }.width('100%').padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Sm})
    if(this.query.trim().length>0){
      if(this.rows().length>0){
        EtaPreferenceGroupTitle({title:$r('app.string.search_chats')})
        ForEach(visibleLocalSearchRows(this.rows(),this.expanded),(row:ConversationSummary)=>{this.chatResult(row)},(row:ConversationSummary)=>row.id)
        if(!this.expanded&&this.rows().length>3){
          Button({type:ButtonType.Normal}){Text($r('app.string.search_show_all',this.rows().length)).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%').textAlign(TextAlign.Start)}
            .width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding({left:G.Xl,right:G.Xl}).backgroundColor($r('app.color.eta_transparent')).onClick(()=>{this.expanded=true;})
        }
      }
      if(this.failed){Text($r('app.string.search_chats_unavailable')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding(G.Lg)}
      ForEach(this.settingRows(),(category:PangSettingsCategory)=>{
        EtaPreferenceGroupTitle({title:this.label(category.titleKey)})
        ForEach(category.sections.flatMap(section=>section.rows),(key:string)=>{this.settingResult(category.key,key)},(key:string)=>key)
      },(category:PangSettingsCategory)=>category.key+':'+category.sections.flatMap(section=>section.rows).join('/'))
      if(this.matchingReady()&&!this.failed&&this.rows().length===0&&this.settingRows().length===0){
        Text($r('app.string.hub_settings_search_empty')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).padding(G.Xl)
      }
    }
  }.width('100%')}
  build(){MiuixScaffoldPage({title:$r('app.string.hub_settings_search'),compactTitle:true,alignContentTop:true,pageColor:$r('app.color.pang_grouped_canvas'),content:()=>{this.contents()},onBack:()=>this.close()})}
}

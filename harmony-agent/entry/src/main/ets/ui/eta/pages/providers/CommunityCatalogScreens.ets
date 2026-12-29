// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/CommunityCatalogScreens.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../../core/foundation/controller';
import { ModelProtocol } from '../../../../core/protocols';
import { catalogProtocols, catalogProtocolLabel, protocolCount, catalogProtocolNames, CommunityCatalogProvider, CommunityCatalogModel } from '../../../../core/eta/communityCatalog';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../../core/eta/tokens';
import { ProviderSection, ProviderPage } from './ProviderComponents';
import { EtaListDataSource } from '../../components/EtaListDataSource';
import { EtaPreferenceRow } from '../../components/EtaPreferenceRow';
import { EtaPreferenceDivider, EtaPreferenceGroupTitle } from '../../components/EtaPreferenceStyle';
import { EtaCheckboxPreference } from '../../components/EtaSelectionPreferences';
import { EtaTextButton } from '../../components/EtaControls';
import { EtaCard } from '../../components/EtaCard';
import { renderKey } from '../../../../core/eta/renderKey';
@Component
export struct CommunityCatalogScreen {
  private typedQuery:TypedText=new TypedText();
  @Prop @Watch('refreshRows') state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  private source:EtaListDataSource<CommunityCatalogProvider>=new EtaListDataSource<CommunityCatalogProvider>();private entriesKey:string='';
  aboutToAppear():void{this.refreshRows();}
  private refreshRows():void{const rows=this.controller?.community?.providers()||[];const key=rows.map(p=>p.id+':'+p.models.length).join(',')+this.state.catalog.info?.fetchedAt;if(key!==this.entriesKey){this.entriesKey=key;this.source.replace(rows);}}
  private sourceLabel():Resource{return this.state.catalog.info?.source==='snapshot'?$r('app.string.eta_catalog_snapshot'):this.state.catalog.info?.source==='cache'?$r('app.string.eta_catalog_cache'):this.state.catalog.info?.source==='online'?$r('app.string.eta_catalog_online'):this.state.catalog.loading?$r('app.string.eta_catalog_loading'):$r('app.string.eta_catalog_missing');}
  @Builder private refreshButton(){Button({type:ButtonType.Normal}){Image($r('app.media.ic_rounded_refresh')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface'))}.width(S.Dp48).height(S.Dp48).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.eta_catalog_refresh')).enabled(!this.state.catalog.loading&&!this.state.catalog.refreshing).onClick(()=>{void this.controller?.community?.refresh();})}
  private failureText():Resource{
    switch(this.state.catalog.failureKind){
      case 'http':return $r('app.string.catalog_i18n_error_http',String(this.state.catalog.httpStatus));
      case 'timeout':return $r('app.string.catalog_i18n_error_timeout');
      case 'host':return $r('app.string.catalog_i18n_error_host');
      case 'ssl':return $r('app.string.catalog_i18n_error_ssl');
      case 'size':return $r('app.string.catalog_i18n_error_too_large');
      case 'format':return $r('app.string.catalog_i18n_error_invalid_format');
      case 'io':return $r('app.string.catalog_i18n_error_io');
      default:return $r('app.string.catalog_i18n_error_generic');
    }
  }
  private failureSummary():Resource{
    const message=this.failureText();
    if(!this.state.catalog.info)return message;
    // On the Previewer the resource manager can return an empty string.
    if(this.state.catalog.failureKind==='generic')return $r('app.string.pang_catalog_refresh_error');
    try{
      const resources=this.getUIContext().getHostContext()?.resourceManager;
      const detail=this.state.catalog.failureKind==='http'?
        resources?.getStringSync(message.id,String(this.state.catalog.httpStatus)):resources?.getStringSync(message.id);
      if(detail)return $r('app.string.catalog_i18n_update_failed_fallback',detail);
    }catch(_){}
    return message;
  }
  @Builder private status(){Column(){
    EtaPreferenceRow({title:$r('app.string.eta_catalog_title'),summary:$r('app.string.eta_catalog_key_hint')});EtaPreferenceDivider({hasLeading:false})
    EtaPreferenceRow({title:$r('app.string.eta_catalog_candidates'),summary:$r('app.string.eta_catalog_candidates_hint')});EtaPreferenceDivider({hasLeading:false})
    EtaPreferenceRow({title:this.sourceLabel(),summary:$r('app.string.eta_catalog_provider_count',this.state.catalog.info?.providerCount||0)})
    if(this.state.catalog.refreshing){EtaPreferenceDivider({hasLeading:false});EtaPreferenceRow({title:$r('app.string.eta_catalog_refreshing')})}
    if(this.state.catalog.refreshError){
      EtaPreferenceDivider({hasLeading:false})
      EtaPreferenceRow({controlId:'catalog-update-error',title:$r('app.string.catalog_i18n_update_failed'),summary:this.failureSummary()})
    }
    if(this.state.catalog.loadError&&!this.state.catalog.info){
      EtaPreferenceDivider({hasLeading:false})
      EtaPreferenceRow({controlId:'catalog-read-error',title:$r('app.string.catalog_i18n_local_load_failed'),
        summary:this.state.catalog.loadFailure==='size'?$r('app.string.repo_err_catalog_size_limit'):$r('app.string.catalog_i18n_local_load_failed_summary')})
    }
  }}
  @Builder private provider(p:CommunityCatalogProvider){Column(){
    Text(p.name).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
    Text(p.baseUrl).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
    Text(){
      Span(catalogProtocols(p).map((protocol:ModelProtocol)=>catalogProtocolLabel(protocol)).join(' / ')+' · ')
      Span($r('app.string.eta_catalog_models_count',p.models.length))
    }.fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
  }.width('100%').alignItems(HorizontalAlign.Start)}
  @Builder private body(){List(){
    ListItem(){TextInput({text:this.typedQuery.show(this.state.catalog.query),placeholder:$r('app.string.ui_search_provider_74e049')}).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).margin({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8}).onChange((v:string)=>this.controller?.community?.search(this.typedQuery.typed(v)))}
    ListItem(){ProviderSection({title:$r('app.string.eta_catalog_status'),content:() => { this.status(); }})}
    ListItem(){EtaPreferenceGroupTitle({title:$r('app.string.eta_catalog_provider_count',this.source.totalCount())})}
    if(this.state.catalog.loading){ListItem(){LoadingProgress().width(S.Dp28).height(S.Dp28).margin(S.Dp40)}}
    if(!this.source.totalCount()&&!this.state.catalog.loading){ListItem(){Text($r('app.string.eta_catalog_empty')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding(S.Dp24)}}
    LazyForEach(this.source,(p:CommunityCatalogProvider)=>{ListItem(){EtaCard({insidePadding:S.Dp16,clickable:true,sinkFeedback:true,content:()=>{this.provider(p);},onAction:()=>this.controller?.chooseCommunity(p.id)}).margin({left:S.Dp16,right:S.Dp16,top:S.Dp6,bottom:S.Dp6})}},(p:CommunityCatalogProvider)=>renderKey(p.id,p))
  }.width('100%').height('100%').scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring)}
  build(){ProviderPage({title:$r('app.string.eta_catalog_add'),blurEnabled:this.state.appearance.blurEnabled,actions:() => { this.refreshButton(); },content:() => { this.body(); },onBack:()=>this.controller?.back()})}
}
@Component
export struct CommunityCatalogProviderScreen {
  private typedModelQuery:TypedText=new TypedText();
  @Prop @Watch('refreshRows') state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  private source:EtaListDataSource<CommunityCatalogModel>=new EtaListDataSource<CommunityCatalogModel>();private entriesKey:string='';
  aboutToAppear():void{this.refreshRows();}
  private refreshRows():void{const rows=this.controller?.community?.models()||[];const key=this.state.catalog.selection?.id+'\n'+rows.map(m=>m.modelId).join('\n');if(key!==this.entriesKey){this.entriesKey=key;this.source.replace(rows);}}
  private selectedProvider():CommunityCatalogProvider|null{
    const header=this.state.catalog.selection;
    const provider=this.controller?.community?.state.selection;
    return header&&provider&&header.id===provider.id?provider:header;
  }
  @Builder private importButton(){EtaTextButton({text:$r('app.string.eta_catalog_import',this.state.catalog.selectedIds.length),isEnabled:!!this.state.catalog.selection&&!!this.state.catalog.selectedIds.length&&!this.state.catalog.importing,onAction:()=>{void this.controller?.importCommunity();}})}
  @Builder private filterChip(label:ResourceStr,count:number,protocol?:ModelProtocol){
    Button({type:ButtonType.Capsule}){
      Row({space:S.Dp4}){
        Text(label).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))
        Text(String(count)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))
      }.padding({left:S.Dp12,right:S.Dp12})
    }.constraintSize({minHeight:S.Dp48}).backgroundColor(this.state.catalog.protocolFilter===protocol?$r('app.color.miuix_surface_container'):$r('app.color.eta_transparent'))
      .enabled(!this.state.catalog.importing).id('catalog-protocol-'+(protocol||'all'))
      .onClick(()=>this.controller?.community?.filterProtocol(protocol))
  }
  @Builder private providerInfo(){Column(){
    EtaPreferenceRow({title:$r('app.string.ui_name_1be7ae'),summary:this.state.catalog.selection?.name||''});EtaPreferenceDivider({hasLeading:false})
    if(this.state.catalog.selection){
      EtaPreferenceRow({controlId:'catalog41-protocol-row',title:$r('app.string.provider_i18n_api_protocol'),summary:catalogProtocolNames(this.selectedProvider())});EtaPreferenceDivider({hasLeading:false})
    }
    EtaPreferenceRow({title:$r('app.string.eta_provider_base_url'),summary:this.state.catalog.selection?.baseUrl||''})
  }}
  @Builder private body(){List(){
    ListItem(){ProviderSection({title:$r('app.string.eta_catalog_provider'),content:() => { this.providerInfo(); }})}
    ListItem(){Column({space:S.Dp4}){
      Text($r('app.string.eta_catalog_selected',this.state.catalog.selectedIds.length,this.selectedProvider()?.models.length||0)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      Text($r('app.string.eta_catalog_import_hint')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      if(this.state.catalog.importing){
        Text($r('app.string.catalog_i18n_import_in_progress')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }else if(this.state.catalog.importError){
        Text(this.state.catalog.importIssue==='expired'?$r('app.string.catalog_i18n_selection_expired'):$r('app.string.pang_catalog_save_error'))
          .id('catalog-import-error').fontSize(F.Body2).fontColor($r('app.color.miuix_error'))
      }
    }.padding({left:S.Dp20,right:S.Dp20,top:S.Dp4,bottom:S.Dp4}).width('100%').alignItems(HorizontalAlign.Start)}
    ListItem(){TextInput({text:this.typedModelQuery.show(this.state.catalog.modelQuery),placeholder:$r('app.string.eta_catalog_search_models')}).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).margin({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8}).onChange((v:string)=>this.controller?.community?.searchModels(this.typedModelQuery.typed(v)))}
    if(catalogProtocols(this.selectedProvider()).length>1){
      ListItem(){
        Scroll(){
          Row(){
            this.filterChip($r('app.string.model_picker_filter_all'),this.selectedProvider()?.models.length||0)
            ForEach(catalogProtocols(this.selectedProvider()),(protocol:ModelProtocol)=>{
              this.filterChip(catalogProtocolLabel(protocol),protocolCount(this.selectedProvider(),protocol),protocol)
            },(protocol:ModelProtocol)=>protocol)
          }.backgroundColor($r('app.color.miuix_secondary')).borderRadius(S.Dp24).padding(S.Dp4)
        }.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).padding({left:S.Dp16,right:S.Dp16})
      }
    }
    ListItem(){Row(){EtaTextButton({text:$r('app.string.eta_catalog_select_visible'),isEnabled:!!this.source.totalCount()&&!this.state.catalog.importing,onAction:()=>this.controller?.community?.selectVisible()});Blank();EtaTextButton({text:$r('app.string.eta_catalog_clear'),isEnabled:!!this.state.catalog.selectedIds.length&&!this.state.catalog.importing,onAction:()=>this.controller?.community?.clear()})}.padding({left:S.Dp16,right:S.Dp16}).width('100%')}
    ListItem(){EtaPreferenceGroupTitle({title:$r('app.string.eta_catalog_models_title',this.source.totalCount())})}
    if(!this.source.totalCount()){ListItem(){Text($r('app.string.page_no_matching_model_found_ae7e96')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding(S.Dp24)}}
    LazyForEach(this.source,(model:CommunityCatalogModel)=>{ListItem(){EtaCheckboxPreference({title:model.displayName,summary:model.modelId+' · '+String(model.contextWindow)+' tokens'+(model.releaseDate?' · '+model.releaseDate:''),checked:this.state.catalog.selectedIds.includes(model.modelId),isEnabled:!this.state.catalog.importing,onCheckedChange:()=>this.controller?.community?.toggle(model.modelId)})}.margin({left:S.Dp16,right:S.Dp16}).backgroundColor($r('app.color.miuix_surface_container'))},(model:CommunityCatalogModel)=>renderKey(model.modelId,model))
  }.width('100%').height('100%').scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring)}
  build(){ProviderPage({title:this.state.catalog.selection?.name||$r('app.string.eta_catalog_pick'),blurEnabled:this.state.appearance.blurEnabled,actions:() => { this.importButton(); },content:() => { this.body(); },onBack:()=>this.controller?.back()})}
}

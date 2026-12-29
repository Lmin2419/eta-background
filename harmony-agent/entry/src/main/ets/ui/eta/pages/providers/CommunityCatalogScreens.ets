// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/CommunityCatalogScreens.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaListSkeleton } from '../../components/EtaSkeleton';
import { TypedText } from '../../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../../core/foundation/controller';
import { intl,i18n } from '@kit.LocalizationKit';
import { ReasoningEffort } from '../../../../core/eta/protocol/providerTypes';
import { formatCompactTokenCount } from '../../../../core/eta/modelPicker';
import { LocaleNumberFormatter } from '../../components/AgentChatModelControls';
import { ListEmptyState } from '../../components/EtaSmallComponents';
import { EtaPreferenceGroupItem } from '../../components/EtaPreferenceGroupItem';
import { ModelProtocol,protocolName } from '../../../../core/protocols';
import { catalogProtocols, catalogProtocolLabel, protocolCount, CommunityCatalogProvider, CommunityCatalogModel } from '../../../../core/eta/communityCatalog';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../../core/eta/tokens';
import { ProviderSection, ProviderPage } from './ProviderComponents';
import { EtaListDataSource } from '../../components/EtaListDataSource';
import { EtaPreferenceRow } from '../../components/EtaPreferenceRow';
import { EtaPreferenceDivider, EtaPreferenceGroupTitle } from '../../components/EtaPreferenceStyle';
import { EtaTextButton } from '../../components/EtaControls';
import { EtaCard } from '../../components/EtaCard';
import { renderKey } from '../../../../core/eta/renderKey';
@Component
export struct CommunityCatalogScreen {
  private typedQuery:TypedText=new TypedText();
  @Prop @Watch('refreshRows') state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  @State private visibleCount:number=0;
  private source:EtaListDataSource<CommunityCatalogProvider>=new EtaListDataSource<CommunityCatalogProvider>();private entriesKey:string='';
  aboutToAppear():void{this.refreshRows();}
  private refreshRows():void{const rows=this.controller?.community?.providers()||[];const key=rows.map(p=>p.id+':'+p.models.length).join(',')+this.state.catalog.info?.fetchedAt;if(key!==this.entriesKey){this.entriesKey=key;this.visibleCount=rows.length;this.source.replace(rows);}}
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
  private updated():string{
    const timestamp=this.state.catalog.info?.fetchedAt;
    if(!timestamp)return '';
    const date=new Date(timestamp);
    if(!Number.isFinite(date.getTime()))return '';
    try{
      return new intl.DateTimeFormat(i18n.System.getAppPreferredLanguage(),{dateStyle:'medium',timeStyle:'short'}).format(date);
    }catch(_){return date.toLocaleString();}
  }
  @Builder private refreshStatus(){
    Column(){
      Text(this.sourceLabel()).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'))
      if(this.state.catalog.info){
        Text(){
          Span($r('app.plural.catalog_i18n_providers_count',this.state.catalog.info.providerCount,this.state.catalog.info.providerCount))
          if(this.updated()){
            Span(' · ')
            Span($r('app.string.catalog_i18n_updated_at',this.updated()))
          }
        }.fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  @Builder private emptyIcon(){
    Image(this.state.catalog.info?$r('app.media.ic_rounded_search_off'):$r('app.media.ic_rounded_cloud_off'))
      .width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface_variant_summary'))
  }
  @Builder private retryOrClear(){
    if(!this.state.catalog.info||!this.state.catalog.query.trim()){
      EtaTextButton({controlId:'catalog-refresh-empty',text:$r('app.string.eta_catalog_refresh'),
        isEnabled:!this.state.catalog.loading&&!this.state.catalog.refreshing,onAction:()=>{void this.controller?.community?.refresh();}})
    }else{
      EtaTextButton({controlId:'catalog-clear-search',text:$r('app.string.eta_clear_search'),
        onAction:()=>this.controller?.community?.search(this.typedQuery.typed(''))})
    }
  }
  @Builder private status(){Column(){
    EtaPreferenceRow({title:$r('app.string.eta_catalog_title'),summary:$r('app.string.catalog_i18n_community_privacy')});EtaPreferenceDivider({hasLeading:false})
    EtaPreferenceRow({title:$r('app.string.eta_catalog_candidates'),summary:$r('app.string.eta_catalog_candidates_hint')});EtaPreferenceDivider({hasLeading:false})
    EtaPreferenceRow({hasCustomTitle:true,titleAction:()=>{this.refreshStatus();}})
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
      Span($r('app.plural.catalog_i18n_importable_models_count',p.models.length,p.models.length))
    }.fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
  }.width('100%').alignItems(HorizontalAlign.Start).padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp12})}
  @Builder private body(){List(){
    ListItem(){TextInput({text:this.typedQuery.show(this.state.catalog.query),placeholder:$r('app.string.ui_search_provider_74e049')}).id('catalog-provider-query').fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).margin({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8}).onChange((v:string)=>this.controller?.community?.search(this.typedQuery.typed(v)))}
    ListItem(){ProviderSection({title:$r('app.string.eta_catalog_status'),content:() => { this.status(); }})}
    ListItem(){EtaPreferenceGroupTitle({title:$r('app.string.catalog_i18n_importable_providers',this.visibleCount)})}
    if(!this.state.catalog.info&&this.state.catalog.loading){
      ListItem(){EtaListSkeleton().padding({left:16,right:16})}
    }else if(!this.visibleCount){
      ListItem(){
        ListEmptyState({title:this.state.catalog.info?$r('app.string.eta_catalog_empty'):$r('app.string.catalog_i18n_empty_no_catalog'),
          summary:this.state.catalog.info?$r('app.string.catalog_i18n_empty_no_match_summary'):$r('app.string.catalog_i18n_empty_no_catalog_summary'),
          hasIcon:true,icon:()=>{this.emptyIcon();},hasAction:true,action:()=>{this.retryOrClear();}})
      }
    }
    LazyForEach(this.source,(p:CommunityCatalogProvider)=>{ListItem(){EtaCard({insidePadding:S.Dp0,clickable:true,sinkFeedback:false,content:()=>{this.provider(p);},onAction:()=>this.controller?.chooseCommunity(p.id)}).margin({left:S.Dp16,right:S.Dp16,top:S.Dp6,bottom:S.Dp6})}},(p:CommunityCatalogProvider)=>renderKey(p.id,p))
  }.width('100%').height('100%').scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring)}
  build(){ProviderPage({title:$r('app.string.eta_catalog_add'),blurEnabled:this.state.appearance.blurEnabled,actions:() => { this.refreshButton(); },content:() => { this.body(); },onBack:()=>this.controller?.back()})}
}
@Component
export struct CommunityCatalogProviderScreen {
  private typedModelQuery:TypedText=new TypedText();
  @Prop @Watch('refreshRows') state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  @State private visibleCount:number=0;
  private source:EtaListDataSource<CommunityCatalogModel>=new EtaListDataSource<CommunityCatalogModel>();private entriesKey:string='';
  aboutToAppear():void{this.refreshRows();}
  private refreshRows():void{const rows=this.controller?.community?.models()||[];const key=this.state.catalog.selection?.id+'\n'+rows.map(m=>m.modelId).join('\n');if(key!==this.entriesKey){this.entriesKey=key;this.visibleCount=rows.length;this.source.replace(rows);}}
  private selectedProvider():CommunityCatalogProvider|null{
    const header=this.state.catalog.selection;
    const provider=this.controller?.community?.state.selection;
    return header&&provider&&header.id===provider.id?provider:header;
  }
  @Builder private importButton(){EtaTextButton({text:$r('app.string.catalog_i18n_import_count',this.state.catalog.selectedIds.length),isEnabled:!!this.state.catalog.selection&&!!this.state.catalog.selectedIds.length&&!this.state.catalog.importing,onAction:()=>{void this.controller?.importCommunity();}})}
  @Builder private filterChip(label:ResourceStr,count:number,protocol?:ModelProtocol){
    Button({type:ButtonType.Capsule}){
      Row({space:S.Dp4}){
        Text(label).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))
        if(protocol){Text(String(count)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))}
      }.padding({left:S.Dp12,right:S.Dp12})
    }.constraintSize({minHeight:S.Dp48}).backgroundColor(this.state.catalog.protocolFilter===protocol?$r('app.color.miuix_surface_container'):$r('app.color.eta_transparent'))
      .enabled(!this.state.catalog.importing).id('catalog-protocol-'+(protocol||'all'))
      .onClick(()=>this.controller?.community?.filterProtocol(protocol))
  }
  @Builder private choice(model:CommunityCatalogModel){
    CatalogChoice({model:model,selected:this.state.catalog.selectedIds.includes(model.modelId),isEnabled:!this.state.catalog.importing,
      onAction:()=>this.controller?.community?.toggle(model.modelId)})
  }
  private protocolSummary():ResourceStr{
    const current=this.selectedProvider();
    if(!current)return '';
    const other=catalogProtocols(current).filter(p=>p!==current.protocol).map(catalogProtocolLabel);
    const main=protocolName(current.protocol);
    return other.length?$r('app.string.catalog_i18n_protocol_mixed',main,other.join(' / ')):main;
  }
  @Builder private url(){
    Column(){
      Text($r('app.string.eta_provider_base_url')).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'))
      Text(this.state.catalog.selection?.baseUrl||'').fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .copyOption(CopyOptions.LocalDevice)
    }.alignItems(HorizontalAlign.Start).width('100%')
  }
  @Builder private goBack(){
    EtaTextButton({controlId:'catalog-back',text:$r('app.string.action_back'),onAction:()=>this.controller?.back()})
  }
  @Builder private clearModelSearch(){
    if(this.state.catalog.modelQuery.trim()){
      EtaTextButton({controlId:'catalog-clear-model-search',text:$r('app.string.eta_clear_search'),
        onAction:()=>this.controller?.community?.searchModels(this.typedModelQuery.typed(''))})
    }else{
      this.goBack()
    }
  }
  @Builder private providerInfo(){Column(){
    EtaPreferenceRow({title:$r('app.string.ui_name_1be7ae'),summary:this.state.catalog.selection?.name||''});EtaPreferenceDivider({hasLeading:false})
    if(this.state.catalog.selection){
      EtaPreferenceRow({controlId:'catalog41-protocol-row',title:$r('app.string.provider_i18n_api_protocol'),summary:this.protocolSummary()});EtaPreferenceDivider({hasLeading:false})
    }
    EtaPreferenceRow({hasCustomTitle:true,titleAction:()=>{this.url();}})
  }}
  @Builder private body(){List(){
    if(!this.state.catalog.selection){
      ListItem(){
        if(this.state.catalog.loading){
          EtaListSkeleton().padding({left:16,right:16})
        }else{
          ListEmptyState({title:$r('app.string.catalog_i18n_provider_not_found'),
            summary:$r('app.string.catalog_i18n_provider_not_found_summary'),hasAction:true,action:()=>{this.goBack();}})
        }
      }
    }else{
    ListItem(){ProviderSection({title:$r('app.string.eta_catalog_provider'),content:() => { this.providerInfo(); }})}
    ListItem(){Column({space:S.Dp4}){
      Text($r('app.string.catalog_selected_of_total',this.state.catalog.selectedIds.length,this.selectedProvider()?.models.length||0)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      Text($r('app.string.eta_catalog_import_hint')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      if(this.state.catalog.importing){
        Text($r('app.string.catalog_i18n_import_in_progress')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }else if(this.state.catalog.importError){
        Text(this.state.catalog.importIssue==='expired'?$r('app.string.catalog_i18n_selection_expired'):$r('app.string.pang_catalog_save_error'))
          .id('catalog-import-error').fontSize(F.Body2).fontColor($r('app.color.miuix_error'))
      }
    }.padding({left:S.Dp20,right:S.Dp20,top:S.Dp4,bottom:S.Dp4}).width('100%').alignItems(HorizontalAlign.Start)}
    ListItem(){TextInput({text:this.typedModelQuery.show(this.state.catalog.modelQuery),placeholder:$r('app.string.eta_catalog_search_models')}).id('catalog-model-query').fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).margin({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8}).onChange((v:string)=>this.controller?.community?.searchModels(this.typedModelQuery.typed(v)))}
    if(catalogProtocols(this.selectedProvider()).length>1){
      ListItem(){
        Scroll(){
          Row(){
            this.filterChip($r('app.string.catalog_i18n_filter_all',this.selectedProvider()?.models.length||0),0)
            ForEach(catalogProtocols(this.selectedProvider()),(protocol:ModelProtocol)=>{
              this.filterChip(catalogProtocolLabel(protocol),protocolCount(this.selectedProvider(),protocol),protocol)
            },(protocol:ModelProtocol)=>protocol)
          }.backgroundColor($r('app.color.miuix_secondary')).borderRadius(S.Dp24).padding(S.Dp4)
        }.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).padding({left:S.Dp16,right:S.Dp16,top:S.Dp4,bottom:S.Dp4})
      }
    }
    ListItem(){Row(){EtaTextButton({text:$r('app.string.eta_catalog_select_visible'),isEnabled:!!this.visibleCount&&!this.state.catalog.importing,onAction:()=>this.controller?.community?.selectVisible()});Blank();EtaTextButton({text:$r('app.string.eta_catalog_clear'),isEnabled:!!this.state.catalog.selectedIds.length&&!this.state.catalog.importing,onAction:()=>this.controller?.community?.clear()})}.padding({left:S.Dp16,right:S.Dp16}).width('100%')}
    ListItem(){EtaPreferenceGroupTitle({title:$r('app.string.catalog_i18n_models_count',this.visibleCount)})}
    if(!this.visibleCount){
      ListItem(){ListEmptyState({title:$r('app.string.catalog_i18n_no_matching_models'),hasAction:true,action:()=>{this.clearModelSearch();}})}
    }
    LazyForEach(this.source,(model:CommunityCatalogModel,index:number)=>{
      ListItem(){
        EtaPreferenceGroupItem({first:index===0,last:index===this.visibleCount-1,hasLeading:false,content:()=>{this.choice(model);}})
      }
    },(model:CommunityCatalogModel,index:number)=>renderKey(String(index)+'-'+this.visibleCount+'-'+model.modelId,model))
    }
  }.width('100%').height('100%').scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring)}
  build(){ProviderPage({title:this.state.catalog.selection?.name||$r('app.string.eta_catalog_pick'),blurEnabled:this.state.appearance.blurEnabled,actions:() => { this.importButton(); },content:() => { this.body(); },onBack:()=>this.controller?.back()})}
}

@Component
struct CatalogChoice {
  @Prop model:CommunityCatalogModel={modelId:'',displayName:'',contextWindow:0,inputModalities:[],releaseDate:null,
    reasoning:false,structuredOutput:null,supportsTemperature:null};
  @Prop selected:boolean=false;
  @Prop isEnabled:boolean=true;
  onAction:()=>void=()=>{};
  private tokens():string{return formatCompactTokenCount(this.model.contextWindow,new LocaleNumberFormatter());}
  private effort(value:ReasoningEffort):Resource{
    switch(value){
      case 'off':return $r('app.string.pang_reasoning_off');
      case 'minimal':return $r('app.string.pang_reasoning_minimal');
      case 'low':return $r('app.string.pang_reasoning_low');
      case 'medium':return $r('app.string.pang_reasoning_medium');
      case 'high':return $r('app.string.pang_reasoning_high');
      case 'xhigh':return $r('app.string.pang_reasoning_xhigh');
      case 'max':return $r('app.string.pang_reasoning_max');
      default:return $r('app.string.pang_reasoning_default');
    }
  }
  private reasoning():Resource{
    const caps=this.model.reasoningCapabilities;
    if(!caps)return $r('app.string.catalog_i18n_reasoning_supported');
    const toggle=!!caps.canDisable&&!caps.mandatory;
    if(caps.supportedEfforts.length){
      const values=caps.supportedEfforts.slice();
      if(toggle)values.unshift('off');
      const resources=this.getUIContext().getHostContext()?.resourceManager;
      const labels=values.map((value:ReasoningEffort)=>{
        try{return resources?.getStringSync(this.effort(value).id)||value;}
        catch(_){return value;}
      });
      return $r('app.string.catalog_i18n_reasoning_efforts',labels.join('/'));
    }
    return toggle?$r('app.string.catalog_i18n_reasoning_toggle'):$r('app.string.catalog_i18n_reasoning_always_on');
  }
  @Builder private modelTitle(){
    Column(){
      Text(this.model.displayName).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'))
      Text(){
        Span(this.model.modelId)
        if(this.model.protocolOverride){Span(' · '+catalogProtocolLabel(this.model.protocolOverride))}
        Span(' · ')
        Span($r('app.string.catalog_i18n_context_tokens',this.tokens()))
        if(this.model.reasoning){Span(' · ');Span(this.reasoning())}
        if(this.model.releaseDate){Span(' · '+this.model.releaseDate)}
      }.fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
    }.alignItems(HorizontalAlign.Start).width('100%')
  }
  @Builder private check(){
    if(this.selected){
      Image($r('app.media.pang_symbol_check')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.miuix_primary'))
    }else{
      Row().width(S.Dp20).height(S.Dp20)
    }
  }
  build(){
    EtaPreferenceRow({hasCustomTitle:true,titleAction:()=>{this.modelTitle();},hasActions:true,endActions:()=>{this.check();},
      isEnabled:this.isEnabled,onAction:this.onAction}).accessibilitySelected(this.selected)
  }
}

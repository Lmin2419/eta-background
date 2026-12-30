// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderModelsTab.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaSearchField } from '../../components/EtaSearchField';
import { providerStatusText } from '../../../pang/model/ProviderStatus';
import { ModelProtocol } from '../../../../core/protocols';
import { ModelRequestEdit } from '../../../../core/foundation/providerEditor';
import { customBodyError, outputOverride } from '../../../../core/pang/model/customBody';
import { previewModelEndpoint } from '../../../../core/pang/model/endpointPreview';
import { sameCatalogOrigin, supportsModelProtocolOverride } from '../../../../core/eta/catalogRouting';
import { ProviderCustomBody } from '../../../pang/model/ProviderCustomBody';
import { EtaDropdownPreference, EtaDropdownItem } from '../../components/EtaDropdownPreference';
import { implementedProtocol } from '../../../../core/eta/protocol/foundationProviderBridge';
import { FoundationController, ShellState, emptyShellState } from '../../../../core/foundation/controller';
import { ProviderModelUi, contextWindowInputError, contextWindowPresets } from '../../../../core/eta/providerConfigDraft';
import { EtaComponentSizes as S, EtaProviderDefaults as P, MiuixFontSizes as F } from '../../../../core/eta/tokens';
import { ProviderSection, ProviderTextField } from './ProviderComponents';
import { EtaListDataSource } from '../../components/EtaListDataSource';
import { EtaArrowPreference } from '../../components/EtaPreferenceRow';
import { EtaPreferenceDivider } from '../../components/EtaPreferenceStyle';
import { EtaCheckboxPreference, EtaSwitchPreference } from '../../components/EtaSelectionPreferences';
import { EtaTextButton } from '../../components/EtaControls';
import { EtaDialogContent, MiuixDialogActions } from '../../components/EtaDialogs';
import { EtaChoiceChip } from '../../components/EtaSmallComponents';
import { EtaHaptics } from '../../../../platform/EtaHaptics';
import { EtaHaptic } from '../../../../core/eta/hapticFeedback';
import { NativeGeminiMode, configurableGeminiEfforts, geminiDraft, CapabilityDraft, ModelCapabilityEdit, capabilityDraft, toggleReasoning, toggleEffort, resetAutomaticReasoning, updatedCapabilities, editorEfforts, compactModelTokens, supportsModelReasoning } from '../../../../core/eta/modelCapabilityEditor';
import { ReasoningEffort } from '../../../../core/eta/protocol/providerTypes';
import { effortDisplayName, geminiReasoningCapabilities } from '../../../../core/eta/reasoningCapabilityResolver';
import { renderKey } from '../../../../core/eta/renderKey';
@CustomDialog
struct ModelEditDialog {
  controller?:CustomDialogController;
  model:ProviderModelUi={id:'',modelId:'',displayName:'',sortOrder:0,enabled:true};
  @State private name:string='';@State private modelIdText:string='';@State private contextWindow:string='';@State private error:string='';
  nativeGemini:boolean=false;
  vertex:boolean=false;
  allowProtocolOverride:boolean=false;
  providerProtocol:ModelProtocol='chat_completions';
  protocolName:string='';
  private mode():NativeGeminiMode{return this.vertex?'vertex':'interactions';}
  private modelValid():boolean{return !this.vertex||/^(?:(?:publishers\/google\/)?models\/)?gemini-4-[a-z0-9][a-z0-9.-]*$/i.test(this.modelIdText.trim());}
  private initialCapabilities(reset:boolean=false):CapabilityDraft{
    if(this.nativeGemini)return geminiDraft(this.modelIdText,this.mode(),this.model.metadata,reset);
    return reset?resetAutomaticReasoning(this.model.metadata):capabilityDraft(this.model.metadata);
  }
  private availableEfforts():ReasoningEffort[]{
    return this.nativeGemini&&!this.vertex?configurableGeminiEfforts:editorEfforts(this.capabilities,this.modelIdText,this.vertex);
  }
  private deleteConfirmation():void{
    this.getUIContext().showAlertDialog({title:$r('app.string.ui_delete_model_cf24da'),
      message:$r('app.string.provider_model_delete_summary',this.model.displayName),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.ui_delete_3755f5'),fontColor:$r('app.color.miuix_error'),
        action:()=>{this.onDelete();this.controller?.close();}}});
  }
  providerUrl:string='';
  savedBody:string='';
  @State private customBody:string='';
  @State private output:string='';
  @State private overrideUrl:string='';
  @State private api:ModelProtocol|undefined=undefined;
  private choices:ModelProtocol[]=['anthropic','responses','chat_completions','gemini'];
  private outputValid():boolean{try{outputOverride(this.output);return true;}catch(_){return false;}}
  private addressValid():boolean{return !this.allowProtocolOverride||!this.overrideUrl.trim()||sameCatalogOrigin(this.providerUrl,this.overrideUrl);}
  private endpoint():string{
    if(!this.allowProtocolOverride||(!this.api&&!this.overrideUrl.trim()))return '';
    return previewModelEndpoint(this.providerUrl,this.api||this.providerProtocol,this.overrideUrl,this.modelIdText);
  }
  private requestEdit():ModelRequestEdit{return {maxOutput:this.output,customBody:this.customBody,protocol:this.api,baseUrl:this.overrideUrl};}
  private choicesUi():EtaDropdownItem[]{
    return [new EtaDropdownItem('inherit',$r('app.string.provider_i18n_model_protocol_inherit')),
      new EtaDropdownItem('anthropic','Messages'),new EtaDropdownItem('responses','Responses'),
      new EtaDropdownItem('chat','Chat'),new EtaDropdownItem('gemini','Gemini')];
  }
  @State private capabilities:CapabilityDraft=capabilityDraft();
  onDelete:()=>void=()=>{};
  onSubmit:(previous:string,id:string,name:string,context:string,vision:boolean|undefined,capabilities:ModelCapabilityEdit,request:ModelRequestEdit)=>boolean=()=>false;
  aboutToAppear():void{this.name=this.model.displayName||
      this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.page_custom_model_25be0f').id)||'';this.modelIdText=this.model.id;this.contextWindow=this.model.contextWindow||this.model.metadata?.catalogContextWindow?String(this.model.contextWindow||this.model.metadata?.catalogContextWindow):'';this.capabilities=this.initialCapabilities();
    this.customBody=this.savedBody;
    this.output=String(this.model.metadata?.maxOutputTokensOverride??this.model.metadata?.maxOutputTokens??'');
    this.api=this.model.metadata?.protocolOverride;
    this.overrideUrl=this.model.metadata?.baseUrlOverride||'';
  }
  @Builder private body(){Column(){
    Scroll(){Column({space:S.Dp12}){
      ProviderTextField({controlId:'provider-model-name',value:this.name,label:$r('app.string.ui_display_name_ed16be'),onChange:(v:string)=>{this.name=v;}})
      ProviderTextField({controlId:'provider-model-id',value:this.modelIdText,label:$r('app.string.eta_model_identifier'),onChange:(v:string)=>{this.modelIdText=v;if(this.nativeGemini&&!this.capabilities.overrideActive)this.capabilities=this.initialCapabilities();}})
      if(this.modelIdText.trim()&&!this.modelValid()){Text($r('app.string.provider_url_vertex_gemini4_only')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_error'))}
      ProviderTextField({isRequired:true,value:this.contextWindow,label:$r('app.string.ui_context_length_tokens_227860'),onChange:(v:string)=>{this.contextWindow=v.replace(/\D/g,'');}})
      Flex({wrap:FlexWrap.Wrap}){ForEach(contextWindowPresets,(preset:number)=>{EtaChoiceChip({text:compactModelTokens(preset),selected:Number(this.contextWindow)===preset,onAction:()=>{this.contextWindow=String(preset);}}).margin({right:S.Dp8,bottom:S.Dp8})},(preset:number)=>String(preset))}.width('100%')
      Text(!this.contextWindow?$r('app.string.provider_context_window_hint'):contextWindowInputError(this.contextWindow)?$r('app.string.provider_context_window_invalid'):contextWindowPresets.includes(Number(this.contextWindow))?$r('app.string.provider_context_window_usage'):$r('app.string.provider_context_window_value',compactModelTokens(Number(this.contextWindow)))).fontSize(F.Footnote2).fontColor(this.contextWindow&&contextWindowInputError(this.contextWindow)?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary'))
      ProviderTextField({controlId:'provider-model-output',value:this.output,label:$r('app.string.provider_i18n_max_output_tokens_label'),onChange:(v:string)=>{this.output=v.replace(/\D/g,'');}})
      if(!this.output.trim()&&this.model.metadata?.maxOutputTokens){
        Text($r('app.string.provider_i18n_max_output_tokens_fallback',compactModelTokens(this.model.metadata!.maxOutputTokens!)))
          .fontColor($r('app.color.miuix_on_surface_variant_summary')).fontSize(F.Footnote2)
      }
      if(!this.outputValid()){Text($r('app.string.provider_i18n_max_output_tokens_invalid')).fontColor($r('app.color.miuix_error')).fontSize(F.Footnote1)}
      Row(){Column(){
        Text(this.nativeGemini?$r('app.string.provider_i18n_gemini_thinking_levels'):$r('app.string.ui_support_thinking_5b9e4c')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
        Text(this.nativeGemini?$r('app.string.provider_i18n_gemini_thinking_summary'):this.capabilities.overrideActive?$r('app.string.page_covered_model_automatic_capabilities_3fa7d4'):this.model.metadata?.reasoning?$r('app.string.provider_auto_reasoning_detected'):$r('app.string.provider_auto_reasoning_unknown')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({top:S.Dp2})
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      Toggle({type:ToggleType.Switch,isOn:this.capabilities.enabled}).id('provider-model-reasoning').onChange((v:boolean)=>{this.capabilities=toggleReasoning(this.capabilities,v);})
      }.width('100%').padding({left:S.Dp4,right:S.Dp4,top:S.Dp6,bottom:S.Dp6}).margin({top:S.Dp16})
      if(this.capabilities.enabled){Flex({wrap:FlexWrap.Wrap}){ForEach(this.availableEfforts(),(effort:ReasoningEffort)=>{
        EtaChoiceChip({text:effortDisplayName(effort),selected:this.capabilities.efforts.includes(effort),isEnabled:true,onAction:()=>{this.capabilities=toggleEffort(this.capabilities,effort);}}).margin({right:S.Dp8,bottom:S.Dp8})
      },(effort:ReasoningEffort)=>effort)}.width('100%').margin({top:S.Dp10})}
      Text(this.nativeGemini?(this.vertex?$r('app.string.provider_i18n_vertex_effort_help'):$r('app.string.provider_i18n_gemini_effort_help')):$r('app.string.ui_only_check_the_ranges_actually_supported_by_the_mode_2c343d')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      if(this.allowProtocolOverride){
        EtaDropdownPreference({controlId:'model-override-protocol',title:$r('app.string.provider_i18n_model_protocol_title'),items:this.choicesUi(),
          selectedIndex:this.api?this.choices.indexOf(this.api)+1:0,onSelectedIndexChange:(index:number)=>{
            this.api=index>0?this.choices[index-1]:undefined;if(!this.api)this.overrideUrl='';
          }})
        if(this.api||this.overrideUrl){
          ProviderTextField({controlId:'provider-model-url',value:this.overrideUrl,label:$r('app.string.provider_i18n_model_base_url_override_label'),onChange:(v:string)=>{this.overrideUrl=v;}})
          if(!this.addressValid()){Text($r('app.string.pang_model_same_origin')).fontColor($r('app.color.miuix_error')).fontSize(F.Footnote1)}
        }
        if(this.endpoint()){
          Text('POST '+this.endpoint()).id('provider-model-endpoint').fontFamily('monospace').fontSize(F.Footnote2)
            .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding({left:S.Dp4})
        }else if(this.addressValid()){
          Text($r('app.string.provider_i18n_model_protocol_inherit_hint',this.protocolName)).id('provider-model-inherit').fontSize(F.Footnote2)
            .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding({left:S.Dp4})
        }
      }
      ProviderCustomBody({forModel:true,thinkingEnabled:this.nativeGemini||this.capabilities.enabled,value:this.customBody,change:(v:string)=>{this.customBody=v;}})
      Row({space:S.Dp8}){
        if(this.capabilities.overrideActive){EtaTextButton({text:$r('app.string.ui_restore_automatic_8d4e1e'),onAction:()=>{this.capabilities=this.initialCapabilities(true);}})}
        if(this.model.id){EtaTextButton({text:$r('app.string.ui_delete_model_cf24da'),destructive:true,onAction:()=>this.deleteConfirmation()})}
      }.width('100%')
      if(this.error){Text(this.error).fontColor($r('app.color.miuix_error')).fontSize(F.Body2)}
    }.width('100%')}.id('provider-model-editor').height('calc(100% - 160vp)').constraintSize({minHeight:S.Dp48,maxHeight:P.ModelDialogHeight}).width('100%').scrollBar(BarState.Auto)
    MiuixDialogActions({confirmEnabled:this.modelValid()&&!!this.name.trim()&&!!this.modelIdText.trim()&&!contextWindowInputError(this.contextWindow)&&this.outputValid()&&this.addressValid()&&!customBodyError(this.customBody),onCancel:():void=>{this.controller?.close();},onConfirm:()=>{if(this.onSubmit(this.model.id,this.modelIdText,this.name,this.contextWindow,this.model.vision,updatedCapabilities(this.capabilities,this.model.metadata,this.nativeGemini?this.mode():false,this.modelIdText),this.requestEdit()))this.controller?.close();else this.error=this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.provider_save_failed').id)||this.modelIdText;}}).margin({top:S.Dp16})
  }}
  build(){EtaDialogContent({title:this.model.id?$r('app.string.page_edit_model_29e31e'):$r('app.string.page_add_model_532a64'),content:() => { this.body(); }}).margin(S.Dp24)}
}
@Component
export struct ProviderModelsTab {
  // LazyForEach observes replace(), but sibling empty and count rows need a
  // state dependency of their own when the search is cleared or cancelled.
  @State private visibleCount:number=0;
  @Prop @Watch('refresh') state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  private source:EtaListDataSource<ProviderModelUi>=new EtaListDataSource<ProviderModelUi>();private entriesKey:string='';private dialog?:CustomDialogController;
  aboutToAppear():void{this.refresh();}aboutToDisappear():void{this.dialog?.close();}
  private refresh():void{
    const models=this.controller?.editor.models()||[],key=JSON.stringify(models);
    if(key===this.entriesKey)return;
    this.entriesKey=key;
    this.visibleCount=models.length;
    this.source.replace(models);
  }
  private plural(resource:Resource,value:number):Resource{
    if(resource.id===$r('app.plural.provider_models_selected').id)return $r('app.plural.provider_models_selected',value,value);
    return $r('app.plural.provider_delete_models_action',value,value);
  }
  private edit(model:ProviderModelUi={id:'',modelId:'',displayName:'',sortOrder:0,enabled:true}):void{
    const d=this.state.editor.draft,providerId=d.id;
    this.dialog=new CustomDialogController({builder:ModelEditDialog({model,providerUrl:d.baseUrl,
      savedBody:d.modelBodies?.find(row=>row.id===model.id)?.json||'',allowProtocolOverride:supportsModelProtocolOverride(d),providerProtocol:d.protocol||'chat_completions',
      nativeGemini:d.protocol==='gemini'&&(!d.geminiGenerateContent||!!d.geminiVertex),vertex:!!d.geminiVertex,
      protocolName:d.protocol==='gemini'?'Gemini GenerateContent':d.protocol==='responses'?'OpenAI Responses':d.protocol==='anthropic'?'Anthropic Messages':'OpenAI Chat Completions',
      onDelete:()=>{
        if(providerId!==this.state.editor.draft.id||this.state.editor.busy)return;
        this.controller?.editor.removeModel(model.id);
        if(providerId)void this.controller?.editor.persistModels('deleted',model.displayName);
      },
      onSubmit:(old:string,id:string,name:string,context:string,vision:boolean|undefined,capabilities:ModelCapabilityEdit,request:ModelRequestEdit):boolean=>{
        if(providerId!==this.state.editor.draft.id||!this.controller?.editor.editModel(old,id,name,context,vision,capabilities,request))return false;
        if(providerId)void this.controller?.editor.persistModels('saved',name.trim()||id);
        return true;
      }}),customStyle:true});this.dialog.open();
  }
  private setCurrent(model:ProviderModelUi):void{
    const id=this.state.editor.draft.id;
    if(!model.enabled||this.state.editor.busy)return;
    const option=this.state.picker.providerGroups.find(group=>group.providerId===id)?.models.find(m=>m.modelId===model.id);
    if(option){
      void this.controller?.chooseSettingsModel(option).then((saved:boolean)=>{
        if(saved&&id===this.state.editor.draft.id)this.controller?.editor.text('model',model.id);
      });
    }else this.controller?.editor.text('model',model.id);
  }
  private allModelsSelected():boolean{const ids=this.controller?.editor.models().map(m=>m.id)||[];return !!ids.length&&ids.every(id=>this.state.editor.modelSelection.includes(id));}
  private remove():void{
    const id=this.state.editor.draft.id,count=this.state.editor.modelSelection.length;
    if(!count)return;
    this.getUIContext().showAlertDialog({title:$r('app.string.ui_delete_model_cf24da'),
      message:$r('app.plural.provider_selected_delete_summary',count,count),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.ui_delete_3755f5'),fontColor:$r('app.color.miuix_error'),action:()=>{
        if(id!==this.state.editor.draft.id||this.state.editor.busy)return;
        this.controller?.editor.deleteSelectedModels();
        if(id)void this.controller?.editor.persistModels().then((saved:boolean)=>{
          if(saved)this.getUIContext().getPromptAction().showToast({message:$r('app.plural.provider_models_deleted',count,count)});
        });
      }}});
  }
  private status():ResourceStr{
    const e=this.state.editor;
    if(e.modelNotice==='syncError')return $r('app.string.provider_sync_failed');
    if(e.modelNotice==='empty')return $r('app.string.page_the_remote_end_did_not_return_a_usable_conversation__781487');
    if(e.error)return providerStatusText(e.error);
    if(e.modelNotice==='added')return $r('app.plural.provider_models_added',Number(e.modelNoticeName),Number(e.modelNoticeName));
    if(e.modelNotice==='current')return $r('app.string.provider_models_up_to_date');
    if(e.modelNotice==='saved')return $r('app.string.provider_model_saved',e.modelNoticeName||'');
    if(e.modelNotice==='deleted')return $r('app.string.provider_model_deleted',e.modelNoticeName||'');
    return providerStatusText(e.message);
  }
  @Builder private actions(){Column(){
    EtaArrowPreference({title:this.state.editor.busy?$r('app.string.page_retrieving_a880c9'):$r('app.string.page_automatically_pull_from_remote_f883d0'),summary:$r('app.string.provider_models_endpoint_summary',this.state.editor.draft.baseUrl),isEnabled:!this.state.editor.busy&&implementedProtocol(this.state.editor.draft.protocol),onAction:()=>{void this.controller?.probeProvider(false);}})
    EtaArrowPreference({title:$r('app.string.ui_add_custom_model_a5ddc0'),summary:$r('app.string.ui_manually_fill_in_the_display_name_and_model_id_077a7b'),isEnabled:!this.state.editor.busy,onAction:()=>this.edit()})
  }}
  @Builder private row(model:ProviderModelUi){Column(){Row({space:S.Dp8}){
    Column(){Text(model.displayName).fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      Text(model.modelId).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      Row({space:S.Dp6}){Text(model.contextWindow?$r('app.string.provider_context_tag',compactModelTokens(model.contextWindow)):$r('app.string.page_context_unknown_b6ae7b')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary'));if(supportsModelReasoning(model.metadata)){Text($r('app.string.page_support_thinking_5b9e4c')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary'))}}.margin({top:S.Dp6})
      if(this.state.editor.draft.model===model.id){Text($r('app.string.ui_current_25e74d')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_primary')).margin({top:S.Dp6})}
    }.layoutWeight(1).alignItems(HorizontalAlign.Start)
    if(this.state.editor.selectionMode){Checkbox().select(this.state.editor.modelSelection.includes(model.id)).onChange(()=>this.controller?.editor.toggleModelSelection(model.id))}
    else{
      Button({type:ButtonType.Normal}){Image($r('app.media.ic_rounded_tune')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface_variant_actions'))}.width(S.Dp44).height(S.Dp44).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.ui_edit_model_parameters_ba4864')).onClick(()=>this.edit(model))
      Button({type:ButtonType.Normal}){Image(this.state.editor.draft.model===model.id?$r('app.media.ic_rounded_check'):$r('app.media.ic_rounded_radio_button_unchecked')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_primary'))}.width(S.Dp44).height(S.Dp44).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.page_set_as_current_model_183d7d')).onClick(()=>this.setCurrent(model))
    }
  }.padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp12}).width('100%').enabled(!this.state.editor.busy).onClick(()=>{if(this.state.editor.selectionMode)this.controller?.editor.toggleModelSelection(model.id);else this.setCurrent(model);}).gesture(LongPressGesture().onAction(()=>{EtaHaptics.perform(EtaHaptic.LongPress);this.controller?.editor.beginModelSelection(model.id);}));EtaPreferenceDivider({hasLeading:false})
  }.width('100%').backgroundColor($r('app.color.miuix_surface_container'))}
  build(){Column(){
    if(this.state.editor.selectionMode){Row(){
      EtaTextButton({text:$r('app.string.action_cancel'),onAction:()=>this.controller?.editor.endModelSelection()})
      Text(this.state.editor.modelSelection.length?this.plural($r('app.plural.provider_models_selected'),this.state.editor.modelSelection.length):$r('app.string.provider_delete_models_pick_hint')).layoutWeight(1).fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).textAlign(TextAlign.Center)
      EtaTextButton({text:this.allModelsSelected()?$r('app.string.page_select_none_ba20eb'):$r('app.string.page_select_all_3e44b2'),onAction:()=>this.controller?.editor.toggleAllModels()})
    }.width('100%').padding({left:S.Dp24,right:S.Dp24})}
    List(){
      if(!this.state.editor.selectionMode){ListItem(){ProviderSection({title:$r('app.string.ui_model_management_183414'),content:() => { this.actions(); }})}}
      ListItem(){
        EtaSearchField({value:this.state.editor.modelQuery,label:$r('app.string.ui_search_model_df5586'),
          controlId:'provider-model-search',onValueChange:(v:string)=>this.controller?.editor.modelSearch(v)})
          .padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp8})
      }
      if(this.state.editor.modelNotice||this.state.editor.message||this.state.editor.error){ListItem(){Text(this.status()).fontSize(F.Body2).fontColor(this.state.editor.error?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary')).padding(S.Dp16)}}
      if(this.state.editor.modelNotice==='syncError'&&this.state.editor.error){
        ListItem(){Text(providerStatusText(this.state.editor.error)).fontSize(F.Footnote2).fontColor($r('app.color.miuix_error')).padding(S.Dp16)}
      }
      ListItem(){
        Text(this.state.editor.modelQuery.trim()?$r('app.string.provider_model_list_matches',this.visibleCount,this.state.editor.draft.models.length):
          $r('app.string.provider_model_list_count',this.state.editor.draft.models.length))
          .id('provider-model-count').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
          .padding({left:S.Dp24,right:S.Dp24,top:S.Dp8,bottom:S.Dp8})
      }
      if(this.visibleCount===0){
        ListItem(){
          Text(this.state.editor.draft.models.length?$r('app.string.page_no_matching_model_found_ae7e96'):
            $r('app.string.page_there_is_no_model_yet_please_pull_it_from_the_remote_ced865'))
            .id('provider-model-list-empty').fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .width('100%').textAlign(TextAlign.Center).padding(S.Dp24)
        }
      }
      LazyForEach(this.source,(model:ProviderModelUi)=>{ListItem(){this.row(model)}.padding({left:S.Dp16,right:S.Dp16})},(model:ProviderModelUi)=>renderKey(model.id,model))
    }.width('100%').layoutWeight(1).scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring)
    Text($r('app.string.eta_provider_draft_models')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding(S.Dp8)
    if(this.state.editor.selectionMode){EtaTextButton({text:this.plural($r('app.plural.provider_delete_models_action'),this.state.editor.modelSelection.length),destructive:true,isEnabled:this.state.editor.modelSelection.length>0&&!this.state.editor.busy,onAction:()=>this.remove()}).width('100%')}
    else{EtaTextButton({text:$r('app.string.page_save_configuration_817af1'),primary:true,isEnabled:!this.state.editor.busy,onAction:()=>{void this.controller?.saveProvider();}}).width('100%')}
  }.width('100%').height('100%')}
}

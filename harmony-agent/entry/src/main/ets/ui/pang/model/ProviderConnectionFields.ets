// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderConnectionFields.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { ProviderTextField } from '../../eta/pages/providers/ProviderComponents';
import { EtaDropdownPreference, EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { VERTEX_DEFAULT, supportsHostedSearch } from '../../../core/pang/model/providerDeployment';
import { modelAddressIssue } from '../../../core/modelForm';
import { ModelProtocol } from '../../../core/protocols';
import { providerWireOptions, ProviderWireOption, ProviderWireId } from '../../../core/pang/model/providerProtocolOptions';

@Component
export struct ProviderConnectionFields {
  private typedKey:TypedText=new TypedText();
  private typedUrl:TypedText=new TypedText();
  private typedProject:TypedText=new TypedText();
  private typedLocation:TypedText=new TypedText();
  private typedName:TypedText=new TypedText();
  @State private reveal:boolean=false;
  private keyOwner:string='';
  @Prop @Watch('syncKeyOwner') state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  aboutToAppear():void{this.syncKeyOwner();}
  aboutToDisappear():void{this.reveal=false;}
  private syncKeyOwner():void{
    const draft=this.state.editor.draft;
    const owner=draft.id+'|'+draft.baseUrl;
    if(this.keyOwner!==owner){
      this.keyOwner=owner;this.typedKey=new TypedText();this.reveal=false;
    }
    if(this.state.editor.busy)this.reveal=false;
  }
  private options():ProviderWireOption[]{
    return providerWireOptions(this.state.editor.draft.isBuiltIn===true,this.state.editor.draft.protocol||'chat_completions');
  }
  private items():EtaDropdownItem[]{return this.options().map(option=>new EtaDropdownItem(option.id,option.name));}
  private selectedWire():ProviderWireId{
    const draft=this.state.editor.draft;
    if(draft.protocol==='gemini'){
      if(draft.geminiVertex)return 'gemini_vertex_ai';
      if(draft.geminiGenerateContent)return 'gemini_generate_content';
    }
    return draft.protocol||'chat_completions';
  }
  private addressIssue():Resource|null{
    const issue=modelAddressIssue(this.state.editor.draft);
    if(!issue)return null;
    return issue==='vertex'?$r('app.string.provider_i18n_vertex_config_invalid'):
      $r('app.string.page_base_url_must_be_a_valid_http_s_address_0e7d58');
  }
  private summary():Resource{
    if(this.selectedWire()==='gemini_vertex_ai')return $r('app.string.provider_i18n_protocol_vertex_summary');
    if(this.selectedWire()==='gemini_generate_content')return $r('app.string.provider_i18n_protocol_gemini_generate_summary');
    switch(this.state.editor.draft.protocol){
      case 'responses':return $r('app.string.provider_i18n_protocol_responses_summary');
      case 'anthropic':return $r('app.string.provider_i18n_protocol_messages_summary');
      case 'gemini':return $r('app.string.provider_i18n_protocol_gemini_summary');
      default:return $r('app.string.provider_i18n_protocol_chat_summary');
    }
  }
  private choose(index:number):void{
    const option=this.options()[index];
    if(!option||this.state.editor.busy||!this.controller||option.id===this.selectedWire())return;
    // Existing secure editor owns the draft. This changes no endpoint, never reads
    // the secure store here and does not start a request or implicitly save.
    if(option.id==='gemini_generate_content')this.controller.editor.protocol('gemini','generate');
    else if(option.id==='gemini_vertex_ai')this.controller.editor.protocol('gemini','vertex');
    else this.controller.editor.protocol(option.id);
    if(option.id==='anthropic'&&!this.state.editor.draft.anthropicVersion)this.controller.editor.text('anthropicVersion','2023-06-01');
  }
  @Builder private name(){
    Row({space:S.Dp12}){
      Text($r('app.string.ui_name_1be7ae')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
      TextInput({text:this.typedName.show(this.state.editor.draft.name),placeholder:$r('app.string.form_required')})
        .placeholderColor($r('app.color.pang_text_tertiary')).caretColor($r('app.color.pang_text_primary'))
        .fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
        .backgroundColor($r('app.color.eta_transparent')).enabled(!this.state.editor.busy)
        .id('provider-name').onChange((v:string)=>this.controller?.editor.text('name',this.typedName.typed(v)))
    }.padding({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8})
  }
  private currentProtocol():ModelProtocol{return this.state.editor.draft.protocol||'chat_completions';}
  build(){
    Column(){
      this.name()
      if(this.options().length>1){
        EtaPreferenceDivider({hasLeading:false})
        EtaDropdownPreference({controlId:'provider-protocol',title:$r('app.string.provider_i18n_api_protocol'),summary:this.summary(),
          isEnabled:!this.state.editor.busy,items:this.items(),selectedIndex:this.options().findIndex(option=>option.id===this.selectedWire()),
          onSelectedIndexChange:(index:number)=>this.choose(index)})
      }
      Column({space:S.Dp12}){
        Text($r('app.string.eta_provider_base_url')).width('100%').fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_on_surface_variant_summary'))
        TextInput({text:this.typedUrl.show(this.state.editor.draft.baseUrl),placeholder:'https://'}).fontSize(F.Body1)
          .placeholderColor($r('app.color.pang_text_tertiary')).caretColor($r('app.color.pang_text_primary'))
          .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.eta_transparent'))
          .enabled(!this.state.editor.busy).id('provider-base-url').onChange((v:string)=>this.controller?.editor.text('baseUrl',this.typedUrl.typed(v)))
        if(this.addressIssue()){
          Text(this.addressIssue()!).id('provider-address-error').fontSize(F.Footnote1)
            .fontColor($r('app.color.miuix_error')).width('100%')
        }
        if(!this.state.editor.draft.baseUrl.trim()){
          Text($r('app.string.provider_i18n_base_url_example',this.state.editor.draft.geminiVertex?VERTEX_DEFAULT:this.currentProtocol()==='gemini'?'https://generativelanguage.googleapis.com/v1beta':'https://api.example.com/v1'))
            .width('100%').fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        }
        Divider().color($r('app.color.eta_preference_divider'))
        Row({space:S.Dp12}){
          Text($r('app.string.eta_provider_api_key')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
            .id(this.state.editor.draft.apiKey?'provider-key-present':'provider-key-empty')
          TextInput({text:this.typedKey.show(this.state.editor.draft.apiKey)}).type(InputType.Password).showPasswordIcon(false)
            .enableAutoFill(false).showPassword(this.reveal)
            .caretColor($r('app.color.pang_text_primary'))
            .fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
            .backgroundColor($r('app.color.eta_transparent')).enabled(!this.state.editor.busy)
            .id('provider-api-key').onChange((v:string)=>this.controller?.editor.text('apiKey',this.typedKey.typed(v)))
          Button({type:ButtonType.Normal}){
            Image(this.reveal?$r('app.media.ic_rounded_visibility'):$r('app.media.ic_rounded_visibility_off'))
              .width(S.Dp22).height(S.Dp22).fillColor($r('app.color.pang_text_secondary'))
          }.width(S.Dp40).height(S.Dp40).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
            .id('provider-key-visibility').enabled(!this.state.editor.busy)
            .accessibilityText(this.reveal?$r('app.string.page_hide_bb0e7e'):$r('app.string.page_show_71b677'))
            .onClick(()=>{this.reveal=!this.reveal;})
        }
        if(this.state.editor.draft.geminiVertex){
          Divider().color($r('app.color.eta_preference_divider'))
          Text($r('app.string.provider_vertex_project_label')).width('100%').fontSize(F.Footnote1)
            .fontColor($r('app.color.miuix_on_surface_variant_summary'))
          TextInput({text:this.typedProject.show(this.state.editor.draft.vertexProject||'')})
            .id('provider-vertex-project').fontSize(F.Body1).enabled(!this.state.editor.busy)
            .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.eta_transparent'))
            .onChange((value:string)=>this.controller?.editor.text('vertexProject',this.typedProject.typed(value)))
          Divider().color($r('app.color.eta_preference_divider'))
          Text('Location').width('100%').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
          TextInput({text:this.typedLocation.show(this.state.editor.draft.vertexLocation||''),placeholder:'global'})
            .id('provider-vertex-location').fontSize(F.Body1).enabled(!this.state.editor.busy)
            .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.eta_transparent'))
            .onChange((value:string)=>this.controller?.editor.text('vertexLocation',this.typedLocation.typed(value)))
        }
        if(this.currentProtocol()==='anthropic'){
          ProviderTextField({value:this.state.editor.draft.anthropicVersion||'',label:$r('app.string.eta_anthropic_version'),
            isEnabled:!this.state.editor.busy,onChange:(v:string)=>this.controller?.editor.text('anthropicVersion',v)})
        }
      }.padding(S.Dp16)
      EtaPreferenceDivider({hasLeading:false})
      if(supportsHostedSearch(this.state.editor.draft)){
        EtaSwitchPreference({controlId:this.state.editor.draft.hostedWebSearchEnabled?'provider-hosted-search-on':'provider-hosted-search-off',title:this.currentProtocol()==='gemini'?'Google Search':
            $r('app.string.ui_server_side_web_search_ddb8e0'),summary:this.currentProtocol()==='gemini'?'':
            $r('app.string.ui_allows_the_model_to_call_web_searches_provided_by_th_2f752f'),
          checked:this.state.editor.draft.hostedWebSearchEnabled===true,isEnabled:!this.state.editor.busy,
          onCheckedChange:(value:boolean)=>this.controller?.editor.flag('hostedWebSearchEnabled',value)})
        EtaPreferenceDivider({hasLeading:false})
      }
      EtaSwitchPreference({title:$r('app.string.eta_provider_http'),checked:this.state.editor.draft.allowInsecureHttp,
        isEnabled:!this.state.editor.busy,onCheckedChange:(v:boolean)=>this.controller?.editor.flag('allowInsecureHttp',v)})
      EtaPreferenceDivider({hasLeading:false})
      EtaSwitchPreference({controlId:this.state.editor.draft.rememberKey?'provider-key-secure':'provider-key-session',
        title:$r('app.string.eta_provider_secure_key'),summary:$r('app.string.eta_provider_secure_key_summary'),
        checked:this.state.editor.draft.rememberKey,isEnabled:!this.state.editor.busy,
        onCheckedChange:(v:boolean)=>this.controller?.editor.flag('rememberKey',v)})
    }
  }
}

// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderConnectionFields.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { providerTextFp, providerCaptionInset } from '../../../core/pang/model/providerSizing';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { previewInferenceUrl } from '../../../core/pang/model/endpointPreview';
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
  private fieldSize(base:number=F.Body1):number{
    const ui=this.getUIContext();
    return providerTextFp(base,base===F.Footnote1?25:27,ui.px2vp(ui.fp2px(base))/base);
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
  private stacked():boolean{
    const ui=this.getUIContext();
    return ui.fp2px(F.Body1)>ui.vp2px(F.Body1)*1.3;
  }
  private protocolSize(base:number,doubled:number):number{
    const ui=this.getUIContext();
    return providerTextFp(base,doubled,ui.px2vp(ui.fp2px(base))/base);
  }
  private hintSpacing():number{
    const ui=this.getUIContext();
    return providerCaptionInset(ui.px2vp(ui.fp2px(T.Footnote))/T.Footnote)*5/8;
  }
  private selectedProtocolLabel():string{
    const wire=this.selectedWire();
    return this.options().find(option=>option.id===wire)?.name||'';
  }
  // EtaDropdownPreference.kt puts the arrow on the heading row. The value
  // and the protocol hint each get the entire width, even on a folded screen.
  @Builder private stackedProtocol(){
    Column({space:S.Dp2}){
      Row({space:S.Dp8}){
        Text($r('app.string.provider_i18n_api_protocol')).fontSize(this.protocolSize(T.RowTitle,29))
          .lineHeight(this.protocolSize(T.RowTitleLineHeight,42)+'fp').layoutWeight(1).fontColor($r('app.color.pang_text_primary'))
        Image($r('app.media.ic_miuix_basic_arrow_up_down')).syncLoad(true).width(S.Dp10).height(S.Dp16)
          .fillColor($r('app.color.miuix_on_surface_variant_actions')).accessibilityLevel('no')
      }.width('100%')
      Text(this.selectedProtocolLabel()).id('provider-protocol-value').width('100%')
        .fontSize(this.protocolSize(T.Subhead,26.25)).lineHeight(this.protocolSize(T.SubheadLineHeight,32)+'fp')
        .fontColor($r('app.color.miuix_on_surface_variant_actions'))
      Text(this.summary()).id('provider-protocol-summary').width('100%').margin({top:this.hintSpacing()})
        .fontSize(this.protocolSize(T.Footnote,24.5)).lineHeight(this.protocolSize(T.FootnoteLineHeight,32)+'fp')
        .fontColor($r('app.color.miuix_on_surface_variant_summary'))
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  @Builder private clear(field:string){
    Button({type:ButtonType.Normal}){
      Image($r('app.media.ic_rounded_close')).syncLoad(field==='name').width(S.Dp20).height(S.Dp20)
        .fillColor($r('app.color.pang_text_secondary'))
    }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .id('provider-clear-'+field).accessibilityText($r('app.string.tool_clear_text')).enabled(!this.state.editor.busy)
      .onClick(()=>{
        if(field==='name')this.controller?.editor.text('name',this.typedName.typed(''));
        else if(field==='url')this.controller?.editor.text('baseUrl',this.typedUrl.typed(''));
        else if(field==='project')this.controller?.editor.text('vertexProject',this.typedProject.typed(''));
        else if(field==='location')this.controller?.editor.text('vertexLocation',this.typedLocation.typed(''));
      })
  }
  @Builder private name(){
    Column(){
      if(this.stacked()){
        Text($r('app.string.ui_name_1be7ae')).fontSize(this.fieldSize(F.Footnote1)).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      }
      Row({space:this.stacked()?S.Dp0:S.Dp8}){
        if(!this.stacked()){
          Text($r('app.string.ui_name_1be7ae')).layoutWeight(42).fontSize(this.fieldSize()).fontColor($r('app.color.miuix_on_surface'))
        }
        TextInput({text:this.typedName.show(this.state.editor.draft.name),placeholder:$r('app.string.form_required')})
          .padding(S.Dp0).placeholderColor($r('app.color.pang_text_tertiary')).caretColor($r('app.color.pang_text_primary'))
          .fontSize(this.fieldSize()).fontColor($r('app.color.miuix_on_surface')).layoutWeight(58).constraintSize({minHeight:S.Dp48})
          .backgroundColor($r('app.color.eta_transparent')).enabled(!this.state.editor.busy)
          .id('provider-name').onChange((v:string)=>this.controller?.editor.text('name',this.typedName.typed(v)))
        if(this.state.editor.draft.name&&!this.state.editor.busy){this.clear('name')}
      }.constraintSize({minHeight:this.stacked()?S.Dp44:S.Dp48}).width('100%')
    }.padding({left:S.Dp16,right:S.Dp16,top:this.stacked()?S.Dp8:S.Dp2,bottom:this.stacked()?S.Dp8:S.Dp2})
  }
  private currentProtocol():ModelProtocol{return this.state.editor.draft.protocol||'chat_completions';}
  build(){
    Column(){
      this.name()
      if(this.options().length>1){
        EtaPreferenceDivider({hasLeading:false})
        EtaDropdownPreference({controlId:'provider-protocol',hasCustomTitle:this.stacked(),titleAction:()=>{this.stackedProtocol();},
          title:$r('app.string.provider_i18n_api_protocol'),summary:this.summary(),
          isEnabled:!this.state.editor.busy,items:this.items(),selectedIndex:this.options().findIndex(option=>option.id===this.selectedWire()),
          onSelectedIndexChange:(index:number)=>this.choose(index)})
      }
      Column(){
        Text($r('app.string.eta_provider_base_url')).width('100%').fontSize(this.fieldSize(F.Footnote1))
          .fontColor($r('app.color.miuix_on_surface_variant_summary'))
        Row(){
          TextArea({text:this.typedUrl.show(this.state.editor.draft.baseUrl),placeholder:'https://'}).fontSize(this.fieldSize())
            .padding(S.Dp0).placeholderColor($r('app.color.pang_text_tertiary')).caretColor($r('app.color.pang_text_primary'))
            .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.eta_transparent'))
            .enabled(!this.state.editor.busy).id('provider-base-url').layoutWeight(1)
            .inputFilter('[^\r\n]*').onChange((v:string)=>this.controller?.editor.text('baseUrl',this.typedUrl.typed(v.replace(/[\r\n]/g,''))))
          if(this.state.editor.draft.baseUrl&&!this.state.editor.busy){this.clear('url')}
        }.width('100%').constraintSize({minHeight:S.Dp48}).margin({bottom:S.Dp6})
        if(previewInferenceUrl(this.state.editor.draft)){
          Text('POST '+previewInferenceUrl(this.state.editor.draft)).id('provider-inference-url').fontSize(F.Footnote2)
            .fontFamily('monospace').wordBreak(WordBreak.BREAK_ALL).width('100%').fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .margin({bottom:S.Dp8})
        }
        if(this.addressIssue()){
          Text(this.addressIssue()!).id('provider-address-error').fontSize(this.fieldSize(F.Footnote1))
            .fontColor($r('app.color.miuix_error')).width('100%')
        }
        if(!this.state.editor.draft.baseUrl.trim()){
          Text($r('app.string.provider_i18n_base_url_example',this.state.editor.draft.geminiVertex?VERTEX_DEFAULT:this.currentProtocol()==='gemini'?'https://generativelanguage.googleapis.com/v1beta':'https://api.example.com/v1'))
            .width('100%').fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({bottom:S.Dp8})
        }
        Divider().color($r('app.color.eta_preference_divider'))
        if(this.stacked()){
          Text($r('app.string.eta_provider_api_key')).width('100%').fontSize(this.fieldSize(F.Footnote1)).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .id(this.state.editor.draft.apiKey?'provider-key-present':'provider-key-empty').margin({top:S.Dp6})
        }
        Row({space:this.stacked()?S.Dp0:S.Dp8}){
          if(!this.stacked()){
            Text($r('app.string.eta_provider_api_key')).layoutWeight(42).fontSize(this.fieldSize()).fontColor($r('app.color.miuix_on_surface'))
            .id(this.state.editor.draft.apiKey?'provider-key-present':'provider-key-empty')
          }
          TextInput({text:this.typedKey.show(this.state.editor.draft.apiKey)}).type(InputType.Password).showPasswordIcon(false)
            .enableAutoFill(false).showPassword(this.reveal).padding(S.Dp0)
            .caretColor($r('app.color.pang_text_primary'))
            .fontSize(this.fieldSize()).fontColor($r('app.color.miuix_on_surface')).layoutWeight(58).constraintSize({minHeight:S.Dp48})
            .backgroundColor($r('app.color.eta_transparent')).enabled(!this.state.editor.busy)
            .id('provider-api-key').onChange((v:string)=>this.controller?.editor.text('apiKey',this.typedKey.typed(v)))
          Button({type:ButtonType.Normal}){
            Image(this.reveal?$r('app.media.ic_rounded_visibility'):$r('app.media.ic_rounded_visibility_off'))
              .width(S.Dp22).height(S.Dp22).fillColor($r('app.color.pang_text_secondary'))
          }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
            .id('provider-key-visibility').enabled(!this.state.editor.busy)
            .accessibilityText(this.reveal?$r('app.string.page_hide_bb0e7e'):$r('app.string.page_show_71b677'))
            .onClick(()=>{this.reveal=!this.reveal;})
        }.width('100%').constraintSize({minHeight:S.Dp48}).margin({bottom:this.stacked()?S.Dp6:S.Dp0})
        if(this.state.editor.draft.geminiVertex){
          Divider().color($r('app.color.eta_preference_divider'))
          if(this.stacked()){
            Text($r('app.string.provider_vertex_project_label')).width('100%').fontSize(this.fieldSize(F.Footnote1)).margin({top:S.Dp6})
              .fontColor($r('app.color.miuix_on_surface_variant_summary'))
          }
          Row({space:this.stacked()?S.Dp0:S.Dp8}){
            if(!this.stacked()){
              Text($r('app.string.provider_vertex_project_label')).layoutWeight(42).fontSize(this.fieldSize()).fontColor($r('app.color.miuix_on_surface'))
            }
            TextInput({text:this.typedProject.show(this.state.editor.draft.vertexProject||'')})
              .layoutWeight(this.stacked()?1:58).constraintSize({minHeight:S.Dp48}).padding(S.Dp0).id('provider-vertex-project').fontSize(this.fieldSize()).enabled(!this.state.editor.busy)
              .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.eta_transparent'))
              .onChange((value:string)=>this.controller?.editor.text('vertexProject',this.typedProject.typed(value)))
            if(this.state.editor.draft.vertexProject&&!this.state.editor.busy){this.clear('project')}
          }.width('100%').constraintSize({minHeight:S.Dp48}).margin({bottom:this.stacked()?S.Dp6:S.Dp0})
          Divider().color($r('app.color.eta_preference_divider'))
          if(this.stacked()){
            Text('Location').width('100%').fontSize(this.fieldSize(F.Footnote1)).margin({top:S.Dp6})
              .fontColor($r('app.color.miuix_on_surface_variant_summary'))
          }
          Row({space:this.stacked()?S.Dp0:S.Dp8}){
            if(!this.stacked()){
              Text('Location').layoutWeight(42).fontSize(this.fieldSize()).fontColor($r('app.color.miuix_on_surface'))
            }
            TextInput({text:this.typedLocation.show(this.state.editor.draft.vertexLocation||''),placeholder:'global'})
              .layoutWeight(this.stacked()?1:58).constraintSize({minHeight:S.Dp48}).padding(S.Dp0).id('provider-vertex-location').fontSize(this.fieldSize()).enabled(!this.state.editor.busy)
              .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.eta_transparent'))
              .onChange((value:string)=>this.controller?.editor.text('vertexLocation',this.typedLocation.typed(value)))
            if(this.state.editor.draft.vertexLocation&&!this.state.editor.busy){this.clear('location')}
          }.width('100%').constraintSize({minHeight:S.Dp48}).margin({bottom:this.stacked()?S.Dp6:S.Dp0})
        }
        if(this.currentProtocol()==='anthropic'){
          ProviderTextField({value:this.state.editor.draft.anthropicVersion||'',label:$r('app.string.eta_anthropic_version'),
            isEnabled:!this.state.editor.busy,onChange:(v:string)=>this.controller?.editor.text('anthropicVersion',v)})
        }
      }.padding({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp2})
      EtaPreferenceDivider({hasLeading:false})
      if(supportsHostedSearch(this.state.editor.draft)){
        EtaSwitchPreference({controlId:this.state.editor.draft.hostedWebSearchEnabled?'provider-hosted-search-on':'provider-hosted-search-off',title:this.currentProtocol()==='gemini'?'Google Search':
            $r('app.string.ui_server_side_web_search_ddb8e0'),summary:this.currentProtocol()==='gemini'?'':
            $r('app.string.ui_allows_the_model_to_call_web_searches_provided_by_th_2f752f'),
          checked:this.state.editor.draft.hostedWebSearchEnabled===true,isEnabled:!this.state.editor.busy,
          onCheckedChange:(value:boolean)=>this.controller?.editor.flag('hostedWebSearchEnabled',value)})
        EtaPreferenceDivider({hasLeading:false})
      }
      EtaSwitchPreference({controlId:this.state.editor.draft.rememberKey?'provider-key-secure':'provider-key-session',
        title:$r('app.string.eta_provider_secure_key'),summary:$r('app.string.eta_provider_secure_key_summary'),
        checked:this.state.editor.draft.rememberKey,isEnabled:!this.state.editor.busy,
        onCheckedChange:(v:boolean)=>this.controller?.editor.flag('rememberKey',v)})
    }
  }
}

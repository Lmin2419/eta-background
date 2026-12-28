// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderConnectionFields.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { ProviderTextField } from '../../eta/pages/providers/ProviderComponents';
import { EtaDropdownPreference, EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { ModelProtocol } from '../../../core/protocols';
import { availableProviderProtocols, ProviderProtocolOption } from '../../../core/pang/model/providerProtocolOptions';

@Component
export struct ProviderConnectionFields {
  private typedKey:TypedText=new TypedText();
  private typedUrl:TypedText=new TypedText();
  private typedName:TypedText=new TypedText();
  @Prop state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  private options():ProviderProtocolOption[]{
    return availableProviderProtocols(this.state.editor.draft.isBuiltIn===true,this.state.editor.draft.protocol||'chat_completions');
  }
  private items():EtaDropdownItem[]{return this.options().map(option=>new EtaDropdownItem(option.id,option.name));}
  private summary():Resource{
    switch(this.state.editor.draft.protocol){
      case 'responses':return $r('app.string.provider_i18n_protocol_responses_summary');
      case 'anthropic':return $r('app.string.provider_i18n_protocol_messages_summary');
      case 'gemini':return $r('app.string.provider_i18n_protocol_gemini_summary');
      default:return $r('app.string.provider_i18n_protocol_chat_summary');
    }
  }
  private choose(index:number):void{
    const option=this.options()[index];
    if(!option||this.state.editor.busy||!this.controller||option.id===this.state.editor.draft.protocol)return;
    // Existing secure editor owns the draft. This changes no endpoint, never reads
    // the secure store here and does not start a request or implicitly save.
    this.controller.editor.protocol(option.id);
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
          isEnabled:!this.state.editor.busy,items:this.items(),selectedIndex:this.options().findIndex(option=>option.id===this.currentProtocol()),
          onSelectedIndexChange:(index:number)=>this.choose(index)})
      }
      Column({space:S.Dp12}){
        Text($r('app.string.eta_provider_base_url')).width('100%').fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_on_surface_variant_summary'))
        TextInput({text:this.typedUrl.show(this.state.editor.draft.baseUrl),placeholder:'https://'}).fontSize(F.Body1)
          .placeholderColor($r('app.color.pang_text_tertiary')).caretColor($r('app.color.pang_text_primary'))
          .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.eta_transparent'))
          .enabled(!this.state.editor.busy).id('provider-base-url').onChange((v:string)=>this.controller?.editor.text('baseUrl',this.typedUrl.typed(v)))
        if(!this.state.editor.draft.baseUrl.trim()){
          Text($r('app.string.provider_i18n_base_url_example',this.currentProtocol()==='gemini'?'https://generativelanguage.googleapis.com/v1beta':'https://api.example.com/v1'))
            .width('100%').fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        }
        Divider().color($r('app.color.eta_preference_divider'))
        Row({space:S.Dp12}){
          Text($r('app.string.eta_provider_api_key')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
            .id(this.state.editor.draft.apiKey?'provider-key-present':'provider-key-empty')
          TextInput({text:this.typedKey.show(this.state.editor.draft.apiKey)}).type(InputType.Password).showPasswordIcon(true)
            .caretColor($r('app.color.pang_text_primary'))
            .fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
            .backgroundColor($r('app.color.eta_transparent')).enabled(!this.state.editor.busy)
            .id('provider-api-key').onChange((v:string)=>this.controller?.editor.text('apiKey',this.typedKey.typed(v)))
        }
        if(this.currentProtocol()==='anthropic'){
          ProviderTextField({value:this.state.editor.draft.anthropicVersion||'',label:$r('app.string.eta_anthropic_version'),
            isEnabled:!this.state.editor.busy,onChange:(v:string)=>this.controller?.editor.text('anthropicVersion',v)})
        }
      }.padding(S.Dp16)
      EtaPreferenceDivider({hasLeading:false})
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

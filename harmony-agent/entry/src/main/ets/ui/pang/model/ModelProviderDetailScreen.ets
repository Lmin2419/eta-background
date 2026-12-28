import { customBodyError } from '../../../core/pang/model/customBody';
import { ProviderCustomBody } from './ProviderCustomBody';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ModelProviderDetailScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { ProviderSection } from '../../eta/pages/providers/ProviderComponents';
import { ProviderConnectionFields } from './ProviderConnectionFields';
import { ProviderHeadersEditor } from '../../eta/pages/providers/ProviderHeadersEditor';
import { ProviderModelsTab } from '../../eta/pages/providers/ProviderModelsTab';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { AdaptiveTopAppBar } from '../../eta/components/AdaptiveTopAppBar';
import { MiuixBackButton } from '../../eta/components/MiuixBackButton';
import { TopBarBackdrop } from '../../eta/components/TopBarBackdrop';
import { EtaPageDefaults as P } from '../../../core/eta/tokens';
import { PANG_BUILTIN_PROVIDERS } from '../../../core/eta/builtinProviders';
import { modelEndpoint } from '../../../core/model';
import { implementedProtocol } from '../../../core/eta/protocol/foundationProviderBridge';
@Component
export struct ModelProviderDetailScreen {
  private typedPrompt:TypedText=new TypedText();
  @Provide('etaPreferenceTheme') preferenceTheme:boolean=true;
  @Prop state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  @State private widthVp:number=S.Dp0;
  private canSave():boolean{
    if(this.state.editor.busy||!this.state.editor.draft.name.trim()||customBodyError(this.state.editor.draft.customBody||''))return false;
    try{modelEndpoint(this.state.editor.draft);return true;}catch(_){return false;}
  }
  private remove():void{const id=this.state.editor.draft.id;this.getUIContext().showAlertDialog({title:$r('app.string.ui_remove_provider_9f848f'),message:$r('app.string.provider_delete_summary',this.state.editor.draft.name),primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},secondaryButton:{value:$r('app.string.ui_delete_3755f5'),fontColor:$r('app.color.miuix_error'),action:()=>{if(id===this.state.editor.draft.id)void this.controller?.deleteProvider();}}});}
  private reset():void{
    const id=this.state.editor.draft.id;
    const persisted=this.state.providers.find(provider=>provider.id===id);
    const defaults=PANG_BUILTIN_PROVIDERS.find(provider=>provider.id===id);
    if(this.state.editor.busy||!persisted?.isBuiltIn||!defaults)return;
    const expectedAddress=persisted.baseUrl;
    const message=expectedAddress===defaults.baseUrl?$r('app.string.provider_reset_summary',persisted.name):
      $r('app.string.pang_model_reset_address_changed',persisted.name);
    this.getUIContext().showAlertDialog({title:$r('app.string.page_reset_built_in_configuration_35b6ec'),message,
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.page_reset_built_in_configuration_35b6ec'),fontColor:$r('app.color.miuix_error'),action:()=>{
        if(!this.state.editor.busy&&id===this.state.editor.draft.id&&
          this.state.providers.find(provider=>provider.id===id)?.baseUrl===expectedAddress)void this.controller?.editor.resetBuiltIn();
      }}});
  }
  @Builder private connection(){Column(){
    ProviderConnectionFields({state:this.state,controller:this.controller});EtaPreferenceDivider({hasLeading:false})
    EtaPreferenceRow({title:$r('app.string.ui_test_connection_10b7d8'),summary:this.state.editor.connection,isEnabled:!this.state.editor.busy&&implementedProtocol(this.state.editor.draft.protocol),onAction:()=>{void this.controller?.probeProvider(true);}})
  }}
  @Builder private preferences(){Column(){
    EtaSwitchPreference({title:$r('app.string.ui_enable_this_provider_683a76'),checked:this.state.editor.draft.isEnabled!==false,isEnabled:!this.state.editor.busy,onCheckedChange:(v:boolean)=>this.controller?.editor.flag('isEnabled',v)});EtaPreferenceDivider({hasLeading:false})
    Column(){
      TextArea({text:this.typedPrompt.show(this.state.editor.draft.systemPrompt||''),placeholder:$r('app.string.ui_system_prompt_word_193981')}).height(S.Dp120).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).enabled(!this.state.editor.busy).onChange((v:string)=>this.controller?.editor.text('systemPrompt',this.typedPrompt.typed(v)))
      Text($r('app.string.ui_leave_blank_to_use_the_default_mobile_agent_prompt_w_21e7c8')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({top:S.Dp8})
    }.padding(S.Dp16)
    EtaPreferenceDivider({hasLeading:false})
    EtaSwitchPreference({title:$r('app.string.eta_provider_stream'),checked:this.state.editor.draft.protocol!=='chat_completions'||this.state.editor.draft.streaming,isEnabled:!this.state.editor.busy&&this.state.editor.draft.protocol==='chat_completions',onCheckedChange:(v:boolean)=>this.controller?.editor.flag('streaming',v)})
  }}
  @Builder private status(){
    if(this.state.editor.error){Text(this.state.editor.error).fontSize(F.Footnote1).fontColor($r('app.color.miuix_error')).width('100%').padding(S.Dp16)}
    if(this.state.editor.message){Text(this.state.editor.message).fontSize(F.Footnote1).fontColor($r('app.color.eta_status_success')).width('100%').padding(S.Dp16)}
  }
  @Builder private config(){Column(){
    ProviderSection({title:$r('app.string.ui_connection_configuration_7d057b'),content:() => { this.connection(); }})
    ProviderHeadersEditor({state:this.state,controller:this.controller})
    ProviderCustomBody({value:this.state.editor.draft.customBody||'',isEnabled:!this.state.editor.busy,
      canRevert:this.controller?.editor.canRevertRequestBody()===true,revert:()=>this.controller?.editor.revertRequestBody(),
      change:(v:string)=>this.controller?.editor.text('customBody',v)}).padding({left:S.Dp20,right:S.Dp20,top:S.Dp8})
    ProviderSection({title:$r('app.string.ui_preferences_and_strategies_2abd3c'),content:() => { this.preferences(); }})
    if(this.state.editor.draft.id){EtaTextButton({controlId:'provider-save-existing',text:this.state.editor.busy?$r('app.string.page_saving_d70d42'):this.state.editor.draft.id?$r('app.string.page_save_configuration_817af1'):$r('app.string.page_create_fcbd09'),primary:true,isEnabled:!this.state.editor.busy&&!customBodyError(this.state.editor.draft.customBody||''),onAction:()=>{void this.controller?.saveProvider();}}).width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp12})}
    this.status()
    if(this.state.editor.draft.isBuiltIn){EtaTextButton({controlId:'provider-reset-built-in',text:$r('app.string.page_reset_built_in_configuration_35b6ec'),isEnabled:!this.state.editor.busy,onAction:()=>this.reset()}).width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp12})}
    else if(this.state.editor.draft.id){EtaTextButton({controlId:'provider-delete',text:$r('app.string.page_remove_provider_9f848f'),destructive:true,isEnabled:!this.state.editor.busy,onAction:()=>this.remove()}).width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp12})}
    Blank().height(S.Dp24)
  }.width('100%')}
  @Builder private tabs(){
    Row({space:S.Dp4}){
      Button({type:ButtonType.Capsule}){
        Text($r('app.string.page_configuration_d7d7ce')).fontSize(F.Body1)
          .fontColor(this.state.editor.tab==='config'?$r('app.color.miuix_on_surface'):$r('app.color.miuix_on_surface_variant_summary'))
      }.layoutWeight(1).backgroundColor(this.state.editor.tab==='config'?$r('app.color.miuix_surface'):$r('app.color.eta_transparent'))
        .height(S.Dp48).id('provider-config-tab').onClick(()=>this.controller?.editor.tab('config'))
      Button({type:ButtonType.Capsule}){
        Text($r('app.string.page_model_98fd0c')).fontSize(F.Body1)
          .fontColor(this.state.editor.tab==='models'?$r('app.color.miuix_on_surface'):$r('app.color.miuix_on_surface_variant_summary'))
      }.layoutWeight(1).backgroundColor(this.state.editor.tab==='models'?$r('app.color.miuix_surface'):$r('app.color.eta_transparent'))
        .height(S.Dp48).id('provider-models-tab').onClick(()=>this.controller?.editor.tab('models'))
    }.width('100%').borderRadius(S.Dp24).padding(S.Dp3).backgroundColor($r('app.color.miuix_secondary'))
  }
  @Builder private saveNew(){
    if(!this.state.editor.draft.id){
      EtaTextButton({controlId:'provider-save-new',text:this.state.editor.busy?$r('app.string.page_saving_d70d42'):$r('app.string.action_save'),
        primary:true,isEnabled:this.canSave(),onAction:()=>{void this.controller?.saveProvider();}})
    }
  }
  @Builder private body(){
    Column(){
      if(this.state.editor.draft.id){Column(){this.tabs()}.padding({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp12})}
      Column(){
        if(this.state.editor.tab==='models'&&this.state.editor.draft.id){
          ProviderModelsTab({state:this.state,controller:this.controller})
        }else{
          Scroll(){this.config()}.height('100%').width('100%').scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring)
        }
      }.width('100%').layoutWeight(1)
    }.width('100%').height('100%')
  }
  @Builder private backButton(){MiuixBackButton({onAction:()=>this.controller?.back()})}
  @Builder private bar(){
    AdaptiveTopAppBar({title:this.state.editor.draft.id?(this.state.editor.persistedName??$r('app.string.route_provider_details')):$r('app.string.page_create_new_provider_36cab9'),
      compact:true,wide:this.widthVp>=P.WideScreenMinWidth,
      navigationIcon:()=>{this.backButton();},
      actions:()=>{this.saveNew();}})
  }
  build(){
    Column(){
      TopBarBackdrop({pageKind:'grouped',isEnabled:this.state.appearance.blurEnabled,content:()=>{this.bar();}})
      Column(){this.body()}.width('100%').layoutWeight(1)
        .padding({left:Math.max(S.Dp0,(this.widthVp-P.MaxPageContentWidth)/2),right:Math.max(S.Dp0,(this.widthVp-P.MaxPageContentWidth)/2)})
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
      .onAreaChange((_old,area)=>{const width=Number(area.width);if(Number.isFinite(width)&&this.widthVp!==width)this.widthVp=width;})
  }
}

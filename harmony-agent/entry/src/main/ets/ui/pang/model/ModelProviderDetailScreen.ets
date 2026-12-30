import { providerTextFp, providerSideInset } from '../../../core/pang/model/providerSizing';
import { providerStatusText } from './ProviderStatus';
import { customBodyError } from '../../../core/pang/model/customBody';
import { ProviderCustomBody } from './ProviderCustomBody';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ModelProviderDetailScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { emptyProviderEditor, ProviderEditorState, ProviderConnectionInput } from '../../../core/foundation/providerEditor';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { ProviderSection } from '../../eta/pages/providers/ProviderComponents';
import { EtaDialogContent } from '../../eta/components/EtaDialogs';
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
@CustomDialog
struct RemoveProviderDialog {
  controller?:CustomDialogController;
  @Prop name:string='';
  onRemove:()=>void=()=>{};
  @Builder private actions(){
    Row({space:S.Dp8}){
      EtaTextButton({controlId:'provider-delete-cancel',fill:true,text:$r('app.string.action_cancel'),
        onAction:():void=>{this.controller?.close();}}).layoutWeight(1)
      EtaTextButton({controlId:'provider-delete-confirm',fill:true,destructive:true,text:$r('app.string.ui_delete_3755f5'),
        onAction:():void=>{this.controller?.close();this.onRemove();}}).layoutWeight(1)
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:$r('app.string.ui_remove_provider_9f848f'),
      summary:$r('app.string.provider_delete_summary',this.name),content:()=>{this.actions();}}).margin(S.Dp24)
  }
}

@Component
export struct ModelProviderDetailScreen {
  @State private confirmingRemoval:boolean=false;
  @State private actionUnavailable:boolean=false;
  private removeDialog:CustomDialogController|undefined=undefined;
  private typedPrompt:TypedText=new TypedText();
  @Provide('etaPreferenceTheme') preferenceTheme:boolean=true;
  @Provide('pangSettingsRows49') private useSettingsStyle:boolean=true;
  @State private tabDrag:string='';
  private tabWidth:number=0;
  private tabOwner:string='';
  private highlighted(tab:string):boolean{return (this.tabDrag||this.editor.tab)===tab;}
  private trackTab(event:GestureEvent):void{
    if(!this.tabOwner||this.tabOwner!==this.editor.draft.id||!this.tabWidth||!event.fingerList.length)return;
    const x=event.fingerList[0].localX;
    if(Number.isFinite(x))this.tabDrag=x<this.tabWidth/2?'config':'models';
  }
  private releaseTab(apply:boolean):void{
    const candidate=this.tabDrag,owner=this.tabOwner;
    this.tabDrag='';this.tabOwner='';
    if(apply&&candidate&&candidate!==this.editor.tab&&owner===this.editor.draft.id&&!this.editor.busy){
      this.controller?.editor.tab(candidate==='models'?'models':'config');
    }
  }
  @Prop @Watch('syncEditor') state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  @State private editor:ProviderEditorState=emptyProviderEditor();
  aboutToAppear():void{this.syncEditor();}
  private syncEditor():void{
    // A shell update can have been scheduled before the last keystroke.
    const next=this.controller?.editor.snapshot()??this.state.editor;
    if(this.editor.inputSession!==next.inputSession)this.actionUnavailable=false;
    this.editor=next;
  }
  private input(session:number,field:ProviderConnectionInput,value:string):void{
    const next=this.controller?.editor.connectionInput(session,field,value);
    if(next){this.actionUnavailable=false;this.editor=next;}
  }
  @State private widthVp:number=S.Dp0;
  private connectionResult():ResourceStr{
    const e=this.editor;
    if(e.checking)return $r('app.string.page_testing_f43705');
    if(e.vertexTestModel)return $r('app.string.provider_i18n_vertex_test_ok',e.vertexTestModel);
    if(e.testCount!==undefined)return $r('app.plural.provider_models_fetched',e.testCount,e.testCount);
    if(e.error)return providerStatusText(e.error);
    return e.connection;
  }
  private outcome():ResourceStr{
    if(this.actionUnavailable)return $r('app.string.model_provider_confirm_unavailable');
    const e=this.editor;
    if(e.resetting)return $r('app.string.page_resetting_616090');
    if(e.deleting)return $r('app.string.page_deleting_6f941d');
    if(e.error){
      if(e.outcome==='resetError')return $r('app.string.provider_reset_failed');
      if(e.outcome==='deleteError')return $r('app.string.provider_delete_failed');
      const message=providerStatusText(e.error);
      return typeof message==='string'?$r('app.string.provider_error',message):message;
    }
    if(e.message&&e.outcome==='created')return $r('app.string.page_created_62cfc5');
    if(e.message&&e.outcome==='disabled')return $r('app.string.page_saved_provider_not_enabled_7afa54');
    if(e.message&&e.outcome==='reset')return $r('app.string.page_reset_a0cc65');
    return providerStatusText(e.message||' ');
  }
  private async save():Promise<void>{
    const owner=this.controller;
    if(!owner||this.confirmingRemoval||!this.ownsForm(this.editor.inputSession))return;
    const source=owner.editor.state;
    this.actionUnavailable=false;
    await owner.saveProvider();
    const e=owner.editor.state;
    if(e===source&&!e.error&&(e.outcome==='created'||e.outcome==='saved')){
      // The new-provider page may already have been replaced by the detail
      // page. A failed toast must not turn a committed write into an error.
      try{
        this.getUIContext().getPromptAction().showToast({message:e.outcome==='created'?
          $r('app.string.capability_provider_created'):$r('app.string.capability_provider_saved')});
      }catch(_){owner.log('ui','provider.notice','unavailable');}
    }
  }
  private ownsForm(session:number|undefined):boolean{
    const current=this.controller?.editor.state;
    return !!session&&!!current&&!current.busy&&!this.editor.busy&&
      this.editor.inputSession===session&&current.inputSession===session;
  }
  private canSave():boolean{
    if(this.editor.busy||!this.editor.draft.name.trim()||customBodyError(this.editor.draft.customBody||''))return false;
    try{modelEndpoint(this.editor.draft);return true;}catch(_){return false;}
  }
  private remove():void{
    const id=this.editor.draft.id,session=this.editor.inputSession;
    if(!id||this.confirmingRemoval||!this.ownsForm(session)||this.editor.draft.isBuiltIn)return;
    this.actionUnavailable=false;
    try{
      this.removeDialog=new CustomDialogController({builder:RemoveProviderDialog({
        name:this.editor.draft.name,onRemove:()=>{
          if(this.ownsForm(session)&&!this.editor.draft.isBuiltIn&&id===this.editor.draft.id){
            void this.controller?.deleteProvider();
          }
        }}),customStyle:true,onDidDisappear:()=>{
          this.confirmingRemoval=false;
          this.removeDialog=undefined;
        }});
      this.confirmingRemoval=true;
      this.removeDialog.open();
    }catch(_){
      this.confirmingRemoval=false;this.removeDialog=undefined;this.actionUnavailable=true;
      this.controller?.log('ui','provider.removeDialog','unavailable');
    }
  }
  private reset():void{
    const id=this.editor.draft.id,session=this.editor.inputSession;
    const persisted=this.state.providers.find(provider=>provider.id===id);
    const defaults=PANG_BUILTIN_PROVIDERS.find(provider=>provider.id===id);
    if(!this.ownsForm(session)||!persisted?.isBuiltIn||!defaults)return;
    const expectedAddress=persisted.baseUrl;
    const message=expectedAddress===defaults.baseUrl?$r('app.string.provider_reset_summary',persisted.name):
      $r('app.string.pang_model_reset_address_changed',persisted.name);
    this.actionUnavailable=false;
    try{
      this.getUIContext().showAlertDialog({title:$r('app.string.page_reset_built_in_configuration_35b6ec'),message,
        primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
        secondaryButton:{value:$r('app.string.page_reset_3d8134'),fontColor:$r('app.color.miuix_error'),action:()=>{
          if(this.ownsForm(session)&&id===this.editor.draft.id&&
            this.state.providers.find(provider=>provider.id===id)?.baseUrl===expectedAddress)void this.controller?.editor.resetBuiltIn();
        }}});
    }catch(_){
      this.actionUnavailable=true;
      this.controller?.log('ui','provider.resetDialog','unavailable');
    }
  }
  @Builder private connection(){Column(){
    ProviderConnectionFields({draft:this.editor.draft,busy:this.editor.busy,controller:this.controller,
      inputSession:this.editor.inputSession||0,
      onInput:(session:number,field:ProviderConnectionInput,value:string)=>this.input(session,field,value)})
    EtaPreferenceDivider({hasLeading:false})
    EtaPreferenceRow({controlId:'provider-test-connection',title:$r('app.string.ui_test_connection_10b7d8'),summary:this.connectionResult(),isEnabled:!this.editor.busy&&implementedProtocol(this.editor.draft.protocol),onAction:()=>{void this.controller?.editor.testConnection();}})
  }}
  @Builder private preferences(){Column(){
    EtaSwitchPreference({title:$r('app.string.ui_enable_this_provider_683a76'),checked:this.editor.draft.isEnabled!==false,isEnabled:!this.editor.busy,onCheckedChange:(v:boolean)=>this.controller?.editor.flag('isEnabled',v)});EtaPreferenceDivider({hasLeading:false})
    Column(){
      TextArea({text:this.typedPrompt.show(this.editor.draft.systemPrompt||''),placeholder:$r('app.string.ui_system_prompt_word_193981')})
        .id('provider-system-prompt').accessibilityText($r('app.string.ui_system_prompt_word_193981'))
        .height(S.Dp120).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).enabled(!this.editor.busy).onChange((v:string)=>this.controller?.editor.text('systemPrompt',this.typedPrompt.typed(v)))
      Text($r('app.string.ui_leave_blank_to_use_the_default_mobile_agent_prompt_w_21e7c8')).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({top:S.Dp8})
    }.padding(S.Dp16)
    EtaPreferenceDivider({hasLeading:false})
      EtaSwitchPreference({title:$r('app.string.eta_provider_http'),checked:this.editor.draft.allowInsecureHttp,
        isEnabled:!this.editor.busy,onCheckedChange:(v:boolean)=>this.controller?.editor.flag('allowInsecureHttp',v)})
      EtaPreferenceDivider({hasLeading:false})
    EtaSwitchPreference({title:$r('app.string.eta_provider_stream'),checked:this.editor.draft.protocol!=='chat_completions'||this.editor.draft.streaming,isEnabled:!this.editor.busy&&this.editor.draft.protocol==='chat_completions',onCheckedChange:(v:boolean)=>this.controller?.editor.flag('streaming',v)})
  }}
  // Reserve the full localized vault status above Delete. Measuring resources
  // directly keeps the inactive messages out of the accessibility tree.
  private statusMinimumHeight():number{
    const width=Math.min(this.widthVp,P.MaxPageContentWidth)-4*S.Dp16;
    if(width<=0||!this.editor.draft.id)return S.Dp0;
    const ui=this.getUIContext();
    const messages:Resource[]=[$r('app.string.page_saved_provider_not_enabled_7afa54'),$r('app.string.pang_profile_saved'),$r('app.string.pang_profile_key_too_long'),
      $r('app.string.pang_profile_headers_too_long'),$r('app.string.pang_profile_key_write_failed'),
      $r('app.string.pang_profile_key_read_failed'),$r('app.string.pang_profile_key_cleanup_failed'),
      $r('app.string.model_provider_confirm_unavailable')];
    let height=0;
    for(const message of messages){
      const size=ui.getMeasureUtils().measureTextSize({textContent:message,
        fontSize:F.Footnote1+'fp',constraintWidth:width+'vp'});
      const measured=ui.px2vp(Number(size.height));
      if(Number.isFinite(measured))height=Math.max(height,measured);
    }
    return S.Dp8+Math.ceil(height);
  }
  @Builder private status(){
    Text(this.outcome()).id('provider-detail-status')
      .fontSize(F.Footnote1).fontColor(this.actionUnavailable||this.editor.error?$r('app.color.miuix_error'):$r('app.color.eta_status_success'))
      .textAlign(TextAlign.Center).width('100%').padding({top:S.Dp8,left:S.Dp16,right:S.Dp16})
      .constraintSize({minHeight:this.statusMinimumHeight()})
  }
  @Builder private savedActions(){
    Column(){
      EtaTextButton({controlId:'provider-save-existing',fill:true,
        text:this.editor.busy?$r('app.string.page_saving_d70d42'):$r('app.string.page_save_configuration_817af1'),
        primary:true,isEnabled:!this.confirmingRemoval&&!this.editor.busy&&!customBodyError(this.editor.draft.customBody||''),onAction:()=>{void this.save();}})
      this.status()
      Button({type:ButtonType.Normal}){
        Text(this.editor.draft.isBuiltIn?$r('app.string.page_reset_built_in_configuration_35b6ec'):$r('app.string.page_remove_provider_9f848f'))
          .fontSize(F.Headline1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_error'))
          .width('100%').textAlign(TextAlign.Center)
      }.id(this.editor.draft.isBuiltIn?'provider-reset-built-in':'provider-delete')
        .width('100%').constraintSize({minHeight:S.Dp48}).padding({top:S.Dp14,bottom:S.Dp14,left:S.Dp16,right:S.Dp16})
        .backgroundColor($r('app.color.miuix_surface')).borderRadius(S.Dp16)
        .accessibilityText(this.editor.draft.isBuiltIn?$r('app.string.page_reset_built_in_configuration_35b6ec'):$r('app.string.page_remove_provider_9f848f'))
        .enabled(!this.confirmingRemoval&&!this.editor.busy).margin({top:S.Dp12})
        .onClick(()=>{if(this.editor.draft.isBuiltIn)this.reset();else this.remove();})
    }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp12})
  }
  @Builder private config(){Column(){
    ProviderSection({formCaption:true,title:$r('app.string.ui_connection_configuration_7d057b'),content:() => { this.connection(); }})
    ProviderHeadersEditor({headers:this.editor.draft.headerDrafts||[],busy:this.editor.busy,
      expanded:this.editor.headersExpanded,controller:this.controller})
    ProviderSection({formCaption:true,title:$r('app.string.provider_i18n_custom_body'),content:()=>{
      this.requestBody()
    }})
    ProviderSection({formCaption:true,title:$r('app.string.ui_preferences_and_strategies_2abd3c'),content:() => { this.preferences(); }})
    if(this.editor.draft.id){this.savedActions()}else{this.status()}
    Blank().height(S.Dp24)
  }.width('100%')}
  @Builder private requestBody(){
    ProviderCustomBody({value:this.editor.draft.customBody||'',isEnabled:!this.editor.busy,
      canRevert:this.controller?.editor.canRevertRequestBody()===true,revert:()=>this.controller?.editor.revertRequestBody(),
      change:(v:string)=>this.controller?.editor.text('customBody',v) }).padding({left:S.Dp16,right:S.Dp16,top:10,bottom:10})
  }
  @Builder private tabs(){
    Row(){
      Button({type:ButtonType.Capsule}){
        Text($r('app.string.page_configuration_d7d7ce')).fontSize(this.providerText(S.Dp15)).lineHeight(S.Dp20).fontWeight(FontWeight.Medium)
          .fontColor(this.highlighted('config')?$r('app.color.miuix_on_surface'):$r('app.color.miuix_on_surface_variant_summary'))
      }.layoutWeight(1).backgroundColor(this.highlighted('config')?$r('app.color.pang_tools_segment_selection'):$r('app.color.eta_transparent'))
        .constraintSize({minHeight:S.Dp38}).padding({top:S.Dp5,bottom:S.Dp5}).id('provider-config-tab').onClick(()=>this.controller?.editor.tab('config'))
      Button({type:ButtonType.Capsule}){
        Text($r('app.string.page_model_98fd0c')).fontSize(this.providerText(S.Dp15)).lineHeight(S.Dp20).fontWeight(FontWeight.Medium)
          .fontColor(this.highlighted('models')?$r('app.color.miuix_on_surface'):$r('app.color.miuix_on_surface_variant_summary'))
      }.layoutWeight(1).backgroundColor(this.highlighted('models')?$r('app.color.pang_tools_segment_selection'):$r('app.color.eta_transparent'))
        .constraintSize({minHeight:S.Dp38}).padding({top:S.Dp5,bottom:S.Dp5}).id('provider-models-tab').onClick(()=>this.controller?.editor.tab('models'))
    }.width('100%').borderRadius(S.Dp28).padding(S.Dp3).backgroundColor($r('app.color.pang_control_fill'))
      .id('provider-tabs')
      .onAreaChange((_old:Area,area:Area)=>{this.tabWidth=Number(area.width);})
      .gesture(PanGesture({direction:PanDirection.Horizontal})
        .onActionStart((event:GestureEvent)=>{
          this.tabOwner=this.editor.busy?'':this.editor.draft.id;
          this.trackTab(event);
        })
        .onActionUpdate((event:GestureEvent)=>this.trackTab(event))
        .onActionEnd(()=>this.releaseTab(true))
        .onActionCancel(()=>this.releaseTab(false)))
  }
  @Builder private saveNew(){
    if(!this.editor.draft.id&&this.editor.outcome!=='missing'){
      EtaTextButton({controlId:'provider-save-new',text:this.editor.busy?$r('app.string.page_saving_d70d42'):$r('app.string.action_save'),
        primary:true,isEnabled:this.canSave(),onAction:()=>{void this.save();}})
    }
  }
  @Builder private body(){
    Column(){
      if(this.editor.draft.id){Column(){this.tabs()}.padding(S.Dp16)}
      Column(){
        if(this.editor.tab==='models'&&this.editor.draft.id){
          ProviderModelsTab({state:this.state,controller:this.controller})
        }else{
          Scroll(){this.config()}.height('100%').width('100%').scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring)
        }
      }.width('100%').layoutWeight(1)
    }.width('100%').height('100%')
  }
  @Builder private backButton(){MiuixBackButton({chevron:true,onAction:()=>this.controller?.back()})}
  // Android's compact 16sp heading scales nonlinearly to 27dp at 200%.
  private providerText(base:number):number{
    const ui=this.getUIContext();
    return providerTextFp(base,27,ui.px2vp(ui.fp2px(base))/base);
  }
  @Builder private bar(){
    AdaptiveTopAppBar({title:this.editor.draft.id?(this.editor.persistedName??$r('app.string.route_provider_details')):$r('app.string.route_new_provider'),
      compact:true,settingsInsets:true,toolbarTitleSize:this.providerText(F.Body1),wide:this.widthVp>=P.WideScreenMinWidth,
      navigationIcon:()=>{this.backButton();},
      actions:()=>{this.saveNew();}})
  }
  build(){
    Column(){
      TopBarBackdrop({pageKind:'grouped',isEnabled:this.state.appearance.blurEnabled,content:()=>{this.bar();}})
      Column(){
        if(this.editor.outcome==='missing'){
          Column({space:S.Dp16}){
            Text($r('app.string.ui_provider_does_not_exist_83cee6')).fontColor($r('app.color.pang_text_primary')).fontSize(F.Body1)
            EtaTextButton({text:$r('app.string.ui_return_11d024'),onAction:()=>{this.controller?.back();}})
          }.width('100%').height('100%').justifyContent(FlexAlign.Center)
        }else{this.body()}
      }.width('100%').layoutWeight(1)
        .padding({left:providerSideInset(this.widthVp),right:providerSideInset(this.widthVp)})
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
      .onAreaChange((_old,area)=>{const width=Number(area.width);if(Number.isFinite(width)&&this.widthVp!==width)this.widthVp=width;})
  }
}

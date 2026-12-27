// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ModelProviderListScreen.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../../core/foundation/controller';
import { resolveProviderSource } from '../../../../core/eta/providerSourceRegistry';
import { implementedProtocol } from '../../../../core/eta/protocol/foundationProviderBridge';
import { ModelProfile } from '../../../../core/profiles';
import { EtaComponentSizes as S, EtaProviderDefaults as P, MiuixFontSizes as F } from '../../../../core/eta/tokens';
import { ProviderSection, ProviderBrandIcon } from './ProviderComponents';
import { MiuixScaffoldPage } from '../../components/MiuixScaffoldPage';
import { EtaPreferenceRow, EtaArrowPreference } from '../../components/EtaPreferenceRow';
import { EtaPreferenceDivider, EtaPreferenceIcon } from '../../components/EtaPreferenceStyle';
import { EtaHaptics } from '../../../../platform/EtaHaptics';
import { EtaHaptic } from '../../../../core/eta/hapticFeedback';
import { renderKey } from '../../../../core/eta/renderKey';
import { providerCustomHost, providerVisibleRowKey, providerVisibleListKey } from '../../../../core/pang/model/providerListDisplay';
@Component
export struct ModelProviderListScreen {
  private typedSearch:TypedText=new TypedText();
  @Prop state:ShellState=emptyShellState();controller:FoundationController|undefined=undefined;
  @State private ordering:boolean=false;
  @State private orderSaving:boolean=false;
  @State private orderFailed:boolean=false;
  private orderLocked():boolean{
    return !this.state.ready||this.state.busy||this.orderSaving||!!this.state.providerSearch.trim()||
      !!this.state.search.trim()||this.state.chat.active||this.state.paneGroups.some(group=>group.items.some(item=>item.isActiveRun));
  }
  private canMove(id:string,direction:number):boolean{
    if(this.orderLocked()||this.state.providers.length<2)return false;
    const index=this.state.providers.findIndex(p=>p.id===id),next=index+direction;
    return index>=0&&(direction===1||direction===-1)&&next>=0&&next<this.state.providers.length;
  }
  private async moveProvider(id:string,direction:number):Promise<void>{
    if(!this.ordering||!this.canMove(id,direction)||!this.controller)return;
    // The list is unfiltered here; submit the full stable-ID permutation and
    // its exact old order. Do not mutate/render a speculative new list.
    const expected=this.state.providers.map(p=>p.id),index=expected.indexOf(id),target=index+direction;
    const next=expected.slice();next[index]=expected[target];next[target]=id;
    this.orderSaving=true;this.orderFailed=false;
    try{this.orderFailed=!(await this.controller.reorderProviders(next,expected));}
    catch(_){this.orderFailed=true;}
    finally{this.orderSaving=false;}
  }
  @Builder private orderButton(){
    Column(){
      Button({type:ButtonType.Normal}){
        Text(this.ordering?$r('app.string.action_done'):$r('app.string.pang_provider_order')).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_primary'))
      }.width('100%').constraintSize({minHeight:S.Dp44}).backgroundColor($r('app.color.eta_transparent'))
        .enabled(!this.orderSaving&&(this.ordering||(!this.orderLocked()&&this.state.providers.length>1)))
        .id('provider-order-toggle').onClick(()=>{
          this.ordering=!this.ordering;this.orderFailed=false;
        })
      if(this.ordering){
        Text(this.orderLocked()?$r('app.string.pang_provider_order_locked'):$r('app.string.pang_provider_order_hint'))
          .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp8})
      }
      if(this.orderFailed){
        Text($r('app.string.pang_provider_order_failed')).fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_error')).width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp8})
      }
    }.width('100%')
  }
  @Builder private orderMoveButton(id:string,name:string,direction:number){
    Button({type:ButtonType.Normal}){
      Image(direction<0?$r('app.media.ic_rounded_arrow_upward'):$r('app.media.ic_rounded_arrow_downward'))
        .width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface_variant_actions'))
    }.width(S.Dp44).height(S.Dp44).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .enabled(this.canMove(id,direction))
      .accessibilityText(direction<0?$r('app.string.pang_provider_order_up',name):$r('app.string.pang_provider_order_down',name))
      .onClick(()=>{void this.moveProvider(id,direction);})
  }
  @Builder private orderList(){Column(){
    ForEach(this.state.providers,(p:ModelProfile,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      Row({space:S.Dp4}){
        Text((index+1).toString()).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        Text(p.name).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
        this.orderMoveButton(p.id,p.name,-1)
        this.orderMoveButton(p.id,p.name,1)
      }.width('100%').padding({left:S.Dp16,right:S.Dp12,top:S.Dp8,bottom:S.Dp8})
        .id('provider-order-row-'+index)
    },(p:ModelProfile)=>renderKey(p.id,p.name+':'+JSON.stringify(this.state.providers.map(item=>item.id))+':'+this.orderLocked()))
  }.width('100%')}
  private configuredCount(value:number):Resource{return $r('app.string.pang_common_provider_configured_count',value);}
  private modelCount(value:number):Resource{return value===1?$r('app.string.pang_common_provider_model_count_one',value):$r('app.string.pang_common_provider_model_count_other',value);}
  private type(p:ModelProfile):Resource{return p.protocol==='anthropic'?$r('app.string.eta_provider_type_anthropic'):p.protocol==='gemini'?$r('app.string.eta_provider_type_gemini'):$r('app.string.eta_provider_type_openai');}
  private remove(p:ModelProfile):void{if(p.isBuiltIn)return;EtaHaptics.perform(EtaHaptic.LongPress);this.getUIContext().showAlertDialog({title:$r('app.string.ui_remove_provider_9f848f'),message:$r('app.string.provider_delete_summary',p.name),primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},secondaryButton:{value:$r('app.string.ui_delete_3755f5'),action:()=>{void this.controller?.removeProviderFromList(p.id);}}});}
  @Builder private logo(source:string){ProviderBrandIcon({source})}
  @Builder private catalogIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_storefront'),color:$r('app.color.eta_preference_blue')})}
  @Builder private create(){Column(){
    EtaArrowPreference({title:$r('app.string.eta_catalog_add'),summary:$r('app.string.eta_catalog_add_summary'),hasLeading:true,startAction:() => { this.catalogIcon(); },onAction:()=>this.controller?.openCommunity()});EtaPreferenceDivider()
    EtaArrowPreference({title:$r('app.string.ui_added_openai_compatible_6bd471'),summary:$r('app.string.ui_support_chatgpt_deepseek_kimi_glm_qwen_etc_b31d02'),hasLeading:true,startAction:()=>{this.logo('openai');},onAction:()=>{void this.controller?.openProvider();}});EtaPreferenceDivider()
    EtaArrowPreference({title:$r('app.string.ui_new_anthropic_db6098'),summary:$r('app.string.ui_support_anthropic_claude_official_or_compatible_api_de3f80'),hasLeading:true,startAction:()=>{this.logo('anthropic');},onAction:()=>{void this.controller?.openProvider('','anthropic');}});EtaPreferenceDivider()
    EtaArrowPreference({title:$r('app.string.eta_provider_gemini'),summary:$r('app.string.eta_provider_gemini_summary'),hasLeading:true,startAction:()=>{this.logo('gemini');},onAction:()=>{void this.controller?.openProvider('','gemini');}})
  }}
  @Builder private title(p:ModelProfile){Column(){
    Text(p.name).fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
    if(p.id===this.state.selectedProviderId||providerCustomHost(p)){
      Row({space:S.Dp4}){
        if(p.id===this.state.selectedProviderId){
          Text($r('app.string.pang_model_provider_default')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).flexShrink(0)
          if(providerCustomHost(p)){Text('·').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)}
        }
        if(providerCustomHost(p)){
          Text(providerCustomHost(p)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
        }
      }.width('100%').margin({top:S.Dp2})
    }
    Row({space:S.Dp4}){
      Text(this.type(p)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      Text('·').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)
      Text(this.modelCount(p.models?.length||0)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).flexShrink(0)
    }.width('100%').margin({top:S.Dp6})
    if(!implementedProtocol(p.protocol)){Text($r('app.string.eta_port_unavailable')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))}
    if(p.isEnabled===false){Text($r('app.string.ui_disabled_0fe5a9')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))}
  }.alignItems(HorizontalAlign.Start)}
  @Builder private selected(p:ModelProfile){Button({type:ButtonType.Normal}){
    Image(p.id===this.state.selectedProviderId?$r('app.media.pang_symbol_check_circle_filled'):$r('app.media.ic_rounded_radio_button_unchecked')).width(S.Dp22).height(S.Dp22).fillColor(p.id===this.state.selectedProviderId?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
  }.width(S.Dp44).height(S.Dp44).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).enabled(p.isEnabled!==false&&implementedProtocol(p.protocol)).accessibilityText(p.id===this.state.selectedProviderId?$r('app.string.provider_selected'):$r('app.string.provider_set_current')).onClick(()=>{void this.controller?.selectDefaultProvider(p.id);})}
  @Builder private list(providers:ModelProfile[]){Column(){
    if(!providers.length){Text(this.state.providerSearch?$r('app.string.provider_no_matches'):$r('app.string.provider_empty')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({top:S.Dp24,bottom:S.Dp24})}
    ForEach(providers,(p:ModelProfile,index:number)=>{if(index>0){EtaPreferenceDivider()}
      EtaPreferenceRow({controlId:'provider-common-row-'+p.id,hasLeading:true,hasCustomTitle:true,hasActions:true,startAction:()=>{this.logo(resolveProviderSource(p.id,p.baseUrl,p.protocol));},titleAction:()=>{this.title(p);},endActions:()=>{this.selected(p);},onAction:()=>{void this.controller?.openProvider(p.id);},onLongClick:()=>this.remove(p)}).opacity(p.isEnabled===false?P.DisabledAlpha:1)
    },(p:ModelProfile)=>providerVisibleRowKey(p,this.state.selectedProviderId))
  }}
  @Builder private content(){Column(){
    TextInput({text:this.typedSearch.show(this.state.providerSearch),placeholder:$r('app.string.ui_search_provider_74e049')}).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).margin({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp8}).onChange((value:string)=>this.controller?.searchProviders(this.typedSearch.typed(value)))
    if(!this.ordering){ProviderSection({title:$r('app.string.ui_add_new_provider_74df54'),content:() => { this.create(); }})}
    // Keep the mode branch in this observed owner, not inside a child @BuilderParam.
    // ArkUI otherwise retained the former normal row subtree after the ordering toggle changed.
    if(this.ordering&&!this.state.providerSearch.trim()){
      ProviderSection({title:this.configuredCount(this.state.providers.length),content:() => { this.orderButton(); this.orderList(); }})
    }else{
      // Count and body consume the same actual filtered array; visible membership or row changes rebuild the captured section.
      ForEach([this.state.providers],(providers:ModelProfile[])=>{
        ProviderSection({title:this.configuredCount(providers.length),content:() => { this.orderButton(); this.list(providers); }})
      },(providers:ModelProfile[])=>providerVisibleListKey(providers,this.state.selectedProviderId,!!this.state.providerSearch))
    }
  }}
  build(){MiuixScaffoldPage({title:$r('app.string.ui_model_provider_e8c7f5'),alignContentTop:true,blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',content:() => { this.content(); },onBack:()=>this.controller?.back()})}
}

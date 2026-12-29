// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ModelProviderListScreen.kt @ bc970716.
// Search field interactions from ui/components/EtaSearchField.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { providerSections, ProviderSections, moveProviderOrder, providerCustomHost, providerDragTarget } from '../../../core/pang/model/providerList';
import { resolveProviderSource } from '../../../core/eta/providerSourceRegistry';
import { implementedProtocol } from '../../../core/eta/protocol/foundationProviderBridge';
import { ModelProfile } from '../../../core/profiles';
import { EtaComponentSizes as S, EtaProviderDefaults as P, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { ProviderSection } from '../../eta/pages/providers/ProviderComponents';
import { modelBrandResource } from '../../eta/components/ModelBrandResources';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { ProviderWindow } from './ProviderWindow';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceDivider, EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { renderKey } from '../../../core/eta/renderKey';
import { providerVisibleRowKey, providerVisibleListKey } from '../../../core/pang/model/providerListDisplay';

// The provider editor covers this Navigation destination. Defer row updates until
// it is visible again instead of rebuilding the list for every address keystroke.
@Component({freezeWhenInactive:true})
export struct ModelProviderListScreen {
  @Provide('pangSettingsRows49') private useSettingsStyle:boolean=true;
  @Prop state: ShellState=emptyShellState();
  controller: FoundationController|undefined=undefined;
  onBack: () => void=()=>{};
  @State private query: string='';
  @State private searchFocused:boolean=false;
  @State private ordering: boolean=false;
  @State private showDisabled: boolean=false;
  @State private orderSaving: boolean=false;
  @State private orderFailed: boolean=false;
  @State private draggedId: string='';
  @State private dragOffset: number=0;
  private dragSnapshot: string[]=[];
  private rowHeights: Map<string,number>=new Map();
  aboutToAppear(): void {
    // The old route's filter is shared with the controller. This page's search
    // must remain local so the reorder transaction has the complete ID list.
    this.controller?.searchProviders('');
  }
  private sections(): ProviderSections {
    return providerSections(this.state.providers,this.query,this.showDisabled);
  }
  private orderLocked(): boolean {
    return !this.state.ready||this.state.busy||this.orderSaving||!!this.query.trim()||
      !!this.state.providerSearch.trim()||!!this.state.search.trim()||this.state.chat.active||
      this.state.paneGroups.some(group=>group.items.some(item=>item.isActiveRun));
  }
  private canMove(id:string,direction:number): boolean {
    if(this.orderLocked()||this.state.providers.length<2)return false;
    const i=this.state.providers.findIndex(p=>p.id===id);
    return i>=0&&Number.isInteger(direction)&&direction!==0&&i+direction>=0&&i+direction<this.state.providers.length;
  }
  private async move(id:string,direction:number): Promise<void> {
    if(!this.ordering||!this.canMove(id,direction)||!this.controller)return;
    const expected=this.state.providers.map(p=>p.id);
    const from=expected.indexOf(id);
    const next=moveProviderOrder(expected,from,from+direction);
    this.orderSaving=true;this.orderFailed=false;
    try { this.orderFailed=!(await this.controller.reorderProviders(next,expected)); }
    catch (_) { this.orderFailed=true; }
    finally { this.orderSaving=false; }
  }
  private finishDrag():void {
    const ids=this.state.providers.map(p=>p.id);
    const id=this.draggedId;
    const offset=this.dragOffset;
    this.draggedId='';this.dragOffset=0;
    if(!id||JSON.stringify(ids)!==JSON.stringify(this.dragSnapshot)||this.orderLocked())return;
    const from=ids.indexOf(id);
    const to=providerDragTarget(ids.map(key=>this.rowHeights.get(key)||0),from,offset);
    if(to!==from){void this.move(id,to-from);}
  }
  private back(): void {
    if(this.ordering){if(!this.orderSaving)this.ordering=false;return;}
    this.onBack();
  }
  @Builder private action() {
    if(this.state.providers.length>1&&(this.ordering||!this.query.trim())){
      Button({type:ButtonType.Normal}){
        Image(this.ordering?$r('app.media.ic_rounded_check'):$r('app.media.ic_rounded_swap_vert'))
          .width(S.Dp24).height(S.Dp24)
          .fillColor(this.ordering?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
      }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .accessibilityText(this.ordering?$r('app.string.provider_i18n_reorder_done'):$r('app.string.provider_i18n_reorder'))
        .id('provider-order-toggle').enabled(!this.orderSaving&&(this.ordering||!this.orderLocked()))
        .onClick(()=>{this.ordering=!this.ordering;this.orderFailed=false;})
    }
  }
  private scaled(base:number,large:number):number{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(base))/base;
    return scale<=1.3?scale*base:scale>=2?large*scale/2:base*1.3+(large-base*1.3)*(scale-1.3)/0.7;
  }
  private searchHeight():number{return Math.max(44,20+this.scaled(20,40));}
  @Builder private search() {
    Row(){
      Row({space:S.Dp8}){
        Image($r('app.media.pang_symbol_search')).width(S.Dp20).height(S.Dp20)
          .fillColor($r('app.color.pang_text_tertiary')).accessibilityLevel('no')
        TextInput({text:this.query,placeholder:$r('app.string.ui_search_provider_74e049')})
          .fontSize(this.scaled(T.Subhead,27)+'vp').fontColor($r('app.color.pang_text_primary')).caretColor($r('app.color.pang_text_primary'))
          .height(this.searchHeight()).placeholderColor($r('app.color.pang_text_tertiary')).enterKeyType(EnterKeyType.Search)
          .backgroundColor($r('app.color.eta_transparent')).layoutWeight(1).padding({left:0,right:0,top:S.Dp10,bottom:S.Dp10})
          .accessibilityText($r('app.string.ui_search_provider_74e049')).id('provider-search')
          .onFocus(()=>{this.searchFocused=true;}).onBlur(()=>{this.searchFocused=false;})
          .onChange((v:string)=>{this.query=v;})
        if(this.query.length){
          Button({type:ButtonType.Normal}){
            Image($r('app.media.ic_rounded_close')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_tertiary'))
          }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
            .focusOnTouch(false).id('provider-search-clear').accessibilityText($r('app.string.eta_clear_search'))
            .onClick(()=>{this.query='';this.getUIContext().getFocusController().requestFocus('provider-search');})
        }
      }.layoutWeight(1).constraintSize({minHeight:44}).borderRadius(this.searchHeight()/2)
        .backgroundColor($r('app.color.pang_control_fill')).padding({left:S.Dp14,right:S.Dp4})
      if(this.searchFocused){
        Button($r('app.string.action_cancel')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
          .backgroundColor($r('app.color.eta_transparent')).padding({left:S.Dp8,right:S.Dp8})
          .constraintSize({minHeight:S.Dp48}).focusOnTouch(false).id('provider-search-cancel')
          .onClick(()=>{this.query='';hideKeyboard(this.getUIContext());})
      }
    }.width('100%')
  }
  @Builder private addIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_add'),color:$r('app.color.eta_preference_blue')})}
  @Builder private catalogIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_storefront'),color:$r('app.color.eta_preference_blue')})}
  @Builder private addArrow(){
    Image($r('app.media.ic_rounded_chevron_right')).width(14).height(14)
      .fillColor($r('app.color.pang_text_secondary')).matchTextDirection(true).accessibilityLevel('no')
  }
  @Builder private actionTitle(title:Resource,summary:Resource){
    Column({space:2}){
      Text(title).fontSize(this.scaled(T.RowTitle,29)+'vp').lineHeight(this.titleHeight())
        .fontColor($r('app.color.pang_text_primary')).width('100%')
      Text(summary).fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight())
        .fontColor($r('app.color.pang_text_secondary')).width('100%')
    }.width('100%').alignItems(HorizontalAlign.Start)
      .padding({top:this.scaled(2,4),bottom:this.scaled(2,4)})
  }
  @Builder private create() {
    Column(){
      EtaPreferenceRow({controlId:'provider-add-custom',hasCustomTitle:true,hasLeading:true,hasActions:true,
        titleAction:()=>{this.actionTitle($r('app.string.provider_i18n_add_custom'),$r('app.string.provider_i18n_add_custom_summary'));},
        startAction:()=>{this.addIcon();},endActions:()=>{this.addArrow();},
        onAction:()=>{void this.controller?.openLinePage('ModelProviderNew','chat_completions');}})
      EtaPreferenceDivider()
      EtaPreferenceRow({controlId:'provider-catalog',hasCustomTitle:true,hasLeading:true,hasActions:true,
        titleAction:()=>{this.actionTitle($r('app.string.catalog_add_from_catalog'),$r('app.string.catalog_add_from_catalog_summary'));},
        startAction:()=>{this.catalogIcon();},endActions:()=>{this.addArrow();},
        onAction:()=>this.controller?.openLinePage('CommunityCatalog')})
    }
  }
  @Builder private heading(text:Resource){
    Text(text).fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight())
      .width('100%').fontColor($r('app.color.pang_text_secondary'))
      .padding({left:32,right:32,top:4,bottom:6})
  }
  private modelCountLabel(p:ModelProfile):Resource{
    const n=p.models?.length||0;
    return n===1?$r('app.string.pang_model_count_one',n):$r('app.string.pang_model_count_other',n);
  }
  private titleHeight():string{return this.scaled(T.RowTitleLineHeight,37.5)+'vp';}
  private summaryHeight():string{return this.scaled(T.FootnoteLineHeight,34.5)+'vp';}
  @Builder private listSummary(p:ModelProfile){
    // Keep Android's summary order. Wrap whole fields on a narrow screen
    // instead of ellipsizing the default, count and host independently.
    Flex({direction:FlexDirection.Row,wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center}){
      if(p.id===this.state.selectedProviderId){
        Row(){
          Text($r('app.string.pang_model_provider_default')).fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight()).fontColor($r('app.color.pang_text_secondary'))
          Text('·').fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight()).fontColor($r('app.color.pang_text_secondary'))
            .margin({left:S.Dp4,right:S.Dp4})
        }
      }
      Text(this.modelCountLabel(p)).fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight()).fontColor($r('app.color.pang_text_secondary'))
      if(providerCustomHost(p)){
        Row(){
          Text('·').fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight()).fontColor($r('app.color.pang_text_secondary'))
            .margin({left:S.Dp4,right:S.Dp4})
          Text(providerCustomHost(p)).fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight()).fontColor($r('app.color.pang_text_secondary'))
            .wordBreak(WordBreak.BREAK_ALL).flexShrink(1)
        }.constraintSize({maxWidth:'100%'})
      }
    }.width('100%')
  }
  private remove(p:ModelProfile): void {
    if(p.isBuiltIn)return;
    EtaHaptics.perform(EtaHaptic.LongPress);
    this.getUIContext().showAlertDialog({
      title:$r('app.string.ui_remove_provider_9f848f'),message:$r('app.string.provider_delete_summary',p.name),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.ui_delete_3755f5'),fontColor:$r('app.color.miuix_error'),action:()=>{void this.controller?.removeProviderFromList(p.id);}}
    });
  }
  @Builder private logo(p:ModelProfile) {
    if(modelBrandResource('',resolveProviderSource(p.id,p.baseUrl,p.protocol))!==null){
      Image(modelBrandResource('',resolveProviderSource(p.id,p.baseUrl,p.protocol))!).width(S.Dp24).height(S.Dp24)
        .borderRadius(S.Dp24).objectFit(ImageFit.Contain).accessibilityLevel('no')
    }else{
      Image($r('app.media.ic_rounded_dns')).width(S.Dp24).height(S.Dp24)
        .fillColor($r('app.color.miuix_on_surface_variant_actions')).accessibilityLevel('no')
    }
  }
  private type(p:ModelProfile):Resource {
    if(p.protocol==='anthropic')return $r('app.string.eta_provider_type_anthropic');
    if(p.protocol==='gemini')return $r('app.string.eta_provider_type_gemini');
    return $r('app.string.eta_provider_type_openai');
  }
  @Builder private title(p:ModelProfile) {
    Column({space:S.Dp2}){
      Text(p.name).fontSize(this.scaled(T.RowTitle,29)+'vp').lineHeight(this.titleHeight()).fontColor(p.isEnabled!==false?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      if(!this.ordering){
        this.listSummary(p)
        // Android built-ins have a fixed protocol shown in the editor. Custom
        // providers also identify their protocol in this list for disambiguation.
        if(!p.isBuiltIn){
          Text(this.type(p)).fontSize(this.scaled(T.Footnote,25)+'vp').lineHeight(this.summaryHeight()).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
            .textOverflow({overflow:TextOverflow.Ellipsis})
        }
        if(!implementedProtocol(p.protocol)){Text($r('app.string.eta_port_unavailable')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))}
      }else if(p.isEnabled===false){
        Text($r('app.string.ui_disabled_0fe5a9')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  @Builder private select(p:ModelProfile) {
    Button({type:ButtonType.Normal}){
      Image(p.id===this.state.selectedProviderId?$r('app.media.pang_symbol_check_circle_filled'):$r('app.media.ic_rounded_radio_button_unchecked'))
        .width(S.Dp22).height(S.Dp22)
        .fillColor(p.id===this.state.selectedProviderId?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
    }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .enabled(p.isEnabled!==false&&implementedProtocol(p.protocol)).accessibilitySelected(p.id===this.state.selectedProviderId)
      .accessibilityText(p.id===this.state.selectedProviderId?$r('app.string.provider_selected'):$r('app.string.provider_set_current'))
      .id('provider-select-'+p.id).onClick(()=>{void this.controller?.selectDefaultProvider(p.id);})
  }
  @Builder private rows(providers:ModelProfile[]) {
    Column(){
      ForEach(providers,(p:ModelProfile,index:number)=>{
        if(index>0){EtaPreferenceDivider()}
        EtaPreferenceRow({controlId:'provider-row-'+p.id,hasLeading:true,hasCustomTitle:true,hasActions:true,
          startAction:()=>{this.logo(p);},titleAction:()=>{this.title(p);},endActions:()=>{this.select(p);},
          onAction:()=>{void this.controller?.openProvider(p.id);},onLongClick:()=>this.remove(p)})
          .opacity(p.isEnabled===false?P.DisabledAlpha:1)
      },(p:ModelProfile)=>providerVisibleRowKey(p,this.state.selectedProviderId))
    }
  }
  @Builder private disabledChevron(){
    Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp20).height(S.Dp20)
      .rotate({angle:this.sections().disabledExpanded?90:0})
      .fillColor($r('app.color.miuix_on_surface_variant_actions')).accessibilityLevel('no')
  }
  @Builder private disabledHeader() {
    Column(){
      EtaPreferenceRow({controlId:'provider-disabled-header',title:$r('app.string.provider_i18n_disabled_count',this.sections().disabled.length),
        isEnabled:!this.sections().searching,hasActions:true,
        endActions:()=>{this.disabledChevron();},onAction:()=>{this.showDisabled=!this.showDisabled;}})
      if(this.sections().disabledExpanded){
        EtaPreferenceDivider({hasLeading:false})
        this.rows(this.sections().disabled)
      }
    }.width('100%')
  }
  @Builder private arrow(p:ModelProfile,direction:number) {
    Button({type:ButtonType.Normal}){
      Image(direction<0?$r('app.media.ic_rounded_keyboard_arrow_up'):$r('app.media.pang_symbol_keyboard_arrow_down'))
        .width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface_variant_actions'))
    }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .enabled(this.canMove(p.id,direction))
      .id('provider-order-'+(direction<0?'up-':'down-')+p.id)
      .accessibilityText(direction<0?$r('app.string.pang_provider_order_up',p.name):$r('app.string.pang_provider_order_down',p.name))
      .onClick(()=>{void this.move(p.id,direction);})
  }
  @Builder private dragHandle(p:ModelProfile) {
    Row(){
      Image($r('app.media.pang_symbol_menu')).width(S.Dp22).height(S.Dp22)
        .fillColor($r('app.color.miuix_on_surface_variant_actions'))
    }.width(S.Dp48).height(S.Dp48).justifyContent(FlexAlign.Center)
      .accessibilityText($r('app.string.provider_i18n_drag_handle'))
      .gesture(PanGesture({direction:PanDirection.Vertical})
        .onActionStart(()=>{
          if(!this.orderLocked()){
            this.dragSnapshot=this.state.providers.map(item=>item.id);
            this.draggedId=p.id;this.dragOffset=0;
            EtaHaptics.perform(EtaHaptic.LongPress);
          }
        })
        .onActionUpdate((event:GestureEvent)=>{if(this.draggedId===p.id)this.dragOffset=event.offsetY;})
        .onActionEnd(()=>{this.finishDrag();})
        .onActionCancel(()=>{this.draggedId='';this.dragOffset=0;}),GestureMask.Normal)
  }
  @Builder private orderRows() {
    Column(){
      ForEach(this.state.providers,(p:ModelProfile,index:number)=>{
        if(index>0){EtaPreferenceDivider()}
        Row(){
          Row({space:S.Dp12}){
            this.logo(p)
            Column(){this.title(p)}.layoutWeight(1)
          }.layoutWeight(1).opacity(p.isEnabled===false?P.DisabledAlpha:1)
          this.arrow(p,-1)
          this.arrow(p,1)
          this.dragHandle(p)
        }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8})
          .id('provider-order-row-'+index)
          .onAreaChange((_old,area)=>{this.rowHeights.set(p.id,Number(area.height));})
          .translate({y:this.draggedId===p.id?this.dragOffset:0})
          .zIndex(this.draggedId===p.id?1:0)
      },(p:ModelProfile)=>renderKey(p.id,p.name+':'+JSON.stringify(this.state.providers.map(item=>item.id))+':'+this.orderLocked()))
      if(this.orderFailed){
        Text($r('app.string.pang_provider_order_failed')).fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_error')).width('100%').padding(S.Dp16)
      }
    }
  }
  @Builder private empty() {
    Column({space:S.Dp12}){
      Text(this.sections().searching?$r('app.string.provider_no_matches'):$r('app.string.provider_empty'))
        .fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      Button(this.sections().searching?$r('app.string.eta_clear_search'):$r('app.string.catalog_add_from_catalog')).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48})
        .onClick(()=>{if(this.sections().searching)this.query='';else this.controller?.openLinePage('CommunityCatalog');})
    }.width('100%').padding(S.Dp24)
  }
  @Builder private content() {
    Column(){
      if(this.ordering){
        ProviderSection({title:$r('app.string.provider_i18n_reorder_hint'),content:()=>{this.orderRows();}})
      }else{
        Column(){this.search()}.padding({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp12})
        if(!this.sections().searching){
          this.heading($r('app.string.ui_add_new_provider_74df54'))
          ProviderSection({content:()=>{this.create();}})
        }
        if(this.sections().enabled.length===0&&this.sections().disabled.length===0){this.empty()}
        if(this.sections().enabled.length){
          // The ProviderSection's title prop can update while its captured body stays stale.
          // Native navigation keeps the list mounted below Detail. Rebuild the captured group
          // when displayed data or selected status changes; key never includes secrets.
          ForEach([this.sections().enabled],(group:ModelProfile[])=>{
            this.heading($r('app.string.provider_i18n_enabled_count',group.length))
            ProviderSection({content:()=>{this.rows(group);}})
          },(group:ModelProfile[])=>providerVisibleListKey(group,this.state.selectedProviderId,this.sections().searching))
        }
        if(this.sections().disabled.length){
          ForEach([this.sections().disabled],(group:ModelProfile[])=>{
            ProviderSection({content:()=>{this.disabledHeader();}})
          },(group:ModelProfile[])=>providerVisibleListKey(group,this.state.selectedProviderId,this.sections().searching)+':'+this.sections().disabledExpanded)
        }
      }
    }.width('100%')
  }
  @Builder private page(){
    MiuixScaffoldPage({title:$r('app.string.ui_model_provider_e8c7f5'),alignContentTop:true,
      tightTitle:true,tightTitleBottom:7,chevronBack:true,capLargeHeading:true,
      blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',
      actions:()=>{this.action();},content:()=>{this.content();},onBack:()=>this.back()})
  }
  build(){ProviderWindow({body:()=>{this.page();}})}
}

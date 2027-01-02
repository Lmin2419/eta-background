// Fixed Android AgentMemoryScreen.kt @ 263f2bc56; same existing safe local memory store.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Native ArkUI text editor and dialogs replace Compose mechanisms.
import { EtaListSkeleton } from '../../eta/components/EtaSkeleton';
import { ChatMemoryPreferences } from './ChatMemoryPreferences';
import { TypedText } from '../../../core/eta/typedText';
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {MemoryNotice} from '../../../core/eta/memory/agentMemoryStore';
import {memoryDoneAction,memoryDoneSaved} from '../../../core/pang/library/memoryPage';
import {PangShapes as R,PangSpacing as G,PangTypography as T} from '../../../core/eta/pangTokens';
import {EtaComponentSizes as S,MiuixFontSizes as F,EtaMemoryDefaults as M,EtaCardDefaults as C,EtaPageDefaults as P,MiuixIconButtonDefaults as I,MiuixButtonDefaults as B} from '../../../core/eta/tokens';
import {MarkdownBlock,defaultInlineStyle} from '../../../core/eta/markdown/markdownModel';
import {staticMarkdownDocumentCache} from '../../../core/eta/markdown/staticMarkdownDocumentCache';
import {MarkdownBlocks} from '../../eta/markdown/MarkdownContent';
import {AdaptiveTopAppBar} from '../../eta/components/AdaptiveTopAppBar';
import {MiuixBackButton} from '../../eta/components/MiuixBackButton';
import {EtaSwitchPreference} from '../../eta/components/EtaSelectionPreferences';
import {EtaPreferenceRow} from '../../eta/components/EtaPreferenceRow';
import {EtaCard} from '../../eta/components/EtaCard';
import {EtaPreferenceDivider} from '../../eta/components/EtaPreferenceStyle';
import {memoryFormatBytes} from '../../../core/eta/memory/memoryPresentation';
import { memoryDocumentHeight53 } from '../../../core/eta/commonLayout53';

@Component
export struct PangMemoryScreen {
  private typedDraft:TypedText=new TypedText();
 @Provide('etaPreferenceTheme') preferenceTheme:boolean=true;
 @Prop @Watch('refresh') state:ShellState=emptyShellState();
 @Prop keyboardVisible:boolean=false;
 controller:FoundationController|undefined=undefined;
 @State private widthVp:number=S.Dp0;
 @State private viewport:number=0;
 private documentHeight():number|undefined{
   const ui=this.getUIContext();
   return memoryDocumentHeight53(this.viewport,this.keyboardVisible,ui.px2vp(ui.fp2px(16))/16);
 }
 @State private scrollOffset:number=S.Dp0;
 @State private blocks:MarkdownBlock[]=[];
 private parsed:string='';private lastNotice:MemoryNotice='';
 private editorController:TextAreaController=new TextAreaController();
 private generation:number=0;private finishing:boolean=false;
 aboutToAppear():void{this.generation++;this.finishing=false;this.refresh();}
 aboutToDisappear():void{this.generation++;this.finishing=false;}
 private async done():Promise<void>{
   const controller=this.controller,store=controller?.memory;if(!controller||!store||this.finishing)return;
   const action=memoryDoneAction(store.snapshot());if(action==='blocked')return;
   if(action==='preview'){store.mode('preview');return;}
   const token=this.generation;this.finishing=true;
   try{await store.save();if(token===this.generation&&controller.navigation.screen==='memory'&&memoryDoneSaved(store.snapshot()))store.mode('preview');}
   finally{if(token===this.generation)this.finishing=false;}
 }
 private noticeResource(notice:MemoryNotice):Resource{switch(notice){case 'load_failed':return $r('app.string.state_ui_failed_to_read_memory_please_try_again_later_caeaa6');case 'toggle_failed':return $r('app.string.state_ui_memory_switch_failed_to_save_83b5d6');case 'saved':return $r('app.string.state_ui_memory_saved_a2c61c');case 'cleared':return $r('app.string.state_ui_memory_cleared_b415bb');case 'clear_failed':return $r('app.string.state_ui_memory_clearing_failed_7f0aba');case 'too_large':return $r('app.string.memory_over_limit');default:return $r('app.string.state_ui_memory_save_failed_1f501e');}}
 private refresh():void{const memory=this.state.memory;if(memory.mode==='preview'&&memory.draft!==this.parsed){this.parsed=memory.draft;const cached=staticMarkdownDocumentCache.get(memory.draft,defaultInlineStyle);this.blocks=(cached||staticMarkdownDocumentCache.parse(memory.draft,defaultInlineStyle)).blocks;}if(memory.notice!==this.lastNotice){this.lastNotice=memory.notice;if(memory.notice)this.getUIContext().showAlertDialog({title:$r('app.string.ui_memory_b55ff5'),message:this.noticeResource(memory.notice),confirm:{value:$r('app.string.ui_knew_cb63c6'),fontColor:$r('app.color.miuix_primary'),action:()=>this.controller?.memory?.dismissNotice()},cancel:()=>this.controller?.memory?.dismissNotice()});}}
 @State private confirmingClear:boolean=false;
 private clear():void{
   if(this.confirmingClear)return;
   this.confirmingClear=true;
   this.getUIContext().showAlertDialog({
     cancel:()=>{this.confirmingClear=false;},
     title:$r('app.string.ui_clear_all_memory_a43bd3'),message:$r('app.string.ui_the_entire_contents_of_memory_md_will_be_deleted_and_83a8ac'),primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{this.confirmingClear=false;}},
     secondaryButton:{value:$r('app.string.memory_clear'),fontColor:$r('app.color.miuix_error'),action:()=>{
       this.confirmingClear=false;void this.controller?.memory?.clear();
     }}
   });
 }
 @Builder private back(){MiuixBackButton({onAction:()=>this.controller?.back()})}
 @Builder private actions(){Row({space:G.Sm}){
   if(this.state.memory.mode==='edit'){
     Button($r('app.string.action_done')).fontSize(T.Body).constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).borderRadius(R.Xl).padding({left:G.Lg,right:G.Lg})
       .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
       .enabled(memoryDoneAction(this.state.memory)!=='blocked').id('pang-memory-done').onClick(()=>{void this.done()})
   }
   Button({type:ButtonType.Normal}){Image($r('app.media.ic_rounded_delete_outline')).width(S.Dp24).height(S.Dp24).fillColor(!this.state.memory.isLoading&&this.state.memory.draft.length?$r('app.color.miuix_on_surface'):$r('app.color.miuix_disabled_on_surface'))}.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(S.Dp0).borderRadius(I.CornerRadius).backgroundColor($r('app.color.eta_transparent')).enabled(!this.confirmingClear&&!this.state.memory.isLoading&&!this.state.memory.isSaving&&!!this.state.memory.draft).id('pang-memory-clear').accessibilityText($r('app.string.ui_clear_all_memory_a43bd3')).onClick(()=>this.clear())
 }.alignItems(VerticalAlign.Center)}
 @Builder private settings(){
   if(this.controller?.ports.approveMemory){
     ChatMemoryPreferences({enabledMemory:this.state.memory.enabled,loading:this.state.memory.isLoading,
       coreBudgetChars:this.state.memory.coreBudgetChars,onToggle:(value:boolean)=>{void this.controller?.memory?.toggle(value);}})
   }else{
     this.localSettings()
   }
 }
 @Builder private localSettings(){Column(){EtaSwitchPreference({title:$r('app.string.pang_memory_local_preference'),summary:$r('app.string.pang_memory_preference_only'),checked:this.state.memory.enabled,isEnabled:!this.state.memory.isLoading,onCheckedChange:(value:boolean)=>{void this.controller?.memory?.toggle(value);}});EtaPreferenceDivider({hasLeading:false});EtaPreferenceRow({title:$r('app.string.pang_memory_reserved_budget'),summary:$r('app.string.pang_memory_budget_unused',this.state.memory.coreBudgetChars.toLocaleString())});Text($r('app.string.pang_memory_local_scope')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:G.Lg,right:G.Lg,bottom:G.Md})}}
 @Builder private modeButton(mode:'preview'|'edit',label:Resource){
   Button(label,{type:ButtonType.Normal}).fontSize(T.Subhead).fontWeight(this.state.memory.mode===mode?FontWeight.Medium:FontWeight.Normal)
     .fontColor(this.state.memory.mode===mode?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
     .backgroundColor(this.state.memory.mode===mode?$r('app.color.pang_surface'):$r('app.color.pang_surface_sunken'))
     .borderRadius(R.Xl).layoutWeight(1).constraintSize({minHeight:G.MinTouchTarget}).enabled(!this.state.memory.isLoading&&!this.state.memory.isSaving)
     .id('pang-memory-mode-'+mode).onClick(()=>this.controller?.memory?.mode(mode))
 }
 @Builder private segments(){Row({space:G.Xxs}){this.modeButton('preview',$r('app.string.memory_mode_preview'));this.modeButton('edit',$r('app.string.memory_mode_edit'))}
   .width('100%').padding(G.Xxs).borderRadius(R.Xl).backgroundColor($r('app.color.pang_surface_sunken'))}
 @Builder private title(){Row(){Image($r('app.media.ic_rounded_notes')).width(S.Dp18).height(S.Dp18).fillColor($r('app.color.eta_settings_primary')).margin({right:S.Dp8}).matchTextDirection(true);Column(){Text($r('app.string.eta_memory_file_name')).fontSize(F.Body2).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'));Text(memoryFormatBytes(this.state.memory.draftBytes)+' / '+memoryFormatBytes(this.state.memory.maxBytes)).fontSize(F.Footnote2).fontColor(this.state.memory.draftBytes>this.state.memory.maxBytes?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary'))}.alignItems(HorizontalAlign.Start).layoutWeight(1)}.width('100%').padding({left:S.Dp16,right:S.Dp10,top:S.Dp12,bottom:S.Dp12})}
 @Builder private preview(){if(!this.state.memory.draft.trim()){Column({space:S.Dp6}){Text($r('app.string.memory_empty_title')).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'));Text($r('app.string.ui_core_memory_user_name_long_term_preferences_aa6ff9')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))}.width('100%').height('100%').padding(S.Dp24).justifyContent(FlexAlign.Center).onClick(()=>this.controller?.memory?.mode('edit'))}else{Scroll(){MarkdownBlocks({blocks:this.blocks,tone:'Answer'})}.width('100%').height('100%').align(Alignment.TopStart)
   .nestedScroll({scrollForward:NestedScrollMode.SELF_FIRST,scrollBackward:NestedScrollMode.SELF_FIRST}).padding({left:S.Dp16,right:S.Dp16,top:S.Dp14,bottom:S.Dp14}).scrollBar(BarState.Auto).onDidScroll((_x,y)=>{this.scrollOffset=Math.max(S.Dp0,this.scrollOffset+y);})}}
 @Builder private document(){Column(){this.title();Divider().strokeWidth(S.Dp0_5).color($r('app.color.miuix_divider_line'));Column(){if(this.state.memory.isLoading){EtaListSkeleton({rows:3,document:true}).layoutWeight(1)}else if(this.state.memory.mode==='preview'){this.preview()}else{TextArea({text:this.typedDraft.show(this.state.memory.draft),placeholder:$r('app.string.ui_core_memory_user_name_long_term_preferences_aa6ff9'),controller:this.editorController}).id('pang-memory-draft').width('100%').height('100%').fontSize(F.Body2).lineHeight(M.EditorLineHeight).fontColor($r('app.color.miuix_on_surface')).placeholderColor($r('app.color.miuix_on_surface_variant_summary')).backgroundColor($r('app.color.eta_transparent')).borderRadius(S.Dp0).padding({left:S.Dp16,right:S.Dp16,top:S.Dp14,bottom:S.Dp14}).enabled(!this.state.memory.isSaving).onChange((value:string)=>this.controller?.memory?.draft(this.typedDraft.typed(value)))}}.width('100%').layoutWeight(1).justifyContent(FlexAlign.Center)}.width('100%').height('100%').backgroundColor($r('app.color.miuix_surface_container')).borderRadius(C.CornerRadius).clip(true)}
 @Builder private saveButton(primary:boolean){Button(primary?(this.state.memory.isSaving?$r('app.string.memory_saving'):$r('app.string.memory_save')):$r('app.string.memory_discard'),{type:ButtonType.Normal}).fontSize(F.Button).constraintSize({minWidth:B.MinWidth,minHeight:G.MinTouchTarget}).borderRadius(S.Dp20).padding({left:primary?S.Dp20:S.Dp16,right:primary?S.Dp20:S.Dp16,top:S.Dp8,bottom:S.Dp8}).fontColor(primary?(this.state.memory.canSave?$r('app.color.miuix_on_primary'):$r('app.color.miuix_disabled_on_primary_button')):$r('app.color.miuix_on_secondary_variant')).backgroundColor(primary?(this.state.memory.canSave?$r('app.color.eta_settings_primary'):$r('app.color.miuix_disabled_primary_button')):$r('app.color.miuix_secondary_variant')).id(primary?'pang-memory-save':'pang-memory-discard').enabled(primary?this.state.memory.canSave:!this.state.memory.isSaving).onClick(()=>{if(primary)void this.controller?.memory?.save();else this.controller?.memory?.discard();})}
 @Builder private saveBar(){Row({space:S.Dp8}){Row({space:S.Dp8}){Row(){}.width(S.Dp6).height(S.Dp6).borderRadius(S.Dp6/2).backgroundColor(this.state.memory.draftBytes>this.state.memory.maxBytes?$r('app.color.miuix_error'):$r('app.color.eta_settings_primary'));Text(this.state.memory.draftBytes>this.state.memory.maxBytes?$r('app.string.memory_over_limit'):$r('app.string.memory_unsaved_changes')).fontSize(F.Footnote1).fontColor(this.state.memory.draftBytes>this.state.memory.maxBytes?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary')).maxLines(2).layoutWeight(1)}.layoutWeight(1);this.saveButton(false);this.saveButton(true)}.width('100%').padding({top:S.Dp12})}
 build(){
   Column(){
     AdaptiveTopAppBar({title:$r('app.string.ui_memory_b55ff5'),wide:this.widthVp>=P.WideScreenMinWidth,
       compact:this.keyboardVisible,scrollOffset:this.scrollOffset,navigationIcon:()=>{this.back();},actions:()=>{this.actions();}})
     // Keep the same editor node and its selection through keyboard and window resize.
     Scroll(){
       Column(){
         this.segments()
         if(!this.keyboardVisible){
           EtaCard({content:()=>{this.settings();}}).margin({top:S.Dp8,bottom:S.Dp16})
             .transition(TransitionEffect.OPACITY.combine(TransitionEffect.scale({x:1,y:0,centerY:'0%'})))
         }
         Column(){this.document()}.layoutWeight(this.documentHeight()===undefined?1:0)
           .width('100%').height(this.documentHeight())
         if(!this.state.memory.isLoading&&(this.state.memory.hasUnsavedChanges||this.state.memory.isSaving)){
           this.saveBar()
         }
         Row(){}.height(S.Dp12)
       }.width('100%').height(this.documentHeight()===undefined?'100%':undefined)
         .padding({left:S.Dp16+Math.max(S.Dp0,(this.widthVp-P.MaxPageContentWidth)/2),
           right:S.Dp16+Math.max(S.Dp0,(this.widthVp-P.MaxPageContentWidth)/2)})
     }.layoutWeight(1).width('100%').id('pang-memory-page').align(Alignment.TopStart)
       .onAreaChange((_old,area)=>{this.viewport=Number(area.height);})
       .onDidScroll((_x,y)=>{this.scrollOffset=Math.max(S.Dp0,this.scrollOffset+y);})
   }.width('100%').height('100%').backgroundColor($r('app.color.pang_grouped_canvas'))
     .onAreaChange((_old,area)=>{this.widthVp=Number(area.width);})
 }
}

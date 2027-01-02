// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ConversationPanePanel.kt,
// ui/app/AgentAppRoot.kt (rename/delete dialogs) @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { copyEtaText } from '../../../platform/EtaTextActions';
import { ConversationUnseen } from '../../pang/chat/ConversationUnseen';
import { StatusRing } from './StatusRing';
import { PaneGroupPicker, PaneGroupDialog } from '../../pang/chat/ConversationGroupDialogs';
import { ConversationSelectionControls } from '../../pang/chat/ConversationSelectionControls';
import { ConversationChangeResult,TrashIdentity } from '../../../core/pang/chat/conversationManagement';
import {homeTextLength,sidebarLineHeight} from '../../../core/pang/shell/homeType50';
import { ownsPaneMutation } from '../../../core/eta/etaShellNavigation';
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ConversationDrawerGroup, ConversationSummaryUi } from '../../../core/eta/conversationDrawer';
import { ConversationPanelMetrics as M, EtaComponentSizes as S, MiuixFontSizes as F, EtaFontWeights as W } from '../../../core/eta/tokens';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaDialogContent, MiuixDialogActions } from './EtaDialogs';
import { EmptyEtaSlot } from './EtaCard';
import { renderKey } from '../../../core/eta/renderKey';
import { PangSidebar } from '../../pang/shell/PangSidebar';
import { PangConversationHistory } from '../../pang/chat/PangConversationHistory';
export type PangConversationPaneMode='sidebar'|'history'|'archive';
@CustomDialog
struct RenameConversationDialog {
  controller?:CustomDialogController;
  owner:FoundationController|undefined=undefined;
  initial:string='';
  targetId:string='';
  @State private text:string='';
  @State private error:string='';
  @State private saving:boolean=false;
  aboutToAppear():void{this.text=this.initial;}
  private matches():boolean{
    const pending=this.owner?.snapshot().paneMutation;
    return !!pending&&pending.id===this.targetId&&pending.kind==='rename';
  }
  private async confirm():Promise<void>{
    const owner=this.owner;
    if(!owner||this.saving||!this.matches())return;
    this.saving=true;
    try{
      await owner.confirmPaneMutation();
      if(!this.matches())this.controller?.close();
      else this.error=owner.snapshot().error;
    }finally{this.saving=false;}
  }
  @Builder private body(){Column({space:S.Dp16}){
    TextInput({text:this.text,placeholder:$r('app.string.conversation_rename_hint')}).id('eta-conversation-rename-input').fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_surface_container_high')).onChange((value:string)=>{this.text=value;this.owner?.paneRenameInput(value,this.targetId);})
    if(this.error){Text(this.error).fontSize(F.Body2).fontColor($r('app.color.miuix_error'))}
    MiuixDialogActions({confirmText:$r('app.string.action_save'),cancelEnabled:!this.saving,confirmEnabled:!this.saving&&this.text.trim().length>0,onCancel:()=>{if(this.matches())this.owner?.dismissPaneMutation();this.controller?.close();},
      onConfirm:()=>{void this.confirm();}})
  }}
  build(){EtaDialogContent({title:$r('app.string.conversation_rename_title'),content:() => { this.body(); }})}
}
@CustomDialog
struct DeleteConversationDialog {
  controller?:CustomDialogController;
  owner:FoundationController|undefined=undefined;
  targetId:string='';
  active:boolean=false;
  @State private saving:boolean=false;
  @State private failed:boolean=false;
  private async confirm():Promise<void>{
    const owner=this.owner;
    if(!owner||this.saving)return;
    const pending=owner.snapshot().paneMutation;
    if(!pending||pending.kind!=='delete'||pending.id!==this.targetId)return;
    this.saving=true;
    await owner.confirmPaneMutation();
    this.saving=false;
    if(owner.snapshot().paneMutation?.id===this.targetId)this.failed=true;
    else this.controller?.close();
  }
  @Builder private actions(){
    Column({space:S.Dp12}){
      if(this.failed){
        Text($r('app.string.conversation_delete_save_failed')).fontSize(F.Body2)
          .fontColor($r('app.color.miuix_error')).id('pane-delete-error')
      }
      MiuixDialogActions({cancelId:'pane-delete-cancel',confirmId:'pane-delete-confirm',
        confirmText:this.active?$r('app.string.conversation_stop_and_delete'):$r('app.string.action_delete'),
        destructive:true,cancelEnabled:!this.saving,confirmEnabled:!this.saving,
        onCancel:()=>{
          const pending=this.owner?.snapshot().paneMutation;
          if(pending?.kind==='delete'&&pending.id===this.targetId)this.owner?.dismissPaneMutation();
          this.controller?.close();
        },
        onConfirm:()=>{void this.confirm();}})
    }
  }
  build(){
    EtaDialogContent({title:$r('app.string.conversation_delete_title'),
      summary:this.active?$r('app.string.conversation_stop_and_delete_message'):$r('app.string.conversation_delete_message'),
      content:()=>{this.actions();}})
  }
}
// Row is a real component so the native context-menu binding receives its own
// named, zero-argument @Builder, just like ChatMessageItem's working userMenu.
@Component
struct ConversationPaneRow {
  @Consume('pangRunColors') private runColors:string[]=[];
  @Builder private runningRing(){StatusRing({diameter:14,announce:false})}
  @Prop item:ConversationSummaryUi={id:'',title:'',preview:'',updatedAtMillis:0,timeLabel:'',isActiveRun:false,runStatus:null,isPinned:false};
  @Prop selectedId:string='';
  @Prop busy:boolean=false;
  @State private sideScale:number=1;
  private readScale():void{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(1));
    if(Number.isFinite(scale)&&scale>0&&scale!==this.sideScale)this.sideScale=scale;
  }
  private typeSize(size:number):string{return homeTextLength(size,size,this.sideScale);}
  private sideLine():string{return sidebarLineHeight(this.sideScale);}
  @Prop quick:boolean=false;
  aboutToAppear():void{if(this.quick)this.readScale();}
  controller:FoundationController|undefined=undefined;
  private createDialog?:CustomDialogController;
  private pendingMenu?:()=>void;
  private pendingGroup:string='';
  @State private moving:boolean=false;
  aboutToDisappear():void{
    this.pendingMenu=undefined;
    this.pendingGroup='';
    this.createDialog?.close();
  }
  private afterMenu(action:()=>void):void{
    const owner=this.controller,id=this.item.id,archived=!!this.item.isArchived;
    if(this.pendingMenu||!owner||!id||this.busy)return;
    this.pendingMenu=()=>{
      if(owner!==this.controller||this.busy||this.item.id!==id||!!this.item.isArchived!==archived||
        !owner.ports.chats.get(id))return;
      action();
    };
  }
  private finishMenu():void{
    const action=this.pendingMenu;
    this.pendingMenu=undefined;
    action?.();
  }
  private createGroup():void{
    if(!this.moving||this.createDialog||this.pendingGroup||this.busy||!this.item.id)return;
    this.pendingGroup=this.item.id;
    this.moving=false;
  }
  // The second input mask belongs to the group sheet. Its own dismissal
  // must complete before the name field can accept the first keystroke.
  private finishMove():void{
    const owner=this.controller,id=this.pendingGroup;
    this.pendingGroup='';
    if(!owner||!id||this.createDialog||this.busy||this.item.id!==id||this.item.isActiveRun||!owner.ports.chats.get(id))return;
    try{
      this.createDialog=new CustomDialogController({builder:PaneGroupDialog({owner,ids:[id]}),
        customStyle:true,onDidDisappear:()=>{this.createDialog=undefined;}});
      this.createDialog.open();
    }catch(_){
      this.createDialog=undefined;
      owner.log('ui','chat.group.create.open');
      try{this.getUIContext().getPromptAction().showToast({message:$r('app.string.pane_group_unavailable')});}
      catch(_){owner.log('ui','chat.group.create.notice');}
    }
  }
  @Builder private picker(){
    Scroll(){
      PaneGroupPicker({owner:this.controller,ids:[this.item.id],close:()=>{this.moving=false;},create:()=>this.createGroup()})
    }.width('100%').padding({top:S.Dp16,bottom:S.Dp24})
  }
  private markdownNotice(message:Resource):void{
    try{this.getUIContext().getPromptAction().showToast({message});}
    catch(_){this.controller?.log('ui','chat.conversation.export.notice');}
  }
  private confirmMarkdown():void{
    const id=this.item.id,title=this.item.title||this.item.preview;
    const owner=this.controller;
    if(!owner||!owner.canExportConversation()||this.busy)return;
    try{this.getUIContext().showAlertDialog({title:$r('app.string.pang_markdown_export_title'),
      message:$r('app.string.pang_markdown_export_confirm',title),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.pang_markdown_export_choose'),fontColor:$r('app.color.miuix_primary'),action:()=>{
        void owner.exportConversation(id).then(status=>{
          const message=status==='saved'?$r('app.string.pang_markdown_export_saved'):status==='cancelled'?$r('app.string.pang_markdown_export_cancelled'):
            status==='unavailable'?$r('app.string.pang_markdown_export_unavailable'):$r('app.string.pang_markdown_export_failed');
          this.markdownNotice(message);
        }).catch(()=>this.markdownNotice($r('app.string.pang_markdown_export_failed')));
      }}});
    }catch(_){
      owner.log('ui','chat.conversation.export.open');
      this.markdownNotice($r('app.string.pane_conversation_window_unavailable'));
    }
  }
  @Builder private menu(){Menu(){
    if(!this.item.isArchived){
      MenuItem({content:this.item.isPinned?$r('app.string.pang_conversation_unpin'):$r('app.string.pang_conversation_pin')}).enabled(!this.item.isActiveRun&&!this.busy).onClick(()=>{void this.controller?.setConversationListFlag(this.item.id,'pinned',!this.item.isPinned);})
    }
    MenuItem({content:this.item.isArchived?$r('app.string.pang_conversation_restore'):$r('app.string.pang_conversation_archive')}).enabled(!this.item.isActiveRun&&!this.busy).onClick(()=>{void this.controller?.setConversationListFlag(this.item.id,'archived',!this.item.isArchived);})
    MenuItem({content:$r('app.string.action_rename'),startIcon:$r('app.media.ic_rounded_edit')}).id('eta-conversation-menu-rename').onClick(()=>this.afterMenu(()=>this.controller?.requestPaneMutation(this.item.id,'rename')))
    MenuItem({content:$r('app.string.copy_conversation_id'),startIcon:$r('app.media.ic_rounded_content_copy')})
      .id('eta-conversation-menu-copy-id').onClick(()=>{
        const id=this.item.id;
        const copy=this.controller?.ports.copySelectionText??copyEtaText;
        this.afterMenu(()=>{void copy(id).then(()=>this.markdownNotice($r('app.string.copy_copied')))
          .catch(()=>this.markdownNotice($r('app.string.pang_trial_copy_failed')));});
      })
    MenuItem({content:this.controller?.canExportConversation()?$r('app.string.pang_markdown_export_title'):$r('app.string.pang_markdown_export_unavailable'),startIcon:$r('app.media.ic_rounded_download')}).enabled(Boolean(this.controller?.canExportConversation())&&!this.busy).onClick(()=>this.afterMenu(()=>this.confirmMarkdown()))
    MenuItem({content:$r('app.string.eta_move_to_group')}).id('pane-move-row').enabled(!this.item.isActiveRun&&!this.busy)
      .onClick(()=>this.afterMenu(()=>{if(!this.item.isActiveRun)this.moving=true;}))
    MenuItem({content:$r('app.string.conversation_select_multiple'),startIcon:$r('app.media.ic_rounded_checklist')})
      .id('pane-select-multiple').onClick(()=>this.afterMenu(()=>this.controller?.selectPaneRows([this.item.id],!!this.item.isArchived)))
    MenuItem({content:$r('app.string.action_delete'),startIcon:$r('app.media.ic_rounded_delete')}).id('eta-conversation-menu-delete').contentFontColor($r('app.color.miuix_error')).onClick(()=>this.afterMenu(()=>this.controller?.requestPaneMutation(this.item.id,'delete')))
  }}
  build(){Row(){
    if(this.quick){
      Row(){
        if(this.item.isActiveRun){this.runningRing()}
        else if(this.item.unseen){ConversationUnseen({level:this.item.unseen,target:'sidebar'})}
      }.width(S.Dp24)
      Text(this.item.title.trim()||this.item.preview).fontSize(this.typeSize(T.Body)).lineHeight(this.sideLine()).onAreaChange(()=>this.readScale()).fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
    }else{
      Column(){
        Text(this.item.title.trim()||this.item.preview).fontSize(F.Body1).fontColor(this.item.id===this.selectedId?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface')).fontWeight(this.item.id===this.selectedId?W.SemiBold:FontWeight.Medium).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
        if(this.item.runStatus){Text(this.item.runStatus).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')}
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      if(this.item.isActiveRun){Row(){}.width(M.ActiveDotSize).height(M.ActiveDotSize).borderRadius(M.ActiveDotSize/2).backgroundColor(this.runColors[2]||$r('app.color.miuix_primary')).margin({left:M.ActiveDotGap})}
      else if(this.item.unseen){
        ConversationUnseen({level:this.item.unseen,target:'pane'}).margin({left:M.ActiveDotGap})
      }
    }
  }.width('100%').constraintSize({minHeight:this.quick?45:M.RowMinHeight}).padding({left:this.quick?S.Dp12:M.RowHorizontalPadding,right:this.quick?S.Dp12:M.RowHorizontalPadding,top:this.quick?S.Dp10:M.RowVerticalPadding,bottom:this.quick?S.Dp10:M.RowVerticalPadding})
    .id('eta-conversation-row-'+this.item.id)
    .bindSheet($$this.moving,this.picker(),{height:SheetSize.FIT_CONTENT,showClose:false,onDisappear:()=>this.finishMove()})
    // The platform reads the row description separately from its spoken label.
    .accessibilityLevel('yes').accessibilityDescription(this.item.title.trim()||this.item.preview)
    .accessibilityText((this.item.title.trim()||this.item.preview)+(this.item.runStatus?' '+this.item.runStatus:''))
    .borderRadius(M.RowCornerRadius).backgroundColor(!this.quick&&this.item.id===this.selectedId?$r('app.color.miuix_surface_container_highest'):$r('app.color.eta_transparent'))
    .onClick(()=>{void this.controller?.selectConversation(this.item.id);}).bindContextMenu(this.menu,ResponseType.LongPress,{onAppear:()=>EtaHaptics.perform(EtaHaptic.LongPress),
      onDisappear:()=>this.finishMenu()})
  }
}
@Component
export struct ConversationPanePanel {
  @State private feedback:ConversationChangeResult|undefined=undefined;
  @State private unarchived:boolean=false;
  @State private deleted:TrashIdentity[]=[];
  private notifyDeleted(ids:string[]):void{
    clearTimeout(this.toastTimer);this.feedback=undefined;
    this.deleted=(this.controller?.trashRows()||[]).filter(row=>ids.includes(row.id))
      .map((row):TrashIdentity=>({id:row.id,deletedAt:row.deletedAt}));
    this.toastTimer=setTimeout(()=>{this.deleted=[];},4500);
  }
  private undoDelete():void{
    const previous=this.deleted.slice();
    if(!previous.length||!this.controller||this.state.busy)return;
    this.deleted=[];
    void this.controller.restoreTrash(previous);
  }
  @Builder private deleteStatus(){
    Row({space:S.Dp8}){
      Text($r('app.string.eta_deleted_count',this.deleted.length))
        .fontSize(F.Footnote1).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      Button($r('app.string.eta_undo')).id('pane-undo-delete').onClick(()=>this.undoDelete())
    }.width('94%').padding(S.Dp12).backgroundColor($r('app.color.miuix_surface_container_high')).borderRadius(S.Dp16)
      .margin({bottom:S.Dp64})
  }
  private toastTimer:number=-1;
  private notifyChange(archived:boolean,result:ConversationChangeResult):void{
    clearTimeout(this.toastTimer);this.deleted=[];this.unarchived=!archived;this.feedback=result;
    this.toastTimer=setTimeout(()=>{this.feedback=undefined;},4500);
  }
  private undoArchive():void{
    const previous=this.feedback;
    if(!previous||this.unarchived)return;
    this.feedback=undefined;
    void this.controller?.changePaneRows(previous.ids,'unarchive',undefined,previous.at).then(result=>{
      if(result)this.notifyChange(false,result);
    });
  }
  @Builder private status(result:ConversationChangeResult){
    Row({space:S.Dp8}){
      Text(this.unarchived?$r('app.string.eta_unarchived_count',result.ids.length):
        result.skipped?$r('app.string.eta_archived_skipped',result.ids.length,result.skipped):$r('app.string.eta_archive_done',result.ids.length))
        .fontSize(F.Footnote1).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      if(!this.unarchived&&result.ids.length){
        Button($r('app.string.eta_undo')).id('pane-undo-archive').onClick(()=>this.undoArchive())
      }
    }.width('94%').padding(S.Dp12).backgroundColor($r('app.color.miuix_surface_container_high')).borderRadius(S.Dp16)
      .margin({bottom:S.Dp64})
  }
  private typedSearch:TypedText=new TypedText();
  @Prop @Watch('syncDialog') state:ShellState=emptyShellState();
  @Prop viewMode:PangConversationPaneMode='sidebar';
  controller:FoundationController|undefined=undefined;
  onCloseSidebar:(()=>void)|undefined=undefined;
  onOpenHistory:(()=>void)|undefined=undefined;
  onOpenLocalSearch:(()=>void)|undefined=undefined;
  onOpenGallery:(()=>void)|undefined=undefined;
  onHistoryBack:(()=>void)|undefined=undefined;
  onArchiveMode:((archived:boolean)=>void)|undefined=undefined;
  onNewHistoryConversation:(()=>void)|undefined=undefined;
  private shown:string='';
  private renameDialog:CustomDialogController|undefined=undefined;
  private deleteDialog:CustomDialogController|undefined=undefined;
  aboutToDisappear():void{clearTimeout(this.toastTimer);this.renameDialog?.close();this.deleteDialog?.close();}
  private syncDialog():void{
    const target=this.state.paneMutation;
    if(!target||!ownsPaneMutation(this.viewMode,this.state.localPanel)){this.shown='';return;}
    const key=target.id+target.kind;if(this.shown===key)return;this.shown=key;
    const owner=this.controller;
    const cancel=():void=>{
      const current=owner?.snapshot().paneMutation;
      if(current?.kind===target.kind&&current.id===target.id)owner?.dismissPaneMutation();
    };
    try{
      if(target.kind==='rename'){
        this.renameDialog=new CustomDialogController({builder:RenameConversationDialog({owner,initial:target.input,targetId:target.id}),
          customStyle:true,cancel});
        this.renameDialog.open();
      }else{
        this.deleteDialog=new CustomDialogController({builder:DeleteConversationDialog({owner,
          targetId:target.id,active:target.active}),customStyle:true,cancel});
        this.deleteDialog.open();
      }
    }catch(_){
      this.shown='';
      cancel();
      owner?.log('ui','chat.conversation.dialog.open');
      try{this.getUIContext().getPromptAction().showToast({message:$r('app.string.pane_conversation_window_unavailable')});}
      catch(_){owner?.log('ui','chat.conversation.dialog.notice');}
    }
  }
  @Builder private section(group:ConversationDrawerGroup){Row(){
    Image($r('app.media.ic_rounded_schedule')).width(M.SectionIconSize).height(M.SectionIconSize).fillColor($r('app.color.miuix_on_surface_variant_actions'))
    Text(group.section==='Archived'?$r('app.string.pang_conversation_archived'):group.section==='Pinned'?$r('app.string.conversation_section_pinned'):group.section==='Today'?$r('app.string.conversation_section_today'):group.label).fontSize(F.Footnote1).fontWeight(W.SemiBold).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({left:M.SectionIconGap})
    Text(String(group.items.length)).fontSize(F.Footnote1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface_variant_actions')).margin({left:M.SectionCountGap})
  }.width('100%').padding({top:M.SectionTopPadding,bottom:M.SectionBottomPadding})}
  @Builder private dock(icon:Resource,label:Resource,enabled:boolean,action:()=>void,controlId:string=''){Button({type:ButtonType.Normal}){
    Image(icon).width(M.DockEntryIconSize).height(M.DockEntryIconSize).fillColor(enabled?$r('app.color.miuix_on_surface'):$r('app.color.miuix_disabled_on_surface'))
  }.layoutWeight(1).constraintSize({minHeight:M.RowMinHeight}).borderRadius(M.DockEntryCornerRadius).backgroundColor($r('app.color.eta_transparent')).padding(S.Dp0)
    .enabled(enabled).id(controlId).accessibilityText(label).bindTips(enabled?label:$r('app.string.eta_port_unavailable')).onClick(action)}
  @Builder private legacyPane(){Column(){
    Row(){
      Text('PANG').fontFamily('serif').fontSize(T.BrandTitle).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
    }.width('100%').padding({left:M.PaneHorizontalPadding+S.Dp8,right:M.PaneHorizontalPadding,top:S.Dp16,bottom:S.Dp4})
    Search({value:this.typedSearch.show(this.state.search),placeholder:$r('app.string.conversation_search_hint')}).id('eta-conversation-search').searchButton('').fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_surface_container_highest')).onChange((value:string)=>this.controller?.searchConversations(this.typedSearch.typed(value)))
      .margin({top:M.TopInset,bottom:M.AfterActionBar,left:M.PaneHorizontalPadding,right:M.PaneHorizontalPadding})
    List({space:M.RowGap}){
      if(this.state.paneGroups.length===0){ListItem(){Text(this.state.search.trim()?$r('app.string.conversation_no_results'):$r('app.string.conversation_empty')).fontSize(F.Body2).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({left:M.RowHorizontalPadding,right:M.RowHorizontalPadding,top:M.EmptyVerticalPadding,bottom:M.EmptyVerticalPadding})}}
      ForEach(this.state.paneGroups,(group:ConversationDrawerGroup)=>{
        ListItem(){this.section(group)}
        ForEach(group.items,(item:ConversationSummaryUi)=>{ListItem(){ConversationPaneRow({item:item,selectedId:this.state.chat.id,busy:this.state.busy,controller:this.controller})}},(item:ConversationSummaryUi)=>renderKey(item.id,item))
      },(group:ConversationDrawerGroup)=>renderKey(group.id,group))
    }.layoutWeight(1).width('100%').padding({left:M.PaneHorizontalPadding,right:M.PaneHorizontalPadding,top:S.Dp4,bottom:S.Dp4}).clip(true).scrollBar(BarState.Off).id('eta-conversation-list')
    Row(){
      this.dock($r('app.media.ic_rounded_add_comment'),$r('app.string.action_new_conversation'),true,()=>{this.controller?.drawer(false);void this.controller?.newConversation();})
      this.dock($r('app.media.pang_symbol_task_alt'),$r('app.string.pang_tasks_title'),this.state.ready,()=>this.controller?.navigate('tasks'))
      this.dock($r('app.media.ic_rounded_settings'),$r('app.string.action_settings'),true,()=>this.controller?.navigate('settings'),'eta-settings-open')
      this.dock($r('app.media.ic_rounded_cloud'),$r('app.string.conversation_dock_models'),true,()=>this.controller?.navigate('providers'))
    }.width('100%').padding({left:M.PaneHorizontalPadding,right:M.PaneHorizontalPadding,top:M.DockTopGap,bottom:M.BottomInset})
  }.width('100%').height('100%').backgroundColor($r('app.color.eta_conversation_pane'))}
  @Builder private historyRow(item:ConversationSummaryUi){
    ConversationPaneRow({item:item,selectedId:this.state.chat.id,busy:this.state.busy,controller:this.controller})
  }
  @Builder private quickRow(item:ConversationSummaryUi){
    ConversationPaneRow({item:item,selectedId:this.state.chat.id,busy:this.state.busy,controller:this.controller,quick:true})
  }
  @Builder private pane(){
    if(this.viewMode!=='sidebar'&&this.onHistoryBack&&this.onArchiveMode&&this.onNewHistoryConversation){
      PangConversationHistory({controller:this.controller,groups:this.state.paneGroups,searchQuery:this.state.search,archived:this.viewMode==='archive',
        rowContent:(item:ConversationSummaryUi)=>{this.historyRow(item)},onBack:()=>this.onHistoryBack?.(),onArchiveMode:(archived:boolean)=>this.onArchiveMode?.(archived),
        onSearchChange:(query:string)=>this.controller?.searchHistoryConversations(query),onNew:()=>this.onNewHistoryConversation?.()})
    }else if(this.viewMode==='sidebar'&&this.onCloseSidebar&&this.onOpenHistory&&this.onOpenLocalSearch){
      PangSidebar({controller:this.controller,configured:this.state.appearance.barSlots,groups:this.state.paneGroups,query:this.state.search,onFilter:(text:string)=>this.controller?.searchConversations(text),rowContent:(item:ConversationSummaryUi)=>{this.quickRow(item)},
        onClose:()=>this.onCloseSidebar?.(),onOpenHistory:()=>this.onOpenHistory?.(),onOpenSearch:()=>this.onOpenLocalSearch?.(),onOpenGallery:this.onOpenGallery,
        onOpenSettings:()=>this.controller?.navigate('settings'),
        onNew:()=>{this.controller?.drawer(false);void this.controller?.newConversation();}})
    }else{this.legacyPane()}
  }
  build(){
    Stack({alignContent:Alignment.Bottom}){
      if(this.state.paneSelected?.length){
        ConversationSelectionControls({state:this.state,controller:this.controller,
          onDeleted:(ids:string[])=>this.notifyDeleted(ids),
          onArchived:(archived:boolean,result:ConversationChangeResult)=>this.notifyChange(archived,result)})
      }else{
        this.pane()
      }
      if(this.feedback){this.status(this.feedback)}
      else if(this.deleted.length){this.deleteStatus()}
    }.width('100%').height('100%')
  }
}

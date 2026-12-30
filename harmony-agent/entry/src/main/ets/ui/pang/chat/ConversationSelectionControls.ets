// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ConversationSelectionControls.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ConversationSummary } from '../../../core/conversations';
import { PaneGroupPicker, PaneGroupDialog } from './ConversationGroupDialogs';
import { ConversationChange, ConversationChangeResult, PaneDeleteFeedback } from '../../../core/pang/chat/conversationManagement';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaDialogContent, MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { EtaListDataSource } from '../../eta/components/EtaListDataSource';

@CustomDialog
export struct PaneDeleteDialog {
  controller?:CustomDialogController;
  count:number=0;
  active:boolean=false;
  permanent:boolean=false;
  confirm:()=>Promise<boolean>=async():Promise<boolean>=>false;
  @State private saving:boolean=false;
  @State private failed:boolean=false;
  private async submit():Promise<void>{
    if(this.saving)return;
    this.saving=true;
    const ok=await this.confirm();
    this.saving=false;
    if(ok)this.controller?.close();else this.failed=true;
  }
  @Builder private actions(){
    Column({space:S.Dp8}){
      if(this.failed){Text($r('app.string.conversation_delete_save_failed')).fontSize(F.Body2).fontColor($r('app.color.miuix_error'))}
      MiuixDialogActions({cancelId:'pane-selection-delete-cancel',confirmId:'pane-selection-delete-confirm',
        confirmText:this.active?$r('app.string.conversation_stop_and_delete'):$r('app.string.action_delete'),
        destructive:true,cancelEnabled:!this.saving,confirmEnabled:!this.saving,
        onCancel:():void=>{this.controller?.close();},onConfirm:():void=>{void this.submit();}})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:$r('app.string.eta_delete_count_title',this.count),
      summary:this.permanent?$r('app.string.eta_delete_count_body',this.count):$r('app.string.hig_trash_retention'),content:()=>{this.actions();}})
  }
}
@Component
export struct ConversationSelectionControls {
  @Prop @Watch('refresh') state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  onDeleted:(ids:string[])=>void=()=>{};
  onArchived:(archived:boolean,result:ConversationChangeResult)=>void=()=>{};
  @State private more:boolean=false;
  @State private groups:boolean=false;
  private source:EtaListDataSource<ConversationSummary>=new EtaListDataSource<ConversationSummary>();
  private entries:string='';
  aboutToAppear():void{this.refresh();}
  private refresh():void{
    const rows=this.visible();
    const key=JSON.stringify(rows);
    if(this.entries!==key){this.source.replace(rows);this.entries=key;}
  }
  private visible():ConversationSummary[]{return this.state.conversations.filter(c=>!!c.archived===!!this.state.paneArchived);}
  private ids():string[]{return this.state.paneSelected||[];}
  private selected(id:string):boolean{return this.ids().includes(id);}
  private toggle(id:string):void{
    this.controller?.selectPaneRows(this.selected(id)?this.ids().filter(row=>row!==id):this.ids().concat(id),!!this.state.paneArchived);
  }
  private all():boolean{return this.ids().length===this.source.totalCount();}
  private pinned():boolean{return this.visible().filter(row=>this.selected(row.id)).every(row=>!!row.pinned);}
  private change(kind:ConversationChange,projectId?:string|null):void{
    const notice=this.onArchived;
    this.more=false;
    void this.controller?.changePaneRows(this.ids(),kind,projectId).then(result=>{
      if(result&&(kind==='archive'||kind==='unarchive'))notice(kind==='archive',result);
    });
  }
  private single(rename:boolean):void{
    if(this.ids().length!==1)return;
    const id=this.ids()[0];
    this.more=false;
    this.controller?.selectPaneRows([],false);
    if(rename)this.controller?.requestPaneMutation(id,'rename');
    else void this.controller?.exportConversation(id);
  }
  private createDialog?:CustomDialogController;
  private createGroup():void{
    const owner=this.controller,ids=this.ids().slice();
    if(!owner||!ids.length)return;
    this.more=false;
    this.createDialog=new CustomDialogController({builder:PaneGroupDialog({owner,ids}),
      customStyle:true,onDidDisappear:()=>{this.createDialog=undefined;}});
    this.createDialog.open();
  }
  private deleteDialog?:CustomDialogController;
  aboutToDisappear():void{this.createDialog?.close();this.deleteDialog?.close();}
  private confirmDelete():void{
    const ids=this.ids().slice(),owner=this.controller;
    if(!ids.length||!owner||this.state.busy)return;
    const deleted=this.onDeleted;
    const feedback=new PaneDeleteFeedback(()=>deleted(ids));
    const active=this.visible().some(c=>ids.includes(c.id)&&owner.runtime.active(c.id));
    this.deleteDialog=new CustomDialogController({builder:PaneDeleteDialog({count:ids.length,active,
      confirm:async():Promise<boolean>=>{
        const saved=await owner.deletePaneRows(ids);
        if(saved)feedback.saved();
        return saved;
      }}),customStyle:true,onDidDisappear:()=>{this.deleteDialog=undefined;feedback.dismissed();}});
    this.deleteDialog.open();
  }
  @Builder private extra(){
    Scroll(){
      Column({space:S.Dp8}){
        if(this.groups){
          EtaTextButton({text:$r('app.string.action_back'),onAction:()=>{this.groups=false;}})
          PaneGroupPicker({owner:this.controller,ids:this.ids(),close:()=>{this.more=false;},create:()=>this.createGroup()})
        }else{
          EtaTextButton({controlId:'pane-selection-pin',fill:true,text:this.pinned()?$r('app.string.eta_unpin'):$r('app.string.eta_pin'),
            isEnabled:!this.state.paneArchived,onAction:()=>this.change(this.pinned()?'unpin':'pin')})
          EtaTextButton({controlId:'pane-selection-move',fill:true,text:$r('app.string.eta_move_to_group'),onAction:()=>{this.groups=true;}})
          if(this.ids().length!==1){Text($r('app.string.eta_single_only')).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_secondary'))}
          EtaTextButton({text:$r('app.string.action_rename'),fill:true,isEnabled:this.ids().length===1,onAction:()=>this.single(true)})
          EtaTextButton({text:$r('app.string.action_export'),fill:true,isEnabled:this.ids().length===1&&!!this.controller?.canExportConversation(),onAction:()=>this.single(false)})
        }
      }.width('100%').padding(S.Dp16)
    }.width('100%').flexShrink(1)
  }
  @Builder private marker(item:ConversationSummary){
    Stack(){
      if(this.selected(item.id)){
        Image($r('app.media.ic_rounded_check')).width(S.Dp14).height(S.Dp14).fillColor($r('app.color.miuix_on_primary'))
      }
    }.width(S.Dp20).height(S.Dp20).borderRadius(S.Dp20)
    .backgroundColor(this.selected(item.id)?$r('app.color.miuix_primary'):$r('app.color.eta_transparent'))
    .border({width:this.selected(item.id)?0:1.5,color:$r('app.color.pang_outline_strong')}).accessibilityLevel('no')
  }
  @Builder private header(){
    Row({space:S.Dp8}){
      Button({type:ButtonType.Normal}){
        Image($r('app.media.ic_rounded_close')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
      }.width(S.Dp44).height(S.Dp44).backgroundColor($r('app.color.eta_transparent')).id('pane-selection-cancel')
        .accessibilityText($r('app.string.action_cancel')).onClick(()=>this.controller?.selectPaneRows([],false))
      Text($r('app.string.eta_selection_count',this.ids().length)).id('pane-selection-count')
        .fontSize(F.Headline1).fontColor($r('app.color.pang_text_primary')).layoutWeight(1).textAlign(TextAlign.Center)
      EtaTextButton({controlId:'pane-selection-all',text:this.all()?$r('app.string.eta_deselect_all'):$r('app.string.eta_select_all'),
        onAction:()=>this.controller?.selectPaneRows(this.all()?[]:this.visible().map(row=>row.id),!!this.state.paneArchived)})
    }.constraintSize({minHeight:S.Dp56}).padding({left:S.Dp8,right:S.Dp8}).width('100%')
  }
  @Builder private footer(){
    Row({space:S.Dp8}){
      EtaTextButton({controlId:'pane-selection-archive',fill:true,text:this.state.paneArchived?$r('app.string.eta_unarchive'):$r('app.string.eta_archive'),
        onAction:()=>this.change(this.state.paneArchived?'unarchive':'archive')}).layoutWeight(1)
      EtaTextButton({controlId:'pane-selection-delete',fill:true,destructive:true,text:$r('app.string.action_delete'),onAction:()=>this.confirmDelete()}).layoutWeight(1)
      Button({type:ButtonType.Normal}){
        Image($r('app.media.ic_rounded_more_horiz')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
      }.id('pane-selection-more').width(S.Dp44).height(S.Dp44).accessibilityText($r('app.string.eta_more'))
        .backgroundColor($r('app.color.eta_transparent')).onClick(()=>{this.groups=false;this.more=true;})
        .bindSheet(this.more,this.extra,{height:SheetSize.FIT_CONTENT,showClose:false,dragBar:true,onDisappear:()=>{this.more=false;}})
    }.width('100%').constraintSize({minHeight:S.Dp64}).padding({left:S.Dp8,right:S.Dp8,top:S.Dp10,bottom:S.Dp10})
  }
  build(){
    Column(){
      this.header()
      List(){
        LazyForEach(this.source,(item:ConversationSummary)=>{
          ListItem(){
            Row({space:S.Dp12}){
              this.marker(item)
              Text(item.title||item.preview).fontSize(F.Body1).fontColor($r('app.color.pang_text_primary'))
                .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
            }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp16,right:S.Dp16})
              .accessibilityChecked(this.selected(item.id)).onClick(()=>this.toggle(item.id))
          }
        },(item:ConversationSummary)=>item.id)
      }.width('100%').layoutWeight(1)
      if(this.state.error){Text(this.state.error).fontSize(F.Footnote1).fontColor($r('app.color.miuix_error'))}
      this.footer()
    }.width('100%').height('100%').enabled(!this.state.busy).backgroundColor($r('app.color.pang_surface'))
  }
}

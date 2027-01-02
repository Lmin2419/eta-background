// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ConversationGroupDialogs.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { LocalProject, GroupNameError, groupNameError, sameLocalProjectDeletionTarget, LocalProjectDeletionTarget, LocalProjectOrderTarget, LocalProjectMoveDirection } from '../../../core/eta/presentation/localProjects';
import { projectDirectoryLabel } from '../../../core/pang/library/projectDirectory';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { PangSpacing as P, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaDialogContent, MiuixDialogActions } from '../../eta/components/EtaDialogs';

@CustomDialog
export struct PaneGroupDialog {
  controller?:CustomDialogController;
  owner:FoundationController|undefined=undefined;
  ids:string[]=[];
  group?:LocalProject;
  deletion?:LocalProjectDeletionTarget;
  @State private name:string='';
  @State private error:GroupNameError='';
  @State private saving:boolean=false;
  aboutToAppear():void{this.name=this.group?.name||'';}
  private async submit():Promise<void>{
    const owner=this.owner;
    if(!owner||this.saving)return;
    if(!this.deletion){
      this.error=groupNameError(owner.ports.chats.projectChoices(),this.name,this.group?.id);
      if(this.error)return;
    }
    this.saving=true;
    const ok=this.deletion?await owner.removePaneGroup(this.deletion):await owner.savePaneGroup(this.name,this.group?.id||null,this.ids);
    this.saving=false;
    if(ok)this.controller?.close();else this.error='invalid';
  }
  private problem():Resource{
    if(this.error==='long')return $r('app.string.eta_group_name_long');
    if(this.error==='duplicate')return $r('app.string.eta_group_name_duplicate');
    if(this.error==='empty')return $r('app.string.eta_group_name_empty');
    return $r('app.string.conversation_delete_save_failed');
  }
  @Builder private body(){
    Column({space:S.Dp16}){
      if(!this.deletion){
        TextInput({text:this.name,placeholder:$r('app.string.eta_group_name')}).id('pane-group-name')
          .fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
          .backgroundColor($r('app.color.miuix_surface_container_high')).enabled(!this.saving)
          .onChange((value:string)=>{this.name=value;this.error='';})
      }
      if(this.error){Text(this.problem()).id('pane-group-error').fontSize(F.Body2).fontColor($r('app.color.miuix_error'))}
      MiuixDialogActions({cancelId:'pane-group-cancel',confirmId:'pane-group-confirm',destructive:!!this.deletion,
        confirmText:this.deletion?$r('app.string.action_delete'):$r('app.string.action_save'),
        cancelEnabled:!this.saving,confirmEnabled:!this.saving,
        onCancel:():void=>{this.controller?.close();},onConfirm:():void=>{void this.submit();}})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:this.deletion?$r('app.string.eta_delete_group'):
      this.group?$r('app.string.eta_rename_group'):$r('app.string.eta_new_group'),
      summary:this.deletion?$r('app.plural.eta_delete_group_body',this.deletion.count,this.deletion.count):'',content:()=>{this.body();}})
  }
}

@Component
export struct PaneGroupPicker {
  owner:FoundationController|undefined=undefined;
  @Prop ids:string[]=[];
  close:()=>void=()=>{};
  create:()=>void=()=>{};
  private counts:Map<string,number>=new Map<string,number>();
  private grouped:boolean=false;
  aboutToAppear():void{
    const rows=this.owner?.ports.chats.list()||[],picks=new Set(this.ids);
    for(const row of rows){
      if(!row.projectId)continue;
      if(picks.has(row.id))this.grouped=true;
      this.counts.set(row.projectId,(this.counts.get(row.projectId)||0)+1);
    }
  }
  private choose(id:string|null):void{
    const ids=this.ids.slice();
    this.close();
    void this.owner?.changePaneRows(ids,'move',id);
  }
  build(){
    Column(){
      Text($r('app.string.eta_move_to_group')).fontSize(F.Body1).fontWeight(600).fontColor($r('app.color.miuix_on_surface'))
      ForEach(this.owner?.ports.chats.projectChoices()||[],(group:LocalProject)=>{
        EtaArrowPreference({controlId:'pane-group-pick-'+group.id,
          title:$r('app.string.eta_group_count',group.name,this.counts.get(group.id)||0),onAction:()=>this.choose(group.id)})
      },(group:LocalProject)=>group.id)
      EtaArrowPreference({controlId:'pane-group-create',title:$r('app.string.eta_new_group'),onAction:()=>this.create()})
      if(this.grouped){
        EtaArrowPreference({controlId:'pane-group-unassign',title:$r('app.string.eta_remove_from_group'),onAction:()=>this.choose(null)})
      }
    }.width('100%')
  }
}

@Component
export struct PaneGroupHeader {
  owner:FoundationController|undefined=undefined;
  @Prop group:LocalProject={name:'',id:'',createdAt:0,updatedAt:0};
  @Prop count:number=0;
  @State private open:boolean=false;
  @State private dialogFailed:boolean=false;
  private pendingAction?:()=>void;
  private dialog?:CustomDialogController;
  private order?:LocalProjectOrderTarget;
  aboutToDisappear():void{this.pendingAction=undefined;this.dialog?.close();}
  private menu():void{
    if(this.pendingAction||this.dialog||this.open)return;
    const order=this.owner?.ports.chats.groupOrderTarget(this.group.id);
    if(!order)return;
    this.order=order;this.dialogFailed=false;this.open=true;
  }
  private canMove(direction:LocalProjectMoveDirection):boolean{
    if(!this.order)return false;
    const index=this.order.orderedIds.indexOf(this.group.id);
    return index>=0&&index+direction>=0&&index+direction<this.order.orderedIds.length;
  }
  private move(direction:LocalProjectMoveDirection):void{
    if(!this.open||this.pendingAction||!this.order||!this.canMove(direction))return;
    this.open=false;
    void this.owner?.reorderPaneGroup(this.order,direction);
  }
  private afterClose(action:()=>void):void{
    if(!this.open||this.pendingAction||this.dialog)return;
    this.pendingAction=action;
    this.open=false;
  }
  private finishOptions():void{
    const action=this.pendingAction;
    this.pendingAction=undefined;
    action?.();
  }
  private edit(remove:boolean):void{
    const owner=this.owner,group=this.group;
    if(!owner)return;
    const id=group.id,createdAt=group.createdAt,updatedAt=group.updatedAt;
    const target=remove?owner.ports.chats.groupDeletionTarget(id):undefined;
    if(remove&&!target){this.open=false;this.dialogFailed=true;return;}
    this.afterClose(()=>{
      if(owner!==this.owner||id!==this.group.id)return;
      const current=owner.ports.chats.projectChoices().find(p=>p.id===id);
      const latest=target?owner.ports.chats.groupDeletionTarget(id):undefined;
      if(!current||current.createdAt!==createdAt||current.updatedAt!==updatedAt||
        (target&&(!latest||!sameLocalProjectDeletionTarget(target,latest)))){
        this.dialogFailed=true;
        return;
      }
      try{
        this.dialog=new CustomDialogController({builder:PaneGroupDialog({owner,group:current,deletion:target||undefined}),
          customStyle:true,onDidDisappear:()=>{this.dialog=undefined;}});
        this.dialog.open();
      }catch(_){
        this.dialog=undefined;
        this.dialogFailed=true;
        owner.log('ui','chat.group.dialog.open');
      }
    });
  }
  private selectGroup(edit:boolean):void{
    const owner=this.owner,id=this.group.id;
    this.afterClose(()=>{
      if(!owner||owner!==this.owner||id!==this.group.id)return;
      if(edit)owner.editPaneGroup(id);
      else void owner.startPaneGroupChat(id);
    });
  }
  private directory():string{return this.group.directory?projectDirectoryLabel(this.group.directory):'';}
  @Builder private options(){
    Scroll(){
      Column(){
        Text(this.group.name).fontSize(F.Body1).fontWeight(600).fontColor($r('app.color.miuix_on_surface'))
        EtaArrowPreference({controlId:'pane-group-new-chat',title:$r('app.string.project_new_chat_desc',this.group.name),
          onAction:()=>this.selectGroup(false)})
        EtaArrowPreference({controlId:'pane-group-edit',title:$r('app.string.project_edit'),summary:this.directory(),
          onAction:()=>this.selectGroup(true)})
        EtaArrowPreference({controlId:'pane-group-rename',title:$r('app.string.eta_rename_group'),onAction:()=>this.edit(false)})
        EtaArrowPreference({controlId:'pane-group-up',title:$r('app.string.eta_move_group_up'),isEnabled:this.canMove(-1),onAction:()=>this.move(-1)})
        EtaArrowPreference({controlId:'pane-group-down',title:$r('app.string.eta_move_group_down'),isEnabled:this.canMove(1),onAction:()=>this.move(1)})
        EtaArrowPreference({controlId:'pane-group-remove',title:$r('app.string.eta_delete_group'),onAction:()=>this.edit(true)})
      }.width('100%').padding({top:S.Dp16,bottom:S.Dp24})
    }.width('100%')
  }
  build(){
    Row({space:S.Dp8}){
      Column(){
        Text($r('app.string.eta_group_count',this.group.name,this.count)).fontSize(T.Footnote)
          .fontColor($r('app.color.pang_text_secondary')).width('100%')
        if(this.dialogFailed){
          Text($r('app.string.pane_group_unavailable')).id('pane-group-unavailable')
            .fontSize(T.Footnote).width('100%').fontColor($r('app.color.pang_danger'))
        }
        if(this.directory()){Text(this.directory()).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_secondary')).width('100%')}
      }.layoutWeight(1)
      Image($r('app.media.ic_rounded_chevron_right')).rotate({angle:this.group.collapsed?0:90})
        .width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_secondary'))
    }.width('100%').constraintSize({minHeight:S.Dp44}).padding({left:P.Md,right:P.Md})
      .id('pane-project-'+this.group.id)
      .accessibilityDescription(this.group.collapsed?$r('app.string.eta_group_collapsed'):$r('app.string.eta_group_expanded'))
      .onClick(()=>{void this.owner?.togglePaneGroup(this.group.id);})
      .gesture(LongPressGesture().onAction(()=>{this.menu();}))
      .bindSheet($$this.open,this.options(),{height:SheetSize.FIT_CONTENT,showClose:false,onDisappear:()=>this.finishOptions()})
  }
}

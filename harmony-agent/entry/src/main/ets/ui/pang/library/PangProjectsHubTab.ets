// Android ProjectsHubTab.kt @ bc970716, project metadata and guidance.
import { common } from '@kit.AbilityKit';
import { EtaConversations } from '../../../platform/EtaConversations';
import { PaneDateContext, conversationTimeLabel } from '../../../core/eta/conversationDrawer';
import { ProjectDirectory, projectDirectoryLabel } from '../../../core/pang/library/projectDirectory';
import { ConversationDocument } from '../../../core/conversations';
import { LocalProjectDeletionTarget,LocalProjectMoveDirection,LocalProjectOrderTarget,localProjectDeletionTarget,localProjectOrderTarget,projectOrderAfterMove } from '../../../core/eta/presentation/localProjects';
import { ProjectHubCard,ProjectHubChat,ProjectHubManagementChat,projectHubCards,projectHubManagementChats,projectHubVisibleRows } from '../../../core/pang/library/projectHub';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
@Component
export struct PangProjectsHubTab {
  takeProjectEditor:()=>string=()=>'';
  returnToChat:()=>void=()=>{};
  private fromChat:boolean=false;
  readSnapshot:()=>ConversationDocument|null=()=>null;
  folders:ProjectDirectory|undefined=undefined;
  onCreate:(name:string,guidance:string,uri:string)=>Promise<boolean>=async (_name:string)=>false;
  onRename:(id:string,name:string,guidance:string,uri:string)=>Promise<boolean>=async (_id:string,_name:string)=>false;
  onMove:(id:string,projectId:string|null)=>Promise<boolean>=async (_id:string,_projectId:string|null)=>false;
  @Prop deletionAvailable:boolean=false;
  onDelete:(target:LocalProjectDeletionTarget)=>Promise<boolean>=async (_target:LocalProjectDeletionTarget)=>false;
  @Prop reorderAvailable:boolean=false;
  onReorder:(target:LocalProjectOrderTarget,direction:LocalProjectMoveDirection)=>Promise<boolean>=async (_target:LocalProjectOrderTarget,_direction:LocalProjectMoveDirection)=>false;
  onOpenSource:(id:string)=>Promise<boolean>=async (_id:string)=>false;
  @Prop newChatAvailable:boolean=false;
  onNewConversationInProject:(id:string)=>Promise<boolean>=async (_id:string)=>false;
  @State private cards:ProjectHubCard[]=[];
  @State private chats:ProjectHubManagementChat[]=[];
  @State private expanded:string[]=[];
  @State private available:boolean=false;
  @State private failed:boolean=false;
  @State private busy:boolean=false;
  @State private sheetVisible:boolean=false;
  @State private sheetMode:string='';
  @State private deleteTarget:LocalProjectDeletionTarget|null=null;
  @State private orderTarget:LocalProjectOrderTarget|null=null;
  @State private activeId:string='';
  @State private guidance:string='';
  @State private uri:string='';
  @State private bound:boolean=false;
  @State private folderError:boolean=false;
  @State private pickerError:boolean=false;
  @State private pickerCancelled:boolean=false;
  @State private guideName:string='';
  private operation:number=0;
  private choosingFolder:boolean=false;
  private folderReturnedAt:number=0;
  private dismissFolderSheet(action:DismissSheetAction):void{
    if(action.reason===DismissReason.PRESS_BACK&&this.sheetMode==='editor'){
      if(this.choosingFolder)return;
      // The same Back key can arrive at the sheet just after the file
      // picker's cancellation callback. Consume only that trailing event.
      const elapsed=Date.now()-this.folderReturnedAt;
      if(this.folderReturnedAt>0&&elapsed>=0&&elapsed<250){
        this.folderReturnedAt=0;
        return;
      }
    }
    this.folderReturnedAt=0;
    action.dismiss();
  }
  private folder(uri:string):void{
    this.choosingFolder=false;this.folderReturnedAt=0;
    this.operation++;this.uri=uri;this.bound=!!uri;
    this.folderError=false;this.pickerError=false;this.pickerCancelled=false;this.guideName='';
  }
  private async editFolder():Promise<void>{
    this.sheetMode='editor';
    if(!this.uri||!this.folders)return;
    const token=this.operation;
    try{
      const guide=await this.folders.load(this.uri);
      if(token===this.operation)this.guideName=guide?.name||'';
    }catch(_){if(token===this.operation)this.folderError=true;}
  }
  private async chooseFolder():Promise<void>{
    if(this.busy||!this.folders)return;
    const token=++this.operation;
    this.busy=true;this.pickerError=false;this.pickerCancelled=false;
    this.choosingFolder=true;this.folderReturnedAt=0;
    try{
      const choice=await this.folders.choose(this.folderError?'':this.uri);
      if(token!==this.operation||!this.sheetVisible||this.sheetMode!=='editor')return;
      if(!choice){this.pickerCancelled=true;return;}
      this.uri=choice;this.guideName='';this.folderError=false;
    }catch(_){if(token===this.operation)this.pickerError=true;}
    finally{
      if(token===this.operation){
        this.choosingFolder=false;
        if(this.pickerError||this.pickerCancelled)this.folderReturnedAt=Date.now();
        this.busy=false;
      }
    }
  }

  @State private name:string='';
  private generation:number=0;
  aboutToAppear():void{
    this.generation++;this.busy=false;this.refresh();
    const requested=this.takeProjectEditor(),target=this.cards.find(card=>card.id===requested);
    if(target){this.fromChat=true;this.showMenu(target);void this.editFolder();}
  }
  private finishSheet():void{
    if(this.fromChat){this.fromChat=false;this.returnToChat();}
  }
  aboutToDisappear():void{this.fromChat=false;this.folder('');this.generation++;this.cards=[];this.chats=[];this.expanded=[];this.sheetVisible=false;this.sheetMode='';this.activeId='';this.name='';this.guidance='';this.deleteTarget=null;this.orderTarget=null;}
  private dates:PaneDateContext|undefined=undefined;
  private timeLabel(row:ProjectHubChat):ResourceStr{
    if(row.running)return $r('app.string.time_now');
    if(row.updatedAt<=0)return $r('app.string.time_recent');
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      if(!this.dates&&context)this.dates=new EtaConversations(context).dateContext();
      if(this.dates){
        const label=conversationTimeLabel(row.updatedAt,this.dates);
        if(label)return label;
      }
    }catch(_){}
    // Device locale services may be unavailable while the host is attaching.
    const date=new Date(row.updatedAt);
    return String(date.getHours()).padStart(2,'0')+':'+String(date.getMinutes()).padStart(2,'0');
  }
  private refresh():void{
    this.dates=undefined;
    const d=this.readSnapshot();this.available=d!==null;this.cards=d?projectHubCards(d):[];this.chats=d?projectHubManagementChats(d):[];
    this.expanded=this.expanded.filter(id=>this.cards.some(c=>c.id===id));
  }
  private toggle(id:string):void{this.expanded=this.expanded.includes(id)?this.expanded.filter(item=>item!==id):this.expanded.concat([id]);}
  private showCreate():void{if(!this.available||this.busy)return;this.folder('');this.activeId='';this.name='';this.guidance='';this.orderTarget=null;this.failed=false;this.sheetMode='editor';this.sheetVisible=true;}
  private showMenu(card:ProjectHubCard):void{
    if(this.busy)return;this.activeId=card.id;this.name=card.name;
    const project=this.readSnapshot()?.projects?.find(p=>p.id===card.id);
    this.folder(project?.directory||'');this.guidance=project?.instructions||'';this.failed=false;this.sheetMode='menu';this.sheetVisible=true;
    const document=this.readSnapshot(),target=document?localProjectOrderTarget(document,card.id):null;
    // Only enable order changes for the actual order the user sees, never a newer hidden list.
    this.orderTarget=target&&target.name===card.name&&target.orderedIds.length===this.cards.length&&
      this.cards.every((visible,index)=>visible.id===target.orderedIds[index])?target:null;
  }
  private cancelSheet():void{if(this.busy)return;this.folder('');this.sheetVisible=false;this.sheetMode='';this.activeId='';this.name='';this.guidance='';this.deleteTarget=null;this.orderTarget=null;this.failed=false;}
  private validName():boolean{return this.name.trim().length>0&&this.name.trim().length<=80;}
  private async perform(action:()=>Promise<boolean>,close:boolean):Promise<void>{
    if(this.busy||!this.available)return; const generation=this.generation;
    this.busy=true;this.failed=false;
    try{const ok=await action();if(generation!==this.generation)return;this.failed=!ok;if(ok){this.refresh();if(close){this.sheetVisible=false;this.sheetMode='';this.activeId='';this.name='';this.guidance='';this.deleteTarget=null;this.orderTarget=null;}}}
    catch(_){if(generation===this.generation)this.failed=true;}
    finally{if(generation===this.generation)this.busy=false;}
  }
  private canReorder(direction:LocalProjectMoveDirection):boolean{
    const target=this.orderTarget;
    return this.reorderAvailable&&!this.busy&&this.sheetMode==='menu'&&!!target&&target.id===this.activeId&&projectOrderAfterMove(target,direction)!==null;
  }
  private reorder(direction:LocalProjectMoveDirection):void{
    const target=this.orderTarget;
    if(!target||!this.canReorder(direction))return;
    void this.perform(()=>this.onReorder(target,direction),true);
  }
  private showDelete():void{
    if(this.busy||!this.deletionAvailable||this.sheetMode!=='menu')return;
    const document=this.readSnapshot();
    const target=document?localProjectDeletionTarget(document,this.activeId):null;
    if(!target){this.failed=true;return;}
    this.deleteTarget=target;this.failed=false;this.sheetMode='delete';
  }
  private confirmDelete():void{
    const target=this.deleteTarget;
    if(this.busy||!this.deletionAvailable||this.sheetMode!=='delete'||!target||target.id!==this.activeId)return;
    void this.perform(()=>this.onDelete(target),true);
  }
  private saveProject():void{
    if(!this.validName()||this.busy)return;
    if(this.bound&&(!this.uri||this.folderError)){this.folderError=true;return;}
    const id=this.activeId,name=this.name.trim(),uri=this.bound?this.uri:'';
    void this.perform(()=>id?this.onRename(id,name,this.guidance,uri):this.onCreate(name,this.guidance,uri),true);
  }
  private moveChat(chat:ProjectHubChat):void{if(chat.running||this.busy||!this.cards.some(c=>c.id===this.activeId))return;const id=this.activeId;void this.perform(()=>this.onMove(chat.id,chat.projectId===id?null:id),false);}
  private openManagementChat(chat:ProjectHubManagementChat):void{if(this.busy||chat.projectId!==this.activeId||!this.cards.some(c=>c.id===this.activeId))return;void this.perform(()=>this.onOpenSource(chat.id),true);}
  private countText(count:number):ResourceStr{
    // Official Previewer can return an empty string without throwing (actual tree rect 0,0,0,0).
    // Keep the native locale plural when it produces text; fallback uses the exact pinned Android quantities.
    try{const value=this.getUIContext().getHostContext()!.resourceManager.getIntPluralStringValueSync($r('app.plural.project_conversation_count').id,count,count);if(typeof value==='string'&&value.trim().length>0)return value;}catch(_){}
    return count===1?$r('app.string.project_conversation_count_fallback_one',count):$r('app.string.project_conversation_count_fallback_other',count);
  }
  @Builder private circle(icon:Resource,raised:boolean){
    Row(){
      Image(icon).width(raised?22:20).height(raised?22:20).fillColor($r('app.color.pang_text_primary'))
    }.width(S.Huge).height(S.Huge).justifyContent(FlexAlign.Center).borderRadius(S.Xl)
      .backgroundColor(raised?$r('app.color.pang_surface_raised'):$r('app.color.pang_bar_button_fill'))
      .border({width:raised?0.5:0,color:$r('app.color.pang_outline')})
  }
  @Builder private titleRow(){Row(){Text($r('app.string.hub_tab_projects')).fontSize(T.Title2).fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      Button({type:ButtonType.Circle}){this.circle($r('app.media.pang_symbol_add'),true)}
          .width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.project_create')).id('project-hub-create').enabled(this.available&&!this.busy).onClick(()=>{this.showCreate()})
    }.width('100%').padding({left:4})}
  @Builder private empty(){Column({space:8}){
      Row(){Image($r('app.media.pang_symbol_folder')).width(26).height(26).fillColor($r('app.color.pang_text_secondary'))}.width(56).height(56).justifyContent(FlexAlign.Center).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
      Text($r('app.string.projects_empty_title')).fontSize(T.Headline).lineHeight(T.HeadlineLineHeight+'fp').fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.projects_empty_hint')).id('project-hub-hint').fontSize(T.Subhead).lineHeight(T.SubheadLineHeight+'fp').fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
      Button($r('app.string.project_create')).margin({top:4}).fontSize(T.Body).backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button')).constraintSize({minHeight:44}).padding({left:16,right:16}).id('project-hub-empty-create').enabled(this.available&&!this.busy).onClick(()=>{this.showCreate()})
    }.width('100%').padding({top:48,left:24,right:24})}
  @Builder private chatRow(row:ProjectHubChat){
    Row({space:S.Sm}){
      Text(row.title).fontSize(T.Body).lineHeight(T.BodyLineHeight+'fp').fontColor($r('app.color.pang_text_primary'))
        .layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      Text(this.timeLabel(row)).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
        .fontColor($r('app.color.pang_text_tertiary')).id('project-hub-time-'+row.id)
    }.width('100%').constraintSize({minHeight:44}).padding({left:62,right:16,top:8,bottom:8})
      .id('project-hub-chat-'+row.id).onClick(()=>{if(!this.busy)void this.perform(()=>this.onOpenSource(row.id),false);})
  }
  @Builder private card(card:ProjectHubCard){Column(){
      Row(){
        Row(){Image($r('app.media.pang_symbol_folder')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))}
          .width(36).height(36).justifyContent(FlexAlign.Center).backgroundColor($r('app.color.pang_surface_sunken'))
          .borderRadius(R.Md).margin({right:S.Md})
        Column(){
          Text(card.name).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp').fontColor($r('app.color.pang_text_primary'))
            .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%').id('project-hub-title-'+card.id)
          if(card.directory){
            Text(){
              Span(this.countText(card.count))
              Span(' · '+projectDirectoryLabel(card.directory))
            }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontColor($r('app.color.pang_text_secondary'))
              .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%').id('project-hub-path-'+card.id)
          }else{
            Text(this.countText(card.count)).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
              .fontColor($r('app.color.pang_text_secondary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
          }
        }.layoutWeight(1).alignItems(HorizontalAlign.Start)
        if(this.newChatAvailable){Button({type:ButtonType.Circle}){this.circle($r('app.media.pang_symbol_edit_square'),false)}
          .width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.project_new_chat_desc',card.name)).enabled(!this.busy).id('project-hub-new-'+card.id).onClick(()=>{void this.perform(()=>this.onNewConversationInProject(card.id),false);})}
        Button({type:ButtonType.Circle}){this.circle($r('app.media.pang_symbol_more_horiz'),false)}
          .width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.projects_more_actions',card.name)).enabled(!this.busy).id('project-hub-menu-'+card.id).onClick(()=>{this.showMenu(card)})
      }.width('100%').padding({left:14,right:4,top:6,bottom:6})
      if(card.rows.length===0){Text($r('app.string.project_empty_topic_hint')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:62,right:16,bottom:14})}
      else{ForEach(projectHubVisibleRows(card,this.expanded.includes(card.id)),(row:ProjectHubChat)=>{this.chatRow(row)},(row:ProjectHubChat)=>row.id)
        if(card.rows.length>3){Text(this.expanded.includes(card.id)?$r('app.string.project_show_less'):$r('app.string.projects_show_all',card.rows.length)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%').constraintSize({minHeight:44}).lineHeight(T.FootnoteLineHeight+'fp').padding({left:62,right:16,top:12,bottom:12}).id('project-hub-expand-'+card.id).onClick(()=>{this.toggle(card.id)})}else{Blank().height(6)}}
    }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Md).id('project-card-'+card.id)}
  @Builder private segment(local:boolean){
    Button(local?$r('app.string.project_working_dir_local'):$r('app.string.project_working_dir_none_short'))
      .layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget}).fontSize(T.Subhead)
      .fontColor($r('app.color.pang_text_primary'))
      .backgroundColor(this.bound===local?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
      .borderRadius(R.Sm).enabled(!this.busy).id(local?'project-directory-bind':'project-directory-clear')
      .onClick(()=>{this.bound=local;this.failed=false;this.pickerError=false;this.pickerCancelled=false;if(!local)this.operation++;})
  }
  @Builder private directoryFields(){
    Column({space:S.Xs}){
      Text($r('app.string.project_working_dir_label')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        .width('100%').padding({left:S.Lg,bottom:S.Xxs})
      Row(){this.segment(false);this.segment(true)}.width('100%').padding(S.Xxs)
        .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md)
      Text(this.bound?$r('app.string.project_working_dir_hint'):$r('app.string.project_working_dir_none_hint')).id('project-directory-purpose')
        .width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        .padding({left:S.Lg,right:S.Lg,top:S.Xxs})
      if(this.bound){
        Button({type:ButtonType.Normal}){
          Row({space:S.Sm}){
            Text($r('app.string.shared_folders_path_label')).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
            Text(this.uri?projectDirectoryLabel(this.uri):$r('app.string.directory_shortcut_system_picker'))
              .layoutWeight(1).textAlign(TextAlign.End).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).id('project-directory-path')
            Image($r('app.media.pang_symbol_folder')).width(S.Xxl).height(S.Xxl).fillColor($r('app.color.pang_text_secondary'))
          }.width('100%')
        }.width('100%').constraintSize({minHeight:S.MinTouchTarget}).padding({left:S.Lg,right:S.Lg})
          .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Md)
          .enabled(!this.busy).id('project-directory-picker').accessibilityText($r('app.string.project_working_dir_browse_local'))
          .onClick(()=>{void this.chooseFolder();})
        if(this.pickerError){
          Text(){Span($r('app.string.shared_folders_browse_unavailable'));Span($r('app.string.project_picker_unavailable'))}.fontSize(T.Footnote).fontColor($r('app.color.pang_danger')).width('100%').id('project-directory-error')
        }else if(this.folderError){
          Text(this.uri?$r('app.string.project_folder_grant_lost'):$r('app.string.project_directory_required'))
            .fontSize(T.Footnote).fontColor($r('app.color.pang_danger')).width('100%').id('project-directory-error')
        }else if(this.pickerCancelled){
          Text($r('app.string.project_picker_cancelled')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%').id('project-directory-cancelled')
        }else if(this.guideName){
          Text($r('app.string.project_hub_guide_detected',this.guideName)).fontSize(T.Footnote)
            .fontColor($r('app.color.pang_text_secondary')).id('project-directory-guide').width('100%')
        }
      }
    }.width('100%')
  }
  @Builder private editor(){
    Text(this.activeId?$r('app.string.project_edit'):$r('app.string.project_create')).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
    Text($r('app.string.project_name_label')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
    TextInput({text:this.name,placeholder:$r('app.string.project_name_placeholder')}).accessibilityText($r('app.string.project_name_placeholder')).fontSize(T.Body).constraintSize({minHeight:48}).maxLength(this.activeId?Math.max(20,this.name.length):20).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Md).id('project-hub-name').enabled(!this.busy).onChange((v:string)=>{this.name=v;})
    if(this.folders){this.directoryFields()}
    Text($r('app.string.project_instructions_label')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
    TextArea({text:this.guidance,placeholder:$r('app.string.project_instructions_placeholder')}).accessibilityText($r('app.string.project_instructions_label'))
      .fontSize(T.Body).constraintSize({minHeight:72,maxHeight:128}).maxLength(16000).backgroundColor($r('app.color.pang_surface'))
      .borderRadius(R.Md).id('project-hub-instructions').enabled(!this.busy).onChange((value:string)=>{this.guidance=value;})
    Text(this.folders?$r('app.string.project_instructions_hint'):$r('app.string.project_working_dir_none_hint')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
    Button(this.activeId?$r('app.string.action_save'):$r('app.string.project_create_confirm')).fontSize(T.Body).height(48).width('100%').fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).enabled(this.validName()&&!this.busy).id('project-hub-save').onClick(()=>{this.saveProject()})
  }
  @Builder private sheetContent(){Scroll(){Column({space:12}){
      if(this.sheetMode==='editor'){this.editor()}
      else if(this.sheetMode==='menu'){
        Text(this.name).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        Button($r('app.string.project_edit')).width('100%').height(48).backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_primary')).enabled(!this.busy).id('project-hub-edit').onClick(()=>{void this.editFolder();})
        Button($r('app.string.project_move_action')).width('100%').height(48).backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_primary')).enabled(!this.busy).id('project-hub-move').onClick(()=>{this.sheetMode='move'})
        if(this.reorderAvailable){
          Button($r('app.string.eta_move_group_up')).width('100%').height(48).backgroundColor($r('app.color.pang_surface')).fontColor(this.canReorder(-1)?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary')).enabled(this.canReorder(-1)).id('project-hub-move-up').onClick(()=>{this.reorder(-1)})
          Button($r('app.string.eta_move_group_down')).width('100%').height(48).backgroundColor($r('app.color.pang_surface')).fontColor(this.canReorder(1)?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary')).enabled(this.canReorder(1)).id('project-hub-move-down').onClick(()=>{this.reorder(1)})
        }
        if(this.deletionAvailable){Button($r('app.string.eta_delete_group')).width('100%').height(48).backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_danger')).enabled(!this.busy).id('project-hub-delete').onClick(()=>{this.showDelete()})}
      }else if(this.sheetMode==='delete'&&this.deleteTarget){
        Text($r('app.string.project_delete_confirm_title',this.deleteTarget.name)).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).id('project-hub-delete-title')
        Text($r('app.plural.eta_delete_group_body',this.deleteTarget.count,this.deleteTarget.count)).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        Text($r('app.string.project_delete_confirm_message')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
        Button($r('app.string.action_delete')).width('100%').height(48).backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_danger')).enabled(!this.busy).id('project-hub-delete-confirm').onClick(()=>{this.confirmDelete()})
      }else if(this.sheetMode==='move'){
        Text($r('app.string.project_move_sheet_title')).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        ForEach(this.chats,(row:ProjectHubManagementChat)=>{Column({space:6}){
          Text(row.title).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%').maxLines(2)
          Text(row.projectId?(this.cards.find(c=>c.id===row.projectId)?.name||''):$r('app.string.pang_project_unassigned')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
          if(row.archived){Text($r('app.string.pang_conversation_archived')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')}
          if(row.projectId===this.activeId){Button($r('app.string.pang_project_open')).width('100%').constraintSize({minHeight:48}).fontSize(T.Footnote).backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_primary')).enabled(!this.busy).id('project-hub-open-'+row.id).onClick(()=>{this.openManagementChat(row)})}
          Button(row.projectId===this.activeId?$r('app.string.project_remove_action'):$r('app.string.project_move_action')).width('100%').constraintSize({minHeight:48}).fontSize(T.Footnote).backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_primary')).enabled(!row.running&&!this.busy).id('project-hub-move-'+row.id).onClick(()=>{this.moveChat(row)})
        }.width('100%').padding(8).alignItems(HorizontalAlign.Start).id('project-hub-management-'+row.id)},(row:ProjectHubManagementChat)=>row.id+'-'+(row.projectId||'')+'-'+String(row.archived))}
      if(this.failed){Text(this.sheetMode==='delete'?$r('app.string.project_delete_failed'):$r('app.string.project_save_failed')).fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))}
      Button($r('app.string.action_cancel')).constraintSize({minHeight:48}).width('100%').backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_secondary')).enabled(!this.busy).id('project-hub-cancel').onClick(()=>{this.cancelSheet()})
    }.width('100%').alignItems(HorizontalAlign.Start).padding(16)}.width('100%')}
  build(){Scroll(){Column({space:12}){this.titleRow();if(!this.available){Text($r('app.string.pang_project_unavailable')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))}else if(this.cards.length===0){this.empty()}else{ForEach(this.cards,(card:ProjectHubCard)=>{this.card(card)},(card:ProjectHubCard)=>JSON.stringify(card))}
    if(this.failed&&!this.sheetVisible){Text($r('app.string.project_save_failed')).fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))}
    }.width('100%').alignItems(HorizontalAlign.Start).padding({left:16,right:16,top:8,bottom:24})}.width('100%').height('100%').align(Alignment.Top).backgroundColor($r('app.color.pang_grouped_canvas')).bindSheet($$this.sheetVisible,this.sheetContent,{height:SheetSize.FIT_CONTENT,showClose:false,
        onWillDismiss:(action:DismissSheetAction)=>this.dismissFolderSheet(action),onDisappear:()=>this.finishSheet(),backgroundColor:$r('app.color.pang_grouped_canvas')})}
}

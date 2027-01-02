// Ported from ui/screens/tasks/CommonTasksScreen.kt and TaskParameterDialog.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { homeSpacing, homeTextLength } from '../../../core/pang/shell/homeType50';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { FoundationController } from '../../../core/foundation/controller';
import { SavedTaskLink,SavedTask,TaskTemplate,SavedTaskSnapshot,emptySavedTasks,savedTaskLimit,savedTaskNameLength,
  savedTaskInstructionLength,blankTemplate,validTemplate,renderTemplate } from '../../../core/pang/tasks/savedTasks';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { DesktopConfirmDialog } from '../desktop/DesktopConfirmDialog';
import { settingText } from '../shell/SettingText';

@Component
export struct SavedTaskList {
  controller?:FoundationController;
  target:string='';
  @Prop @Watch('add') createRequest:number=0;
  private add():void{
    if(!this.view.loaded||this.view.busy||this.running||this.editor||this.parameters)return;
    if(this.view.items.length>=savedTaskLimit){this.issue=$r('app.string.common_tasks_limit',savedTaskLimit);return;}
    this.edit();
  }
  @State private view:SavedTaskSnapshot=emptySavedTasks();
  @State private editor:boolean=false;
  @State private name:string='';
  @State private instruction:string='';
  @State private ask:boolean=false;
  @State private manage:string='';
  private managedTask?:SavedTask;
  @State private saved:SavedTask|undefined=undefined;
  @State private parameters:boolean=false;
  @State private values:string[]=[];
  @State private running:boolean=false;
  @State private issue:ResourceStr='';
  private dialog?:CustomDialogController;
  private unsubscribe?:()=>void;
  private readonly link=new SavedTaskLink();
  private mounted:boolean=false;
  private resolveLink():void{
    if(!this.mounted)return;
    const row=this.link.resolve(this.target,this.view);
    if(row)this.edit(row);
    else if(row===null)this.issue=$r('app.string.common_tasks_missing');
  }
  aboutToAppear():void{
    const repo=this.controller?.ports.savedTasks;
    if(!repo)return;
    this.unsubscribe=repo.observe(()=>{this.view=repo.snapshot();this.resolveLink();});
    if(!this.view.failed&&!this.view.loaded)void repo.load();
  }
  aboutToDisappear():void{
    this.mounted=false;this.dialog?.close();this.unsubscribe?.();this.unsubscribe=undefined;
  }
  private template():TaskTemplate{return {name:this.name,instruction:this.instruction,parameterized:this.ask};}
  private edit(row?:SavedTask,copy:boolean=false):void{
    const original=row??blankTemplate();
    this.saved=copy?undefined:row;
    const format=settingText(this.getUIContext(),'common_tasks_copy_name');
    this.name=(copy&&format?format.replace('%1$s',()=>original.name):original.name).slice(0,savedTaskNameLength);
    this.instruction=original.instruction;this.ask=original.parameterized;this.issue='';
    this.manage='';this.editor=true;
  }
  private async save():Promise<void>{
    const repo=this.controller?.ports.savedTasks;
    if(!repo||this.view.busy||!validTemplate(this.template()))return;
    try{
      await repo.save(this.template(),this.saved?.id,this.saved?.revision);
      this.editor=false;this.issue='';
    }catch(e){this.failed(e as Error,'saved-task.save');}
  }
  private failed(error:Error|null|undefined,stage:string):void{
    const conflict=error?.message==='conflict';
    if(!conflict)this.controller?.log('storage',stage);
    this.issue=conflict?$r('app.string.common_tasks_conflict'):$r('app.string.common_tasks_save_failed');
  }
  private remove(row:SavedTask):void{
    this.dialog=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'saved-remove',title:$r('app.string.common_tasks_delete'),
        summary:$r('app.string.pang_saved_delete',row.name),action:$r('app.string.action_delete'),
        confirm:()=>{void this.confirmDelete(row);}}),
      customStyle:true,autoCancel:true
    });
    this.dialog.open();
  }
  private async confirmDelete(row:SavedTask):Promise<void>{
    const repo=this.controller?.ports.savedTasks;
    if(!repo||this.view.busy)return;
    try{await repo.remove(row.id,row.revision);this.manage='';this.issue='';}
    catch(e){this.failed(e as Error,'saved-task.remove');}
  }
  private run(row:SavedTask):void{
    this.saved=row;this.values=row.parameters.map(()=>'');this.issue='';this.manage='';
    if(row.parameters.length)this.parameters=true;else void this.confirmRun();
  }
  private ready():boolean{return this.values.every((value:string)=>!!value.trim());}
  private fits():boolean{return !!this.saved&&renderTemplate(this.saved,this.values)!==null;}
  private async confirmRun():Promise<void>{
    const row=this.saved;
    if(!row||!this.controller||this.running||!this.fits())return;
    this.running=true;this.issue='';
    try{
      const ok=await this.controller.runSavedTask(row.id,row.revision,this.values.slice());
      if(ok)this.parameters=false;
      else this.issue=$r('app.string.pang_saved_run_failed');
    }finally{this.running=false;}
  }
  private change(index:number,value:string):void{
    const next=this.values.slice();next[index]=value;
    if(next.reduce((sum:number,v:string)=>sum+v.length,0)<=savedTaskInstructionLength)this.values=next;
  }
  @Builder private issueNote(){
    Text(this.issue).width('100%').fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
      .fontColor($r('app.color.pang_text_secondary'))
  }
  @Builder private note(message:ResourceStr){
    Text(message).width('100%').fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
      .fontColor($r('app.color.pang_text_secondary'))
  }
  @Builder private form(){
    Scroll(){
      Column({space:S.Md}){
        if(this.parameters&&this.saved){
          Text(this.saved.name).width('100%').fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
          ForEach(this.saved.parameters,(key:string,index:number)=>{
            this.note(key)
            TextArea({text:this.values[index],placeholder:key}).id('saved-param-'+index).accessibilityText(key)
              .enterKeyType(EnterKeyType.NEW_LINE)
              .constraintSize({minHeight:S.MinTouchTarget}).width('100%').enabled(!this.running)
              .maxLength(savedTaskInstructionLength).onChange((value:string)=>this.change(index,value))
          },(key:string)=>key)
          if(this.ready()&&!this.fits()){this.note($r('app.string.task_parameters_too_long'))}
        }else{
          this.note($r('app.string.common_tasks_name'))
          TextInput({text:this.name,placeholder:$r('app.string.common_tasks_name')}).id('saved-name')
            .enterKeyType(EnterKeyType.Done).onSubmit(()=>{hideKeyboard(this.getUIContext());})
            .constraintSize({minHeight:S.MinTouchTarget}).width('100%').enabled(!this.view.busy)
            .maxLength(savedTaskNameLength).onChange((value:string)=>{this.name=value;})
          this.note($r('app.string.common_tasks_instruction'))
          TextArea({text:this.instruction,placeholder:$r('app.string.common_tasks_instruction')}).id('saved-instruction')
            .width('100%').maxLength(savedTaskInstructionLength).enterKeyType(EnterKeyType.NEW_LINE)
            .lineHeight('25fp').constraintSize({minHeight:'116fp',maxHeight:'266fp'}).padding({left:S.Lg,right:S.Lg,top:S.Sm,bottom:S.Sm})
            .enabled(!this.view.busy).onChange((value:string)=>{this.instruction=value;})
          EtaSwitchPreference({controlId:'saved-ask',title:$r('app.string.task_parameters'),summary:$r('app.string.task_parameters_hint'),
            checked:this.ask,isEnabled:!this.view.busy,onCheckedChange:(next:boolean)=>{this.ask=next;}})
          this.note($r('app.string.common_tasks_input_limit',savedTaskNameLength,savedTaskInstructionLength))
        }
        if(this.issue){this.issueNote()}
        Row({space:S.Md}){
          Button($r('app.string.action_cancel')).layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
            .backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary'))
            .enabled(!this.running&&!this.view.busy).id('saved-cancel').onClick(()=>{this.parameters=false;this.editor=false;this.issue='';})
          if(this.parameters){
            Button($r('app.string.common_tasks_run')).layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
              .enabled(!this.running&&this.fits()).id('saved-confirm-run').onClick(()=>{void this.confirmRun();})
          }else{
            Button($r('app.string.common_tasks_save')).layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
              .enabled(!this.view.busy&&validTemplate(this.template())).id('saved-save').onClick(()=>{void this.save();})
          }
        }.width('100%')
      }.width('100%').padding(S.Lg)
    }.width('100%').scrollBar(BarState.Auto)
  }
  private openMenu(row:SavedTask):void{
    this.managedTask=row;
    this.manage=row.id;
  }
  private menuAction(action:'edit'|'copy'|'delete'):void{
    const row=this.managedTask;
    this.manage='';
    if(!row)return;
    if(action==='delete')this.remove(row);
    else this.edit(row,action==='copy');
  }
  @Builder private actions(){
    Menu(){
      MenuItem({content:$r('app.string.common_tasks_edit'),startIcon:$r('app.media.ic_rounded_edit')})
        .id('saved-menu-edit').onClick(()=>this.menuAction('edit'))
      MenuItem({content:$r('app.string.common_tasks_copy'),startIcon:$r('app.media.ic_rounded_content_copy')})
        .enabled(this.view.items.length<savedTaskLimit).id('saved-menu-copy')
        .onClick(()=>this.menuAction('copy'))
      MenuItem({content:$r('app.string.common_tasks_delete'),startIcon:$r('app.media.ic_rounded_delete')})
        .contentFontColor($r('app.color.miuix_error')).id('saved-menu-delete').onClick(()=>this.menuAction('delete'))
    }
  }
  @Builder private task(row:SavedTask){
    Row({space:S.Sm}){
      Column({space:S.Xxs}){
        Text(row.name).width('100%').fontSize(T.RowTitle).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        Text(row.instruction).width('100%').fontSize(T.Footnote).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
          .fontColor($r('app.color.pang_text_secondary'))
      }.layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget}).justifyContent(FlexAlign.Center)
        .accessibilityGroup(true).accessibilityDescription($r('app.string.common_tasks_edit'))
        .onClick(()=>this.edit(row)).gesture(LongPressGesture().onAction(()=>this.openMenu(row)))
      Button({type:ButtonType.Capsule}){
        Text($r('app.string.common_tasks_run')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary'))
          .padding({left:12,right:12,top:8,bottom:8})
      }.height('auto').constraintSize({minHeight:34,maxWidth:'36%'}).padding(0).backgroundColor($r('app.color.pang_control_fill'))
        .onClick(()=>this.run(row))
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_more_horiz')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
      }.width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .accessibilityText($r('app.string.common_tasks_manage')).onClick(()=>this.openMenu(row))
    }.width('100%').enabled(!this.view.failed&&!this.view.busy&&!this.running)
      .padding({left:16,right:8,top:8,bottom:8}).borderRadius(R.Md).backgroundColor($r('app.color.miuix_surface_container'))
      .bindMenu(this.manage===row.id,this.actions,{onDisappear:()=>{if(this.manage===row.id)this.manage='';}})
  }
  private emptySize(base:number,style:number):string{
    const ui=this.getUIContext();
    return homeTextLength(base,style,ui.px2vp(ui.fp2px(1)));
  }
  private emptyButtonHeight():number{
    // Android k10 Tasks uses 44dp at normal size and 61dp at 200%.
    const ui=this.getUIContext();
    return 44+17*homeSpacing(ui.px2vp(ui.fp2px(1)));
  }
  @Builder private empty(){
    Column(){
      Image($r('app.media.pang_tasks_working')).width(56).height(56).objectFit(ImageFit.Contain).accessibilityLevel('no')
      Text(this.view.failed?$r('app.string.common_tasks_load_failed'):$r('app.string.common_tasks_empty'))
        .fontSize(this.emptySize(T.Headline,T.Headline)).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        .lineHeight(this.emptySize(T.HeadlineLineHeight,T.Headline)).textAlign(TextAlign.Center).margin({top:17})
      if(this.view.failed){
        Text($r('app.string.common_tasks_load_preserved')).fontSize(T.Subhead).textAlign(TextAlign.Center)
          .fontColor($r('app.color.pang_text_secondary')).margin({top:6})
      }
      Button(this.view.failed?$r('app.string.common_tasks_retry'):$r('app.string.common_tasks_create'),{type:ButtonType.Capsule})
        .id(this.view.failed?'saved-retry':'saved-create').fontSize(this.emptySize(T.Callout,T.Callout))
        .height('auto').constraintSize({minHeight:this.emptyButtonHeight()})
        .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
        .padding({left:16,right:16,top:10,bottom:10}).margin({top:21})
        .enabled(!this.view.busy&&!this.running).onClick(()=>{
          if(this.view.failed)void this.controller?.ports.savedTasks?.load();
          else this.edit();
        })
    }.width('100%').padding({left:24,right:24,top:32,bottom:32})
  }
  @Builder private loading(){
    Column({space:8}){
      ForEach([0,1,2],(index:number)=>{
        Column({space:6}){
          Row().width(index===1?'54%':'42%').height(16).borderRadius(8).backgroundColor($r('app.color.pang_control_fill'))
          Row().width('72%').height(12).borderRadius(6).backgroundColor($r('app.color.pang_control_fill'))
        }.width('100%').alignItems(HorizontalAlign.Start).padding(16).borderRadius(R.Md)
          .backgroundColor($r('app.color.miuix_surface_container'))
      },(index:number)=>index.toString())
    }.width('100%').id('saved-loading').accessibilityGroup(true).accessibilityText($r('app.string.common_tasks_title'))
  }
  build(){
    Column({space:S.Sm}){
      if(this.view.items.length){this.note($r('app.string.layout_common_tasks_description'))}
      if(this.view.failed){this.empty()}
      else if(!this.view.items.length){
        if(this.view.busy||!this.view.loaded){this.loading()}
        else{this.empty()}
      }
      ForEach(this.view.items,(row:SavedTask)=>{this.task(row)},(row:SavedTask)=>row.id+'-'+row.revision)
      if(this.view.items.length>=savedTaskLimit){this.note($r('app.string.common_tasks_limit',savedTaskLimit))}
      if(this.issue&&!this.editor&&!this.parameters){this.issueNote()}
    }.width('100%').padding({left:S.Lg,right:S.Lg,bottom:24})
      .bindSheet(this.editor||this.parameters,this.form,{height:SheetSize.FIT_CONTENT,
        title:{title:this.parameters?$r('app.string.common_tasks_run'):this.saved?$r('app.string.common_tasks_edit'):$r('app.string.common_tasks_create')},
        onDisappear:()=>{this.parameters=false;this.editor=false;this.issue='';}})
      .onAppear(()=>{this.mounted=true;this.resolveLink();})
  }
}

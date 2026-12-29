// Ported from ui/screens/tasks/CommonTasksScreen.kt and TaskParameterDialog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { SavedTaskLink,SavedTask,TaskTemplate,SavedTaskSnapshot,emptySavedTasks,savedTaskLimit,savedTaskNameLength,
  savedTaskInstructionLength,blankTemplate,validTemplate,renderTemplate } from '../../../core/pang/tasks/savedTasks';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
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
    }catch(e){this.failed(e as Error);}
  }
  private failed(error:Error):void{
    this.issue=error.message==='conflict'?$r('app.string.common_tasks_conflict'):$r('app.string.common_tasks_save_failed');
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
    catch(e){this.failed(e as Error);}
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
            TextInput({text:this.values[index],placeholder:key}).id('saved-param-'+index).accessibilityText(key)
              .constraintSize({minHeight:S.MinTouchTarget}).width('100%').enabled(!this.running)
              .maxLength(savedTaskInstructionLength).onChange((value:string)=>this.change(index,value))
          },(key:string)=>key)
          if(this.ready()&&!this.fits()){this.note($r('app.string.task_parameters_too_long'))}
        }else{
          this.note($r('app.string.common_tasks_name'))
          TextInput({text:this.name,placeholder:$r('app.string.common_tasks_name')}).id('saved-name')
            .constraintSize({minHeight:S.MinTouchTarget}).width('100%').enabled(!this.view.busy)
            .maxLength(savedTaskNameLength).onChange((value:string)=>{this.name=value;})
          this.note($r('app.string.common_tasks_instruction'))
          TextArea({text:this.instruction,placeholder:$r('app.string.common_tasks_instruction')}).id('saved-instruction')
            .width('100%').maxLength(savedTaskInstructionLength).constraintSize({minHeight:110,maxHeight:260})
            .enabled(!this.view.busy).onChange((value:string)=>{this.instruction=value;})
          EtaSwitchPreference({controlId:'saved-ask',title:$r('app.string.task_parameters'),summary:$r('app.string.task_parameters_hint'),
            checked:this.ask,isEnabled:!this.view.busy,onCheckedChange:(next:boolean)=>{this.ask=next;}})
          this.note($r('app.string.common_tasks_input_limit',savedTaskNameLength,savedTaskInstructionLength))
        }
        if(this.issue){this.note(this.issue)}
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
  @Builder private task(row:SavedTask){
    Column(){
      Row({space:S.Sm}){
        Column({space:S.Xxs}){
          Text(row.name).width('100%').fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
          Text(row.instruction).width('100%').fontSize(T.Footnote).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
            .fontColor($r('app.color.pang_text_secondary'))
        }.layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget}).accessibilityGroup(true)
          .accessibilityDescription($r('app.string.common_tasks_edit')).onClick(()=>this.edit(row))
          .gesture(LongPressGesture().onAction(()=>{this.manage=row.id;}))
        Button($r('app.string.common_tasks_run')).fontSize(T.Footnote).constraintSize({minHeight:S.MinTouchTarget,maxWidth:'36%'})
          .enabled(!this.view.busy&&!this.running).onClick(()=>this.run(row))
        Button('…').fontSize(T.Title2).width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0)
          .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary'))
          .accessibilityText($r('app.string.common_tasks_manage')).onClick(()=>{this.manage=this.manage===row.id?'':row.id;})
      }.width('100%').padding(S.Md)
      if(this.manage===row.id){
        Row({space:S.Sm}){
          Button($r('app.string.common_tasks_edit')).layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>this.edit(row))
          Button($r('app.string.common_tasks_copy')).layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
            .enabled(this.view.items.length<savedTaskLimit).onClick(()=>this.edit(row,true))
          Button($r('app.string.common_tasks_delete')).layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
            .backgroundColor($r('app.color.pang_danger_soft')).fontColor($r('app.color.pang_danger')).onClick(()=>this.remove(row))
        }.width('100%').padding(S.Sm)
      }
    }.width('100%').enabled(!this.view.busy&&!this.running)
  }
  build(){
    Column({space:S.Md}){
      this.note($r('app.string.layout_common_tasks_description'))
      if(this.view.failed){
        Text($r('app.string.common_tasks_load_failed')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        this.note($r('app.string.common_tasks_load_preserved'))
        Button($r('app.string.common_tasks_retry')).enabled(!this.view.busy).onClick(()=>{void this.controller?.ports.savedTasks?.load();})
      }else if(this.view.loaded){
        if(!this.view.items.length){
          Text($r('app.string.common_tasks_empty')).fontSize(T.Headline)
            .fontColor($r('app.color.pang_text_primary')).padding({top:S.Xxxl,bottom:S.Xl})
        }else{
          Column(){
            ForEach(this.view.items,(row:SavedTask,index:number)=>{
              if(index>0){EtaPreferenceDivider({hasLeading:false})}
              this.task(row)
            },(row:SavedTask)=>row.id+'-'+row.revision)
          }.width('100%').backgroundColor($r('app.color.miuix_surface_container')).borderRadius(R.Lg)
        }
        if(this.view.items.length>=savedTaskLimit){this.note($r('app.string.common_tasks_limit',savedTaskLimit))}
        else{
          Button($r('app.string.common_tasks_create')).id('saved-create').constraintSize({minHeight:S.MinTouchTarget})
            .enabled(!this.view.busy&&!this.running).onClick(()=>this.edit())
        }
      }
      if(this.issue&&!this.editor&&!this.parameters){this.note(this.issue)}
    }.width('100%').padding(S.Lg)
      .bindSheet(this.editor||this.parameters,this.form,{height:SheetSize.FIT_CONTENT,
        title:{title:this.parameters?$r('app.string.common_tasks_run'):this.saved?$r('app.string.common_tasks_edit'):$r('app.string.common_tasks_create')},
        onDisappear:()=>{this.parameters=false;this.editor=false;this.issue='';}})
      .onAppear(()=>{this.mounted=true;this.resolveLink();})
  }
}

// Ported from ui/screens/terminal/WorkspaceScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { WorkspaceFile,WORKSPACE_EDIT_BYTES } from '../../../core/workspace';
import { WorkspaceEdit,WorkspaceFiles,workspaceText } from '../../../core/pang/tools/workspaceFiles';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaListSkeleton } from '../../eta/components/EtaSkeleton';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup,EtaPreferenceGroupTitle,EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaTextButton } from '../../eta/components/EtaControls';

@Component
export struct WorkspaceScreen {
  controller:FoundationController|undefined=undefined;
  @State private rows:WorkspaceFile[]=[];
  @State private busy:boolean=false;
  @State private failed:boolean=false;
  @State private notice:ResourceStr='';
  @State private editing:boolean=false;
  @State private name:string='';
  @State private text:string='';
  @State private creating:boolean=false;
  @State private removing:boolean=false;
  private original:string|null=null;
  private selected:WorkspaceFile|undefined=undefined;
  private release:()=>void=()=>{};
  private active:boolean=false;
  aboutToAppear():void{
    this.active=true;
    this.release=this.controller?.navigation.linePages.attachBack(()=>this.cancel())??(()=>{});
    void this.run(async()=>{});
  }
  aboutToDisappear():void{this.active=false;this.release();}
  private cancel():boolean{
    if(this.busy)return true;
    if(!this.editing&&!this.removing)return false;
    this.reset();this.notice='';this.failed=false;return true;
  }
  private reset():void{
    this.editing=false;this.removing=false;this.creating=false;this.selected=undefined;
    this.name='';this.text='';this.original=null;
  }
  private async run(action:(files:WorkspaceFiles)=>Promise<void>):Promise<void>{
    const files=this.controller?.ports.workspace;
    if(this.busy||!this.active)return;
    if(!files){this.failed=true;this.notice=$r('app.string.capability_workspace_failed');return;}
    this.notice='';this.failed=false;this.busy=true;
    try{await action(files);}catch(_){this.failed=true;}
    try{const rows=await files.list();if(this.active)this.rows=rows;}
    catch(_){this.failed=true;}
    if(this.active){
      if(this.failed)this.notice=$r('app.string.capability_workspace_failed');
      this.busy=false;
    }
  }
  private edit(file:WorkspaceFile):void{
    void this.run(async(files:WorkspaceFiles)=>{
      const draft=await files.edit(file);
      if(!this.active)return;
      this.name=draft.name;this.text=draft.text;this.original=draft.original;
      this.creating=false;this.editing=true;
    });
  }
  private save():void{
    if(!this.editing)return;
    const draft:WorkspaceEdit={name:this.name.trim(),text:this.text,original:this.original};
    void this.run(async(files:WorkspaceFiles)=>{
      await files.save(draft);this.reset();this.notice=$r('app.string.artifact_saved');
    });
  }
  private remove():void{
    const file=this.selected;
    if(!file||!this.removing)return;
    void this.run(async(files:WorkspaceFiles)=>{
      await files.remove(file);this.reset();
    });
  }
  private fileSize(size:number):string{
    return size<1024?String(size)+' B':size<1048576?(size/1024).toFixed(1)+' KB':(size/1048576).toFixed(1)+' MB';
  }
  @Builder private commands(){
    Column(){
      EtaArrowPreference({controlId:'workspace-import',title:$r('app.string.capability_workspace_import'),
        onAction:()=>{void this.run(async(files:WorkspaceFiles)=>{
          if(await files.importFiles())this.notice=$r('app.string.capability_workspace_imported');
        });}})
      EtaPreferenceDivider()
      EtaArrowPreference({controlId:'workspace-new',title:$r('app.string.tool_write_file'),summary:'.txt · .md · .csv · .json',
        onAction:()=>{this.reset();this.notice='';this.failed=false;this.creating=true;this.editing=true;}})
    }
  }
  @Builder private documentRows(){
    Column(){
      ForEach(this.rows,(item:WorkspaceFile,index:number)=>{
        if(index>0){EtaPreferenceDivider()}
        EtaArrowPreference({controlId:'workspace-export-'+String(index),title:item.name,
          summary:$r('app.string.capability_workspace_file_export',this.fileSize(item.size)),
          onAction:()=>{void this.run(async(files:WorkspaceFiles)=>{
            if(await files.exportFile(item))this.notice=$r('app.string.capability_workspace_exported');
          });}})
        Row({space:S.Dp8}){
          if(workspaceText(item.name)&&item.size<=WORKSPACE_EDIT_BYTES){
            EtaTextButton({controlId:'workspace-edit-'+String(index),text:$r('app.string.action_edit'),onAction:()=>this.edit(item)})
          }
          EtaTextButton({controlId:'workspace-delete-'+String(index),text:$r('app.string.action_delete'),destructive:true,
            onAction:()=>{this.selected=item;this.name=item.name;this.notice='';this.removing=true;}})
        }.width('100%').justifyContent(FlexAlign.End).padding({right:S.Dp16,bottom:S.Dp12})
      },(item:WorkspaceFile,index:number)=>JSON.stringify([index,item.name,item.size,item.modifiedAt]))
    }
  }
  @Builder private editPanel(){
    Column({space:S.Dp12}){
      if(this.removing){
        Text($r('app.string.mcp_delete_confirm',this.name)).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).id('workspace-delete-summary')
      }else{
        TextInput({text:this.name,placeholder:'notes.md'}).enabled(this.creating)
          .onChange((value:string)=>{this.name=value;}).id('workspace-name')
        TextArea({text:this.text,placeholder:$r('app.string.tool_write_file')}).height(180)
          .onChange((value:string)=>{this.text=value;}).id('workspace-content')
      }
      Row({space:S.Dp8}){
        EtaTextButton({text:$r('app.string.action_cancel'),controlId:'workspace-cancel',onAction:()=>{this.cancel();}})
        if(this.removing){
          EtaTextButton({text:$r('app.string.action_delete'),controlId:'workspace-confirm-delete',destructive:true,onAction:()=>this.remove()})
        }else{
          EtaTextButton({text:$r('app.string.action_save'),controlId:'workspace-confirm-save',primary:true,
            isEnabled:workspaceText(this.name.trim()),onAction:()=>this.save()})
        }
      }.width('100%').justifyContent(FlexAlign.End)
    }.width('100%').padding(S.Dp16)
  }
  @Builder private content(){
    Column(){
      if(this.notice){
        Text(this.notice).fontSize(F.Body2).fontColor(this.failed?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface'))
          .padding(S.Dp12).id('workspace-operation-result')
      }
      if(this.editing||this.removing){
        EtaPreferenceGroup({content:()=>{this.editPanel();}})
      }else{
        EtaPreferenceGroupTitle({title:$r('app.string.capability_workspace_private')})
        EtaPreferenceGroup({content:()=>{this.commands();}})
        EtaPreferenceGroupTitle({title:$r('app.string.capability_workspace_files')})
        if(this.rows.length>0){
          EtaPreferenceGroup({content:()=>{this.documentRows();}})
        }else if(this.busy){
          EtaListSkeleton({files:true}).padding({left:S.Dp16,right:S.Dp16})
        }else if(!this.failed){
          Text($r('app.string.capability_workspace_empty')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .padding(S.Dp16).id('workspace-empty')
        }
      }
    }.width('100%').enabled(!this.busy)
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.capability_workspace'),content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}

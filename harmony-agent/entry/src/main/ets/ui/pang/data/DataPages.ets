// 成品和数据线的页面都从这里挂出来，只有这条线改它。
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ArtifactLibraryScreen } from './ArtifactLibraryScreen';
import { DataBackupScreen } from './DataBackupScreen';
import { PangLocalDiagnosticsScreen } from '../../harmony/PangLocalDiagnosticsScreen';
import { ConversationDocument } from '../../../core/conversations';
import { GalleryFullAccess } from '../../../core/pang/data/galleryFullOwner';
@Component
export struct DataPages {
  @Prop state:ShellState=emptyShellState();
  @Prop pickerEnabled:boolean=false;
  controller:FoundationController|undefined=undefined;
  name:string='';
  argument:string='';
  readSnapshot:()=>ConversationDocument|null=()=>null;
  onOpenSource:(id:string)=>Promise<boolean>=async(_id:string)=>false;
  attachFullOwner:(back:()=>boolean,sync:()=>void)=>GalleryFullAccess|null=(_back:()=>boolean,_sync:()=>void)=>null;
  private activeCount():number{const c=this.controller;return c?.runtime.active()?c.ports.chats.list().filter((row):boolean=>c.runtime.active(row.id)).length:0;}
  build(){
    Column(){
      if(this.name==='ArtifactLibrary'){
        ArtifactLibraryScreen({controller:this.controller,initialEntry:this.controller?.creationFocus()?.id||'',initialQuery:this.controller?.creationFocus()?.query||'',readSnapshot:this.readSnapshot,onOpenSource:this.onOpenSource,onBack:()=>{this.controller?.back();},attachFullOwner:this.attachFullOwner})
      }else if(this.name==='DataBackup'){
        DataBackupScreen({state:this.state,controller:this.controller,pickerEnabled:this.pickerEnabled})
      }else if(this.name==='LocalDiagnostics'){
        PangLocalDiagnosticsScreen({active:this.activeCount(),appReady:this.state.ready,appBusy:this.state.busy,blurEnabled:this.state.appearance.blurEnabled,
          progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',onBack:()=>{this.controller?.back();}})
      }
    }.width('100%').height('100%')
  }
}

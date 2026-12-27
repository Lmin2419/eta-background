// Separate seeded local-only lifecycle preview: no prior text focus. Excluded from production main_pages.
import { localMemoryPreviewController } from '../core/foundation/localMemoryPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { PangMemoryScreen } from '../ui/pang/library/PangMemoryScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangMemorySeededLifecyclePreview {
  @State private state:ShellState=emptyShellState();
  private controller=localMemoryPreviewController('synthetic memory fixture');
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.controller.subscribe(():void=>{this.state=this.controller.snapshot();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  build(){
    Column(){
      if(this.state.screen==='memory'){
        PangMemoryScreen({state:this.state,controller:this.controller,keyboardVisible:false})
      }else{
        Button($r('app.string.ui_memory_b55ff5')).id('pang-memory-preview-open').enabled(this.state.ready&&!this.state.busy)
          .onClick(()=>{this.controller.openMemory();})
      }
    }.width('100%').height('100%')
  }
}

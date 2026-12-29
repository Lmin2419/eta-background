// Preview-only network indicator. Uses the production shell and controller.
// The control changes connectivity only. It cannot dispatch or confirm a turn.
import { modelHttpFailure } from '../core/pang/model/networkFailure';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { NetworkAvailability } from '../core/pang/chat/network';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { registerEtaFonts } from '../platform/EtaFonts';

class NetworkFixture implements NetworkAvailability{
  active:boolean=false;
  private listeners:Set<()=>void>=new Set<()=>void>();
  online():boolean{return this.active;}
  observe(listener:()=>void):()=>void{this.listeners.add(listener);return ()=>{this.listeners.delete(listener);};}
  toggle():void{this.active=!this.active;this.listeners.forEach(next=>next());}
}

@Entry
@Component
struct PangNetworkPreview49 {
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  private nextWait:boolean=false;
  private controller=previewController(false,undefined,{beforeStream:()=>{
    if(!this.nextWait)return;
    this.nextWait=false;
    throw modelHttpFailure(429,'',60000);
  }});
  private network:NetworkFixture=new NetworkFixture();
  private unsubscribe:()=>void=()=>{};
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.controller.ports.network=this.network;
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.shellProperties();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe();}
  build(){
    Column(){
      Row(){
        Button('Network').id('preview-network-toggle').onClick(()=>this.network.toggle())
        Button('Retry-After').id('preview-retry-delay').onClick(()=>{this.nextWait=true;})
      }
      PangShellWorkspace({controller:this.controller,preview:true}).layoutWeight(1)
    }.width('100%').height('100%')
  }
}

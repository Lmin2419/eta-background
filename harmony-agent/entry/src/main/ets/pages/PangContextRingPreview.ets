// Dedicated local synthetic context display Previewer; never production route.
import { createContextRingPreviewFixture } from '../core/pang/chat/contextRingPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangContextRingPreview{
  @State private state:ShellState=emptyShellState();
  @State private requests:number=0;
  private fixture=createContextRingPreviewFixture();
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.fixture.controller.subscribe(()=>{
      this.state=this.fixture.controller.snapshot();
      this.requests=this.fixture.requestCount();
    });
    void this.fixture.controller.initialize();
  }
  aboutToDisappear():void{
    this.unsubscribe?.();
    this.fixture.controller.foreground(false);
  }
  build(){
    Column(){
      Text('Fixture requests: '+String(this.requests)).id('pang-context-fixture-request-count')
        .fontSize(12).width('100%').height(20).textAlign(TextAlign.Center)
      Column(){AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.fixture.controller})}
        .layoutWeight(1).width('100%')
    }.width('100%').height('100%')
  }
}

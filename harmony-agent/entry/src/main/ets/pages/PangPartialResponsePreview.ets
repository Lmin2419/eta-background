// Dedicated local synthetic A3 Previewer; excluded from the production route.
// Only the fixture disconnects its own in-memory stream; the ordinary app UI renders the result.
import { createPartialResponsePreviewFixture } from '../core/pang/chat/partialResponsePreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangPartialResponsePreview{
  @State private state:ShellState=emptyShellState();
  @State private requests:number=0;
  @State private disconnectReady:boolean=false;
  private fixture=createPartialResponsePreviewFixture();
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.fixture.controller.subscribe(()=>{
      this.state=this.fixture.controller.snapshot();
      this.requests=this.fixture.requestCount();
      this.disconnectReady=this.fixture.disconnectReady();
    });
    void this.fixture.controller.initialize();
  }
  aboutToDisappear():void{
    this.unsubscribe?.();
    this.fixture.disconnect();
    this.fixture.controller.foreground(false);
  }
  build(){
    Column(){
      Row({space:8}){
        Text('Fixture requests: '+String(this.requests)).id('pang-a3-fixture-request-count')
          .fontSize(12).layoutWeight(1)
        Button('Disconnect fixture').id('pang-a3-fixture-disconnect').enabled(this.disconnectReady)
          .onClick(()=>{this.fixture.disconnect();this.disconnectReady=false;})
      }.width('100%').height(44).padding({left:8,right:8})
      Column(){AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.fixture.controller})}
        .layoutWeight(1).width('100%')
    }.width('100%').height('100%')
  }
}

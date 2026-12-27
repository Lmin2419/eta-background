// Dedicated synthetic completed-thinking Previewer, excluded from production main_pages.
import { createThinkingPreviewFixture,createRecordedLocalTimePreviewFixture } from '../core/pang/chat/thinkingPreviewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangThinkingPreview{
  @State private state:ShellState=emptyShellState();
  @State private requests:number=0;
  private fixture=createThinkingPreviewFixture();
  private localHistoryFixture=createRecordedLocalTimePreviewFixture();
  @State private localHistoryOpen:boolean=false;
  @State private localHistoryState:ShellState=emptyShellState();
  @State private localHistoryAttempts:number=0;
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
    this.localHistoryFixture.controller.foreground(false);
  }
  private openLocalHistory():void{
    if(this.localHistoryOpen)return;
    this.unsubscribe?.();
    this.unsubscribe=this.localHistoryFixture.controller.subscribe(()=>{
      this.localHistoryState=this.localHistoryFixture.controller.snapshot();
      this.localHistoryAttempts=this.localHistoryFixture.requestCount();
    });
    this.localHistoryOpen=true;
    void this.localHistoryFixture.controller.initialize();
  }
  build(){
    Column(){
      // Actual count of this isolated fixture's calls, not an app UI or simulated badge.
      if(this.localHistoryOpen){
        Text('Fixture transport attempts: '+String(this.localHistoryAttempts)).id('pang-local-history-transport-count')
          .fontSize(12).width('100%').height(20).textAlign(TextAlign.Center)
        Column(){AgentAppShell({state:this.localHistoryState,keyboardVisible:false,preview:true,controller:this.localHistoryFixture.controller})}
          .layoutWeight(1).width('100%')
      }else{
        Row(){
          Text('Fixture requests: '+String(this.requests)).id('pang-thinking-fixture-request-count')
            .fontSize(12).layoutWeight(1).height(20).textAlign(TextAlign.Center)
          Text('Stored clock fixture').id('pang-local-history-open').fontSize(12).height(20)
            .padding({left:8,right:8}).onClick(()=>this.openLocalHistory())
        }.width('100%').height(20)
        Column(){AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.fixture.controller})}
          .layoutWeight(1).width('100%')
      }
    }.width('100%').height('100%')
  }
}

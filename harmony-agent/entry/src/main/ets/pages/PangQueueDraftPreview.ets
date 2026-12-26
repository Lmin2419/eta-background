// Dedicated alternative test-only queue page for an observed Previewer input
// corruption. Original PangQueuePreview/51 is not changed or treated as passing.
import { createQueuePreviewFixture } from '../core/pang/chat/queuePreviewFixture';
import { canFillSecondQueueFixture, fillSecondQueueFixtureDraft } from '../core/pang/chat/queueDraftPreviewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangQueueDraftPreview{
  @State private state:ShellState=emptyShellState();
  @State private requests:number=0;
  private fixture=createQueuePreviewFixture();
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
      Text('Fixture requests: '+String(this.requests)).id('pang-queue-fixture-request-count')
        .fontSize(12).width('100%').height(20).textAlign(TextAlign.Center)
      if(canFillSecondQueueFixture(this.state,this.requests)){
        Button('Fill second synthetic draft only').id('pang-queue-fixture-fill-second')
          .constraintSize({minHeight:44}).enabled(canFillSecondQueueFixture(this.state,this.requests))
          .onClick(()=>{fillSecondQueueFixtureDraft(this.fixture);})
      }
      Column(){AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.fixture.controller})}
        .layoutWeight(1).width('100%')
    }.width('100%').height('100%')
  }
}

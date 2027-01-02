// ScrollFrameProfileTest.richHistory @ 263f2bc56. Preview-only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { emptyShellState, ShellState } from '../core/foundation/controller';
import { userMessage, agentMessage } from '../core/eta/model/conversation';
import { AgentHomeScreen } from '../ui/eta/screens/AgentHomeScreen';
import { registerEtaFonts } from '../platform/EtaFonts';

function history():ShellState {
  const state=emptyShellState();
  state.ready=true;
  state.chat.id='fixture';
  state.chat.title='Fixture';
  const png='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';
  for(let i=0;i<250;i++){
    const prompt='Measure '+i;
    const reply='| Step | Value |\n|---|---|\n| '+i+' | 12 |\n\n```kt\nval count = '+i+'\n```\n\n$$ x^2 + y^2 $$';
    state.chat.rows.push({id:'turn'+i,request:prompt,reply:reply,reasoning:'',model:'',status:'completed',notice:'',active:false});
    state.chat.messages.push(userMessage('u'+i,prompt,[png]),agentMessage('a'+i,reply,false));
  }
  return state;
}

@Entry
@Component
struct ScrollRichHistory {
  @Provide('pangFoldFinished') private foldFinished:boolean=true;
  @Provide('pangSheetViewport') private viewport:number=896;
  private state:ShellState=history();
  aboutToAppear():void { registerEtaFonts(this.getUIContext()); }
  build(){Column(){AgentHomeScreen({state:this.state})}.width('100%').height('100%')}
}

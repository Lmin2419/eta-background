// ScrollFrameProfileTest.conversations @ 263f2bc56. Preview-only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { emptyShellState, ShellState } from '../core/foundation/controller';
import { ConversationSummaryUi } from '../core/eta/conversationDrawer';
import { ConversationPanePanel } from '../ui/eta/components/ConversationPanePanel';
import { registerEtaFonts } from '../platform/EtaFonts';

function conversations():ShellState {
  const state=emptyShellState();
  state.ready=true;
  const rows:ConversationSummaryUi[]=[];
  for(let i=0;i<500;i++){
    rows.push({id:'c'+i,title:'Entry '+i,preview:'',timeLabel:'',updatedAtMillis:1766450000000-i,
      isActiveRun:false,runStatus:null,isPinned:true});
  }
  // The actual quick sidebar limits recent items, but displays all pinned items.
  state.paneGroups=[{id:'fixture',section:'Pinned',label:'',items:rows}];
  return state;
}

@Entry
@Component
struct ScrollConversations {
  @Provide('pangRunColors') private colors:string[]=[];
  private state:ShellState=conversations();
  aboutToAppear():void { registerEtaFonts(this.getUIContext()); }
  build(){
    Column(){
      ConversationPanePanel({state:this.state,viewMode:'sidebar',onCloseSidebar:()=>{},onOpenHistory:()=>{},onOpenLocalSearch:()=>{}})
    }.width('100%').height('100%')
  }
}

// SDK-only app shell. Independent in-memory documents fail the first two
// reads and the first save. No external connections or device permissions.
import { Subagents,emptyChildDocument } from '../core/pang/tools/subagents';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

class ToolRecoveryStorage {
  private reads:number=0;
  private writes:number=0;
  private raw:string;
  constructor(raw:string){this.raw=raw;}
  async read():Promise<string>{
    if(++this.reads<=2)throw Error('READ_FAILED');
    return this.raw;
  }
  async write(value:string):Promise<void>{
    if(++this.writes===1)throw Error('WRITE_FAILED');
    this.raw=value;
  }
}

@Entry
@Component
struct PangToolsRecoveryPreview {
  @State private state:ShellState=emptyShellState();
  private children=new Subagents(new ToolRecoveryStorage(JSON.stringify(emptyChildDocument())));
  private controller=previewController(false,undefined,{mcpStorage:new ToolRecoveryStorage('[]'),
    hostStorage:new ToolRecoveryStorage(''),subagents:this.children});
  private release:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.release=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.prepare();
  }
  private async prepare():Promise<void>{
    try{await this.children.load();}catch(_){/* Presented on the subagent settings route. */}
    try{await this.controller.ports.localMcp?.load();}catch(_){/* Presented in local settings. */}
    await this.controller.initialize();
  }
  aboutToDisappear():void{this.release?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
    }.width('100%').height('100%')
  }
}

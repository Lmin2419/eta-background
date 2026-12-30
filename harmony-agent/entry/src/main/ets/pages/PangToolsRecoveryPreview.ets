// SDK-only app shell. Independent in-memory documents fail the first two
// reads and the first save. No external connections or device permissions.
import { Subagents,emptyChildDocument } from '../core/pang/tools/subagents';
import { ImportedSkill, UserSkills } from '../core/pang/tools/userSkills';
import { ActiveSkills } from '../core/pang/tools/activeSkills';
import { BUILTIN_SKILLS } from '../core/eta/skills/builtinSkills';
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

// Restore an all-removed registry. Simulate a picker rejecting without a
// reason, an interrupted write and a failed first restore, all in memory.
class PreviewSkillDocument {
  private writes:number=0;
  private raw:string;
  private interrupted:boolean;
  constructor(raw:string,interrupted:boolean=false){this.raw=raw;this.interrupted=interrupted;}
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{
    if(this.interrupted&&++this.writes<=2){this.raw='[';throw Error('WRITE_FAILED');}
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
  private picked:boolean=false;
  private async pickSkill():Promise<ImportedSkill|null>{
    if(!this.picked){this.picked=true;return Promise.reject<ImportedSkill|null>();}
    return {id:'timer',name:'timer',description:'日程提醒',instructions:'整理今天的提醒。',active:false};
  }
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
    const bundled=new ActiveSkills(new PreviewSkillDocument(JSON.stringify({enabled:[],removed:BUILTIN_SKILLS.map(item=>item.id)})));
    const skills=new UserSkills(new PreviewSkillDocument('[]',true),()=>this.pickSkill(),()=>{},new PreviewSkillDocument(''));
    await bundled.load();
    await skills.load();
    this.controller.ports.activeSkills=bundled;
    this.controller.ports.userSkills=skills;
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

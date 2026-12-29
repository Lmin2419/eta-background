// Drive the production shell with an unreadable ASSET entry. No platform keys are accessed.
import { CloudSpeechStore } from '../core/speech/cloudSpeech';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangSpeechRecoveryPreview {
  @State private state:ShellState=emptyShellState();
  private controller=previewController(false,'zh-Hans');
  private alias:string='speech-lost';
  private sequence:number=0;
  private entries:Map<string,string>=new Map<string,string>();
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.controller.ports.cloudSpeech=new CloudSpeechStore({
      read:async():Promise<string>=>this.alias,
      write:async(value:string):Promise<void>=>{this.alias=value;}
    },{
      get:async(name:string):Promise<string>=>this.entries.get(name)||'',
      put:async(name:string,value:string):Promise<void>=>{this.entries.set(name,value);},
      remove:async(name:string):Promise<void>=>{this.entries.delete(name);}
    },()=>String(++this.sequence));
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
    }.width('100%').height('100%')
  }
}

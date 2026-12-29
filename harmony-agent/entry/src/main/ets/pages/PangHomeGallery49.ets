// Ported from MainHubScreensTest.Hub, hub-chat-light @ bc970716. Preview entry only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { VoiceDevice, VoiceStatus } from '../core/speech/voiceSession';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { registerEtaFonts } from '../platform/EtaFonts';

class GalleryVoice49 implements VoiceDevice {
  readonly available:boolean=true;
  foreground(_active:boolean):void{}
  async start(result:(text:string)=>void,status:VoiceStatus):Promise<void>{
    status('','started');result('周末去哪里');status('','completed');
  }
  async finish():Promise<void>{}
  cancel():void{}
  async speak():Promise<void>{throw Error('Not available in the gallery');}
  pause():void{}
  resume():void{}
  stopSpeaking():void{}
}

@Entry
@Component
struct PangHomeGallery49 {
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  private controller=previewController(true,undefined,{voice:new GalleryVoice49()});
  private unsubscribe:()=>void=()=>{};
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.controller.subscribe(()=>{
      const next=this.controller.shellProperties();
      next.greetingHour=19;
      next.runningCount=2;
      next.pendingDesktopCount=1;
      if(next.picker.selectedModel){
        next.picker.selectedModel.displayName='示例模型 · 深度思考';
      }
      this.state=next;
    });
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe();}
  build(){Column(){PangShellWorkspace({controller:this.controller,preview:true})}.width('100%').height('100%')}
}

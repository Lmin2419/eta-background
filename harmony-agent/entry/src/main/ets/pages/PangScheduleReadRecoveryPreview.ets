// SDK only. The home shell and scheduler use an offline document store.
// Its first read is denied. The second is damaged. The third returns a paused plan.
import { ProfileStorage } from '../core/profiles';
import { newTask, ScheduledTasks, ScheduledTask } from '../core/pang/tasks/scheduledTasks';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

class ScheduledReadSample implements ProfileStorage {
  private reads:number=0;
  async read():Promise<string>{
    if(++this.reads===1)throw Error('unavailable');
    if(this.reads===2)return '[{"enabled":"false"}]';
    const plan:ScheduledTask={id:'plan',name:'Evening review',prompt:'Check a short note',model:'Example',
      profileId:'preview',schedule:newTask().schedule,then:'',enabled:false,remind:false,
      timeout:300,next:null,failures:0,history:[]};
    return JSON.stringify([plan]);
  }
  async write(_raw:string):Promise<void>{throw Error('read only');}
}

@Entry
@Component
struct PangScheduleReadRecoveryPreview {
  @State private state:ShellState=emptyShellState();
  private controller=previewController();
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    this.controller.ports.scheduled=new ScheduledTasks(new ScheduledReadSample(),()=> 'draft',
      async():Promise<string>=>{throw Error('offline');});
    registerEtaFonts(this.getUIContext());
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

// SDK only. The home shell and scheduler use an offline document store.
// Its first read is denied. The second is damaged. The third returns a paused plan.
import { decodeBase64 } from '../core/backup';
import { ProfileStorage } from '../core/profiles';
import { newTask, ScheduledTasks, ScheduledTask } from '../core/pang/tasks/scheduledTasks';
import { TaskEvidence, emptyEvidence, EvidenceDevice, EvidenceDoc } from '../core/pang/tasks/taskEvidence';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

class ScheduledReadSample implements ProfileStorage {
  private reads:number=0;
  private denied:boolean=false;
  private saved:string='';
  async read():Promise<string>{
    if(++this.reads===1)throw Error('unavailable');
    if(this.reads===2)return '[{"enabled":"false"}]';
    if(this.saved)return this.saved;
    // The recovered plan keeps two Android timeline examples. Use yesterday's
    // local date so the asserted wall times are independent of the host zone.
    const day=new Date();day.setDate(day.getDate()-1);
    const due=day.setHours(7,5,0,0);
    const plan:ScheduledTask={id:'plan',name:'Evening review',prompt:'Check a short note',model:'Example',memo:'Next record 12',
      profileId:'preview',schedule:newTask().schedule,then:'',enabled:false,remind:false,
      timeout:300,next:null,failures:0,history:[
        {at:due+10*60000,scheduledForAt:due+10*60000,source:'timer',status:'skipped',summary:'SKIP_OVERLAP'},
        {at:due+4*60000,scheduledForAt:due,source:'timer',status:'completed',summary:'Morning review',catchUp:true}
      ]};
    return JSON.stringify([plan]);
  }
  async write(raw:string):Promise<void>{
    if(!this.denied){this.denied=true;throw Error('read only');}
    this.saved=raw;
  }
}

// Local substitutes for the original document and photo picker. No files
// are selected on the host and no document leaves this preview.
class SampleEvidenceDevice implements EvidenceDevice {
  private readonly image:string='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+s9uoAAAAASUVORK5CYII=';
  private selected:string='';
  private denied:boolean=false;
  private opens:number=0;
  async select():Promise<Uint8Array|undefined>{
    if(!this.denied){this.denied=true;throw Error('PICKER_DENIED');}
    return decodeBase64(this.image);
  }
  async write(id:string,data:string|Uint8Array):Promise<void>{
    const original=decodeBase64(this.image);
    if(typeof data==='string'||data.length!==original.length||original.some((byte,index)=>byte!==data[index]))throw Error('unexpected image');
    this.selected=id;
  }
  async discard(id:string):Promise<void>{if(id===this.selected)this.selected='';}
  async read(_id:string):Promise<string>{return 'review';}
  async photo(id:string):Promise<string>{
    if(!this.selected||id!==this.selected)throw Error('missing image');
    return 'data:image/png;base64,'+this.image;
  }
  async open(_doc:EvidenceDoc):Promise<'opened'|'choose'|'unavailable'>{
    ++this.opens;return this.opens===1?'choose':this.opens===2?'unavailable':'opened';
  }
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
    let saved='',reads=0;
    const evidenceStore:ProfileStorage={
      read:async():Promise<string>=>{
        if(++reads===1)throw Error('READ_FAILED');
        if(saved)return saved;
        const chat=this.controller.snapshot().chat;
        const row=emptyEvidence(chat.id,chat.rows[chat.rows.length-1].id);
        row.documents.push({name:'review.txt',copy:'12345678-1234-1234-1234-000000000002.bin',bytes:6});
        return JSON.stringify([row]);
      },
      write:async(raw:string):Promise<void>=>{saved=raw;}
    };
    this.controller.ports.evidence=new TaskEvidence(evidenceStore,new SampleEvidenceDevice(),()=> '12345678-1234-1234-1234-000000000001');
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

// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/runtime/TaskNotificationCopy.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationStorage, TurnStatus } from '../conversations';
import { TaskLedger, TaskRecord, terminal } from '../runtime';
import { NotificationDriver, TaskNotifications } from '../notifications';
import { localNoticePhase } from './localChatNotice';

export interface ChatProgress {
  id:string;conversationId:string;phase:string;status:TurnStatus;
}
export interface ChatNoticeDriver extends NotificationDriver { request():Promise<boolean> }

/** Keep the conversation and run in app storage. Only a fixed phase is displayed on the lock screen. */
export class ChatNotifications {
  enabled=false;
  busy=false;
  failed=false;
  private offerPending=false;
  private queue:Promise<void>=Promise.resolve();
  private signatures=new Map<string,string>();
  private notifications:TaskNotifications;
  constructor(private ledger:TaskLedger,private preference:ConversationStorage,
    private driver:ChatNoticeDriver,private changed:()=>void,private visibility?:ConversationStorage,
    private log:(stage:string)=>void=()=>{}){
    this.notifications=new TaskNotifications(ledger,driver,()=>this.warn('publish'));
  }
  private warn(stage:string):void{this.log('notification.'+stage);if(!this.failed){this.failed=true;this.changed();}}
  async load():Promise<void>{
    const saved=await this.preference.read();
    this.enabled=saved==='1';
    this.offerPending=!saved;
    try{this.notifications.showOnLockScreen=await this.visibility?.read()==='1';}
    catch(_){this.notifications.showOnLockScreen=false;this.warn('visibility.load');}
    this.notifications.initialize();
    if(this.enabled)this.notifications.changed(true);
  }
  get canChooseVisibility():boolean{return !!this.visibility;}
  get showOnLockScreen():boolean{return this.notifications.showOnLockScreen;}
  async setShowOnLockScreen(allowed:boolean):Promise<void>{
    if(!this.visibility||this.busy||this.showOnLockScreen===allowed)return;
    this.busy=true;this.failed=false;this.changed();
    try{
      await this.visibility.write(allowed?'1':'0');
      this.notifications.showOnLockScreen=allowed;
      if(this.enabled){
        this.notifications.changed(true);
        await this.notifications.flush();
        // A failed refresh must not leave another card with the old private title.
        if(!allowed&&this.failed){
          for(const task of this.ledger.list()){
            if(task.chatRunId&&task.posted&&!task.dismissed)await this.driver.cancel(task.notificationId).catch(()=>this.warn('visibility.withdraw'));
          }
        }
      }
    }catch(_){this.warn('visibility.save');}
    finally{this.busy=false;this.changed();}
  }
  /** Empty means the user has never seen the offer. Persist the existing
   * disabled value first, so acknowledging cannot race with an opt-in. */
  takeOffer():boolean{
    if(!this.offerPending||this.enabled||this.busy)return false;
    this.offerPending=false;
    this.queue=this.queue.then(()=>this.preference.write('0')).catch(()=>this.warn('offer.save'));
    return true;
  }
  async toggle():Promise<void>{
    if(this.busy)return;
    this.busy=true;this.failed=false;this.changed();
    try{
      this.offerPending=false;
      await this.queue;
      const target=!this.enabled;
      if(target){
        try{if(!await this.driver.request()){this.warn('permission.denied');return;}}
        catch(_){this.warn('permission.request');return;}
      }
      await this.preference.write(target?'1':'0');
      this.enabled=target;
      if(!target){
        await this.flush();
        this.signatures.clear();
        for(const t of this.ledger.list().filter(t=>t.chatRunId&&(!t.dismissed||!terminal(t.state)))){
          await this.ledger.update(t.id,r=>{r.dismissed=true;if(!terminal(r.state))r.state='cancelled';});
          if(t.posted)await this.driver.cancel(t.notificationId).catch(()=>this.warn('cancel'));
        }
      }
    }catch(_){this.warn('preference.save');}
    finally{this.busy=false;this.changed();}
  }
  observe(progress:ChatProgress):void{
    if(!this.enabled)return;
    const {id,conversationId,status}=progress;
    const phase=status==='running'?localNoticePhase(progress.phase):status;
    const previous=this.signatures.get(id);
    if(!previous&&status!=='running'||previous===phase)return;
    this.signatures.set(id,phase);
    this.queue=this.queue.then(async()=>{
      if(!this.enabled)return;
      let task=this.ledger.list().find(t=>t.chatRunId===id&&!terminal(t.state));
      if(!task){
        if(previous)return;
        task=await this.ledger.admit({conversationId,mode:'chat',text:'PANG',modelLabel:'',profileId:''});
        await this.ledger.update(task.id,t=>{t.chatRunId=id;t.state='preparing';});
      }
      await this.ledger.update(task.id,t=>{
        t.state=status==='stopped'?'cancelled':status;
        t.phase=phase;
      });
      this.notifications.changed(!previous||status!=='running');
    }).catch(()=>this.warn('progress.update')).finally(()=>{if(status!=='running')this.signatures.delete(id);});
  }
  async flush():Promise<void>{await this.queue;await this.notifications.flush();}
  stop(task:TaskRecord,activeId:string,stop:()=>void):boolean{
    if(!this.enabled||task.dismissed||terminal(task.state)||!activeId||task.chatRunId!==activeId)return false;
    stop();return true;
  }
}

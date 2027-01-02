import { AgentTask } from './session';
import { ConversationContext, ConversationMode, ConversationRepository, ContextUsageSource, redactSecrets } from './conversations';
import { RunEvent } from './types';
import { terminalModelFailureNotice } from './pang/chat/terminalModelFailureNotice';

export type RunJournal = (event:RunEvent)=>Promise<void>;
export interface TurnRequest { references?:string; conversationId:string; text:string; modelLabel:string; profileId:string; mode:ConversationMode; secrets:string[]; runId?:string;reviseFromTurnId?:string;rewrite?:boolean;onAdmitted?:()=>void;disconnected?:()=>boolean;revisionOf?:string;attachments?:string[];contextUsageSource?:ContextUsageSource }

/** One-shot lifetime: durable user turn first, then execution, then durable outcome. */
export class ConversationRun {
  private started=false;
  private cancelled=false;
  private finishing=false;
  private task:AgentTask|undefined;
  private reason='任务已停止，请确认当前页面后再继续';
  private turnId='';
  private partial='';
  private reasoning='';
  private thinkingSince?:number;
  private thinkingMs=0;
  private stopThinking():void{
    if(this.thinkingSince===undefined)return;
    this.thinkingMs+=Math.max(0,this.clock()-this.thinkingSince);
    this.thinkingSince=undefined;
    if(this.checkpointTimer===undefined)this.checkpoint();
  }
  private thinkingSeconds():number|undefined{
    if(!this.reasoning)return;
    const trailing=this.thinkingSince===undefined?0:Math.max(0,this.clock()-this.thinkingSince);
    return Math.floor((this.thinkingMs+trailing)/1000);
  }
  private checkpointTimer:ReturnType<typeof setTimeout>|undefined;
  private writes:Promise<void>=Promise.resolve();
  private storageError:Error|undefined;
  constructor(private repository:ConversationRepository,private request:TurnRequest,
    private factory:(context:ConversationContext,journal:RunJournal)=>AgentTask,private clock:()=>number=()=>0) {}
  stop(reason='任务已停止，请确认当前页面后再继续'):void {
    if(this.finishing || this.cancelled) return;
    this.cancelled=true;this.reason=reason;this.task?.stop();
  }
  private clean(text:string):string {return redactSecrets(text,this.request.secrets);}
  capture(text:string,reasoning=false):void {
    if(this.finishing||!this.turnId)return;
    if(reasoning){
      if(text&&this.thinkingSince===undefined)this.thinkingSince=this.clock();
      this.reasoning=this.clean(text);
    }else{
      this.stopThinking();this.partial=this.clean(text);
    }
    if(this.checkpointTimer===undefined)this.checkpointTimer=setTimeout(()=>{this.checkpointTimer=undefined;this.checkpoint();},750);
  }
  private checkpoint():void {
    const text=this.partial,reasoning=this.reasoning,seconds=this.thinkingSeconds();
    this.writes=this.writes.then(()=>this.repository.progress(this.request.conversationId,this.turnId,text,reasoning,seconds)).catch(e=>{this.storageError=e as Error;this.task?.stop();});
  }
  private async flush():Promise<void>{
    if(this.checkpointTimer!==undefined){clearTimeout(this.checkpointTimer);this.checkpointTimer=undefined;this.checkpoint();}
    await this.writes;if(this.storageError)throw this.storageError;
  }
  /** Persist the last captured partial before a lifecycle transition; never send or resume. */
  async checkpointNow():Promise<void> { if(this.turnId&&!this.finishing) await this.flush(); }
  async run():Promise<string> {
    if(this.started) throw new Error('同一轮不能重复执行');this.started=true;
    let turnId='',partial='';
    try {
      if(this.cancelled) throw new Error('CANCELLED');
      const begun=await this.repository.begin(this.request.conversationId,this.clean(this.request.text),this.clean(this.request.modelLabel),this.request.profileId,this.request.mode,this.request.runId,this.request.reviseFromTurnId,this.request.attachments,this.request.contextUsageSource?.contextWindow,this.request.rewrite,this.request.references);
      turnId=begun.turnId;this.turnId=turnId;this.request.onAdmitted?.();
      if(this.request.revisionOf)await this.repository.annotate(this.request.conversationId,turnId,{revisionOf:this.request.revisionOf});
      if(this.cancelled) throw new Error('CANCELLED');
      this.task=this.factory(begun.context,async event=>{
        if(event.kind==='completionReview'&&event.reviewFailures){
          await this.repository.annotate(this.request.conversationId,turnId,{reviewFailures:event.reviewFailures});
          return;
        }
        if(event.kind==='usage'&&event.usage){await this.repository.annotate(this.request.conversationId,turnId,{usage:event.usage,contextUsageSource:this.request.contextUsageSource});return;}
        if(event.kind==='context'){await this.repository.annotate(this.request.conversationId,turnId,{contextNote:event.text});return;}
        this.stopThinking();
        if(event.kind==='reply') {
          partial=this.clean(event.text);this.partial=partial;
          const sources=event.sources?.filter(s=>this.clean(s.url)===s.url).map(s=>({url:s.url,title:this.clean(s.title)}));
          await this.flush();await this.repository.progress(this.request.conversationId,turnId,partial,this.reasoning,this.thinkingSeconds(),sources);return;
        }
        if(this.cancelled) throw new Error('CANCELLED');
        await this.flush();await this.repository.step(this.request.conversationId,turnId,{...event,detail:event.detail?this.clean(event.detail):undefined});
        if(this.cancelled) throw new Error('CANCELLED');
      });
      const result=await this.task.run(this.clean(this.request.text));
      if(this.cancelled) throw new Error('CANCELLED');
      this.stopThinking();this.finishing=true;
      await this.flush();
      await this.repository.finish(this.request.conversationId,turnId,'completed',this.clean(result));
      return this.clean(result);
    } catch(e) {
      this.task?.stop();
      try{await this.flush();}catch(_){}
      partial=this.partial||partial;
      const cancelled=this.cancelled || (e instanceof Error && e.message==='CANCELLED');
      const detail=!cancelled&&this.request.mode==='chat'?terminalModelFailureNotice(e):'';
      const notice=cancelled?this.reason:'本轮未完成。请检查连接和配置后再发送；不会自动重复执行。'+(detail?' '+detail:'');
      if(turnId) {
        try {await this.repository.finish(this.request.conversationId,turnId,cancelled?'stopped':'failed',partial,this.clean(notice)+(partial?' 已保留收到的部分内容，不代表任务已完成。':''),
          !cancelled&&!this.storageError&&!partial&&!this.reasoning&&this.request.disconnected?.()===true);}
        catch (_) {throw new Error('本轮已停止，但最终记录未能保存。重启后会标为中断；请先检查设备状态。');}
      }
      if(cancelled) throw new Error(this.clean(this.reason));
      throw new Error(this.clean(e instanceof Error?e.message:'会话执行失败'));
    } finally {if(this.checkpointTimer!==undefined)clearTimeout(this.checkpointTimer);this.finishing=true;this.task=undefined;this.request.secrets=[];}
  }
}

// Ported from agent/runtime/RetryWindows.kt and agent/model/{AgentModelRetry,RetryAfter37}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { HttpTransport } from '../../model';
import { AgentModelFailure } from '../../eta/protocol/agentModelFailure';

const maxRetries=8,limitMs=60000;
export interface RetryTick {id:string;seconds:number;noticeId?:string;progress?:string}
export interface RetrySeries {first:number;round:number;attempt:number;max:number}
export function retrySeries(rounds?:number[]):RetrySeries[]{
  const groups:RetrySeries[]=[];
  for(const round of rounds||[]){
    const last=groups[groups.length-1];
    if(last&&round===last.round+1&&last.attempt<last.max){
      last.attempt++;last.round=round;
    }else groups.push({first:round,round,attempt:1,max:maxRetries});
  }
  return groups;
}
export function retrySummary(series:RetrySeries):string{
  return JSON.stringify({round:series.round,attempt:series.attempt,max:series.max});
}
export function appendRetry(rounds:number[],payload:unknown):void{
  const prev=rounds[rounds.length-1]||0;
  if(typeof payload==='string'){
    try{
      const value=JSON.parse(payload);
      if(Number.isSafeInteger(value.round)&&Number.isSafeInteger(value.attempt)&&value.max===maxRetries&&
         value.attempt>=1&&value.attempt<=maxRetries&&value.round-value.attempt>=prev){
        for(let i=value.attempt-1;i>=0;i--)rounds.push(value.round-i);
        return;
      }
    }catch(_){/* Legacy rows carry just a notice. */}
  }
  rounds.push(prev+1);
}
interface RetryWait {id:string;done:(cancelled:boolean)=>void}

/** Only retry an explicit, bounded provider wait. Local failures, missing
 * headers and incomplete streams retain the manual action. No tool, journal
 * operation or previously completed request is executed a second time. */
export class ChatRetryTransport implements HttpTransport {
  private cancelled=false;
  private round=0;
  private live?:RetryWait;
  stream?:HttpTransport['stream'];
  get?:HttpTransport['get'];
  constructor(private inner:HttpTransport,private run:string,private active:()=>boolean,
    private notify:(value?:RetryTick)=>void,private clock:()=>number=Date.now,private record?:(round:number)=>Promise<void>){
    const stream=inner.stream,get=inner.get;
    if(get)this.get=(url,h,options)=>get.call(inner,url,h,options);
    if(stream)this.stream=(url,h,body,chunk,status)=>{
      let exposed=false;
      return this.attempt(()=>stream.call(inner,url,h,body,part=>{
        // A chunk can already contain a tool or reasoning callback.
        exposed=true;return chunk(part);
      },code=>{
        try{status?.(code);}catch(error){exposed=true;throw error;}
      }),()=>exposed);
    };
  }
  post(url:string,headers:Record<string,string>,body:string):Promise<string>{
    return this.attempt(()=>this.inner.post(url,headers,body),()=>false);
  }
  cancel():void{
    this.cancelled=true;
    this.live?.done(true);
    this.inner.cancel();
  }
  now(id:string):boolean{
    const wait=this.live;
    if(!wait||wait.id!==id||this.cancelled||!this.active())return false;
    wait.done(false);
    return true;
  }
  private async attempt<T>(request:()=>Promise<T>,exposed:()=>boolean):Promise<T>{
    for(let n=0;;n++){
      if(this.cancelled)throw Error('CANCELLED');
      const round=++this.round;
      try{return await request();}
      catch(error){
        if(this.cancelled||!this.active()||exposed()||!(error instanceof AgentModelFailure)||
          !error.retryable||!/^HTTP_(408|429|500|502|503|504|524|529)$/.test(error.code))throw error;
        const delay=error.retryAfterMs;
        if(delay===undefined||!Number.isSafeInteger(delay)||delay<0||delay>limitMs||n>=maxRetries)throw error;
        if(this.record)await this.record(round);
        if(delay>0)await this.wait('assistant-'+this.run+'-retry-'+round,delay,round-n,n+1);
        if(!this.active()||this.cancelled)throw Error('CANCELLED');
      }
    }
  }
  private wait(id:string,delay:number,first:number,attempt:number):Promise<void>{
    return new Promise<void>((resolve,reject)=>{
      const end=this.clock()+delay;
      let timer:ReturnType<typeof setTimeout>|undefined;
      const done=(cancelled:boolean):void=>{
        if(this.live?.id!==id)return;
        this.live=undefined;
        if(timer!==undefined)clearTimeout(timer);
        if(cancelled)reject(Error('CANCELLED'));else resolve();
        this.notify();
      };
      this.live={id,done};
      const tick=():void=>{
        if(this.live?.id!==id)return;
        if(this.cancelled||!this.active()){done(true);return;}
        const left=Math.ceil(end-this.clock());
        if(left<=0){done(false);return;}
        timer=setTimeout(tick,(left-1)%1000+1);
        this.notify({id,seconds:Math.ceil(left/1000),noticeId:'assistant-'+this.run+'-retry-'+first,progress:attempt+'/'+maxRetries});
      };
      tick();
    });
  }
}

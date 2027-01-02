// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/AskSession.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { RunControl } from '../../types';
import { IncomingShare } from './incomingShare';

export interface AskEdit { chat:string; original:string; references?:string; start:number; end:number }
export interface AskInput { assistant?:boolean; selection:string; share?:IncomingShare; self?:string; unreadable?:boolean; edit?:AskEdit }
export interface Asked { command:string; body:string }
export interface AskReply extends Asked { stopped?:boolean; busy:boolean; failed:boolean; replace:boolean }
export interface AskState {
  earlierCount?:number; earlier?:Asked[];assistant?:boolean; serial:number; selection:string; files:number; unreadable:boolean; reply?:AskReply; opening:boolean; openError:boolean;
}
export interface AskRequest {
  history?:Asked[];assistant?:boolean; prompt:string; policy:string; control:RunControl; delta:(value:string)=>void;
}
export interface AskPorts {
  complete:(request:AskRequest)=>Promise<string>;
  open:(input:AskInput,question:string,turns:Asked[])=>Promise<boolean>;
  replace:(edit:AskEdit,body:string)=>Promise<boolean>;
  changed:()=>void;
}

// AskSession.kt deliberately budgets only the short answer and prompt. The
// transcript kept for Continue Chat includes the full ordered successful turns.
const answerLimit=24000, earlierTurns=4, earlierText=4000;
export function askPrompt(command:string,selection:string,previous:Asked[]):string{
  const earlier=previous.slice(-earlierTurns).map(t=>({asked:t.command,answered:t.body.slice(0,earlierText)}));
  return command+'\n'+JSON.stringify(earlier.length?{quotation:selection,earlier}:{quotation:selection});
}
function complete(reply:AskReply|undefined):boolean{
  return !!reply&&!reply.busy&&!reply.stopped&&!reply.failed&&!!reply.body.trim();
}

export class AskSession49 {
  private serial=0;
  // A card can be recreated while the same AskSession is still alive. Do not persist
  // selected private text to disk or start a request just to reconstruct the editor.
  private draft='';
  question(serial:number):string{return this.input&&serial===this.serial?this.draft:'';}
  retainQuestion(serial:number,value:string):void{
    if(this.input&&!this.input.assistant&&serial===this.serial&&!this.opening&&!this.run)this.draft=value;
  }
  private pending:AskInput[]=[];
  private input?:AskInput;
  private earlier:Asked[]=[];
  private entryUsed=false;
  assistantScope():string{return this.input?.assistant?'assistant-'+String(this.serial):'';}
  stopAssistant():boolean{
    const active=this.run,reply=this.reply;
    if(!this.input?.assistant||!active||!reply?.busy)return false;
    this.run=undefined;reply.busy=false;reply.stopped=true;
    active.stop();this.ports.changed();return true;
  }
  private run?:RunControl;
  private reply?:AskReply;
  private opening=false;
  private openError=false;
  constructor(private ports:AskPorts){}
  present(input:AskInput):void{
    if(this.input){this.pending.push(input);return;}
    this.serial++;this.input=input;this.entryUsed=false;
    this.ports.changed();
  }
  snapshot():AskState|undefined{
    const input=this.input;
    if(!input)return;
    return {...(input.assistant?{assistant:true,earlierCount:this.earlier.length,earlier:this.earlier.slice(-2).map(item=>({...item}))}:{}),serial:this.serial,selection:input.selection,files:input.share?.files.length??0,unreadable:!!input.unreadable,
      reply:this.reply?{...this.reply}:undefined,opening:this.opening,openError:this.openError};
  }
  close():boolean{
    if(!this.input)return false;
    if(this.opening)return true;
    const active=this.run;
    this.run=undefined;this.reply=undefined;this.earlier=[];this.entryUsed=false;this.openError=false;
    this.draft="";
    this.serial++;this.input=this.pending.shift();
    active?.stop();this.ports.changed();return true;
  }
  async submit(command:string,rewrite:boolean,policy:string):Promise<void>{
    const input=this.input, prior=this.reply;
    command=command.trim();
    if(!input||(!input.selection&&!input.assistant)||input.share?.files.length||!command||this.run||this.opening)return;
    if(prior&&complete(prior))this.earlier.push({command:prior.command,body:prior.body});
    const attach=input.assistant&&!this.entryUsed&&!this.earlier.length&&!!input.selection;
    if(input.assistant)this.entryUsed=true;
    const control=this.run=new RunControl();
    const reply=this.reply={command,body:'',busy:true,failed:false,replace:false} as AskReply;
    this.openError=false;this.ports.changed();
    try{
      if(!policy.trim())throw Error('Missing quotation policy');
      if(this.run!==control)return;
      const prompt=input.assistant&&!attach?command:askPrompt(command,input.selection,this.earlier);
      const answer=await this.ports.complete({
        assistant:input.assistant,history:input.assistant?this.earlier.slice():undefined,prompt,policy,control,delta:value=>{
        if(this.run!==control||control.cancelled||!input.assistant&&reply.body.length>=answerLimit)return;
        reply.body+=input.assistant?value:value.slice(0,answerLimit-reply.body.length);
        this.ports.changed();
      }});
      if(this.run!==control)return;
      const result=(input.assistant?answer:answer.slice(0,answerLimit)).replace(/[\uD800-\uDBFF]$/,'');
      reply.failed=!result.trim();
      if(!reply.failed)reply.body=result;
      reply.replace=!!input.edit&&rewrite&&!reply.failed&&answer===result;
    }catch(_){
      if(this.run===control)reply.failed=true;
    }finally{
      if(this.run===control){this.run=undefined;reply.busy=false;this.ports.changed();}
    }
  }
  async prepare(question:string,replace=false):Promise<boolean>{
    const input=this.input,r=this.reply;
    if(!input||(!input.assistant&&!input.selection&&!input.share?.files.length)||this.opening||this.run)return false;
    if(replace&&(!input.edit||!r?.replace||!complete(r)||(question.trim()&&question.trim()!==r.command)))return false;
    this.openError=false;this.opening=true;this.ports.changed();
    let ok=false;
    try{
      const transcript=r&&complete(r)?[...this.earlier,{command:r.command,body:r.body}]:[];
      ok=replace?await this.ports.replace(input.edit!,r!.body):await this.ports.open(input,question.trim(),transcript);
    }catch(_){ok=false;}
    this.opening=false;
    if(ok)this.close();
    else{this.openError=true;this.ports.changed();}
    return ok;
  }
}

// Ported from Android DesktopSessionControls.kt, DesktopBridgeProtocol.kt, DesktopSessionState.kt @ bc97071
export type DeskFrame=Record<string,unknown>;
export function object(x:unknown):DeskFrame{return x&&typeof x==='object'&&!Array.isArray(x)?x as DeskFrame:{};}
export function list(x:unknown):DeskFrame[]{return Array.isArray(x)?x.map(object):[];}
export function str(x:unknown):string{return typeof x==='string'?x:'';}
export function seq(x:unknown):number{return typeof x==='number'&&Number.isSafeInteger(x)&&x>=0?x:-1;}
export function num(x:unknown):number{return Math.max(0,seq(x));}

export interface DeskOption {value:string;name:string;description:string}
export interface DeskGoal {objective:string;phase:string;rounds:number;maxRounds:number;reason:string}
export interface DeskJob {id:string;kind?:string;startedAt?:number;label:string;status:string;detail:string;progress:string;exit?:number}
export interface DeskJobOutput {text:string;gap:boolean;next:number;running:boolean}
export interface DeskTask {ready?:boolean;id:string;label:string;description:string;owner:string;blockedBy:string[];status:string}
export interface DeskControls {
  permission:string;permissions:DeskOption[];plan:boolean;planPending:boolean;planReply:string;
  goal:DeskGoal|null;jobs:DeskJob[];team:boolean;tasks:DeskTask[];failure:string;
}
export function emptyControls():DeskControls{
  return {permission:'',permissions:[],plan:false,planPending:false,planReply:'',goal:null,
    jobs:[],team:false,tasks:[],failure:''};
}
export function needsPermissionConfirmation(value:string):boolean{
  return value.includes('full-access')||value.startsWith('danger');
}
export function deskJob(job:DeskFrame):DeskJob{
  const value:DeskJob={id:str(job.id),label:str(job.label)||str(job.id),status:str(job.status)||'running',detail:str(job.detail),
    progress:str(job.progress),exit:typeof job.exitCode==='number'?job.exitCode:undefined};
  if(str(job.kind))value.kind=str(job.kind);
  if(num(job.startedAt))value.startedAt=num(job.startedAt);
  return value;
}
// Only a job explicitly reported as a terminal has terminal session semantics.
// Never infer a type from user-provided labels, command lines or the log body.
export function terminalJob(job:DeskJob):boolean{return job.kind==='terminal'||job.kind==='pty';}
export function terminalClosed(job:DeskJob):boolean{
  if(!terminalJob(job))return false;
  if(job.status==='closed'||job.status==='exited')return true;
  return Number.isInteger(job.exit)&&['stopped','killed','completed','failed'].includes(job.status);
}
export function sameJobRun(first:DeskJob,other:DeskJob|undefined):boolean{
  return !!other&&first.id===other.id&&first.startedAt===other.startedAt;
}
export function projectControls(previous:DeskControls,frame:DeskFrame):DeskControls{
  const state={...previous};
  if('permission' in frame)state.permission=str(object(frame.permission).currentValue);
  if('plan' in frame){
    const plan=object(frame.plan);
    state.planPending=plan.pending===true;
    state.plan=state.planPending?plan.active!==true:plan.active===true;
  }
  if('goal' in frame){
    const goal=object(frame.goal);
    state.goal=goal.objective?{objective:str(goal.objective),phase:str(goal.phase),
      rounds:num(goal.rounds),maxRounds:num(goal.maxRounds),reason:str(goal.blockedReason)}:null;
  }
  if('jobs' in frame)state.jobs=list(frame.jobs).map(deskJob).filter(job=>!!job.id);
  if('team' in frame){
    const team=object(frame.team);
    state.team=team.enabled===true;state.failure=str(team.failure);
    state.tasks=list(team.tasks).filter(task=>!!str(task.id)).map(task=>({id:str(task.id),label:str(task.subject),ready:task.ready===true,
      description:str(task.description),owner:str(task.owner),status:str(task.status),
      blockedBy:Array.isArray(task.blockedBy)?task.blockedBy.map(str).filter(Boolean):[]}));
  }
  return state;
}

export function activeJob(job:DeskJob):boolean{return job.status==='running'||job.status==='stopping';}
export function jobResult(job:DeskJob):'running'|'failed'|'done'|'paused'{
  if(activeJob(job))return 'running';
  if(job.status==='failed'||(job.status==='completed'&&!!job.exit))return 'failed';
  return job.status==='completed'?'done':'paused';
}

// DesktopSessionControls.kt OUTPUT_KEEP is the size of the on-screen log tail,
// not a server history or transport limit. Keep an explicit warning after a gap.
const outputKeep=96*1024;
export interface JobTranscript {text:string;gap:boolean}
export function appendJobLog(previous:JobTranscript,page:DeskJobOutput):JobTranscript{
  const joined=previous.text+page.text;
  let start=Math.max(0,joined.length-outputKeep);
  if(start>0&&joined.charCodeAt(start)>=0xdc00&&joined.charCodeAt(start)<=0xdfff)start++;
  return {text:joined.slice(start),gap:previous.gap||page.gap||start>0};
}

// A session with both the model picker and management actions uses a compact
// overview. Older hosts without a model catalog retain direct inline controls.
export function desktopOverview(modelGroups:number,features:readonly string[]):boolean{
  return modelGroups>0&&features.some(feature=>feature==='permissions'||feature==='goal'||feature==='jobs');
}

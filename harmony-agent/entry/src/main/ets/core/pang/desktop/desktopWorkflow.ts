// Ported from DesktopChatProjector.kt / WorkflowRunCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DeskFrame,seq,str} from './desktopControls';

export type WorkflowState='running'|'completed'|'failed'|'cancelled'|'interrupted';
export type WorkflowMode='abnormal'|'running'|'clean';
export interface WorkflowMember {number:number;label:string;state:WorkflowState;child:string}
export interface WorkflowCount {state:WorkflowState;count:number}
export interface WorkflowPhase {phase:string|null;members:WorkflowMember[];mode:WorkflowMode;summary:WorkflowCount[]}
export interface WorkflowRun {id:string;name:string;state:WorkflowState;count:number;mode:WorkflowMode;phases:WorkflowPhase[]}
export interface WorkflowEvent {
  id:string;op:string;name:string;member:number;label:string;child:string;phase:string|null;outcome:string;stop:string;
}
interface ProjectionRow {seq:number;kind:string;trace?:{turn:number};reason?:string;event?:WorkflowEvent}
export function workflowEvent(frame:DeskFrame):WorkflowEvent|undefined{
  const op=str(frame.op),id=str(frame.runId),member=seq(frame.member);
  if(!id||!['run-start','agent-start','agent-end','run-end'].includes(op)||op.startsWith('agent-')&&member<0)return;
  return {op,id,member,name:str(frame.name),phase:typeof frame.phase==='string'?frame.phase:null,
    child:str(frame.childId),label:str(frame.label),outcome:str(frame.outcome),stop:str(frame.stopReason)};
}
function mode(states:WorkflowState[]):WorkflowMode{
  if(states.some(s=>s!=='running'&&s!=='completed'))return 'abnormal';
  return states.includes('running')?'running':'clean';
}
function phaseSummary(members:WorkflowMember[]):WorkflowCount[]{
  const states:WorkflowState[]=['running','failed','cancelled','interrupted'];
  const counts:WorkflowCount[]=states.map(state=>({state,count:members.filter(m=>m.state===state).length})).filter(c=>c.count>0);
  const done=members.filter(m=>m.state==='completed').length;
  if(!counts.length||done&&counts.some(c=>c.state==='interrupted'))counts.unshift({state:'completed',count:done});
  return counts;
}

export function workflowCards(rows:ProjectionRow[]):Map<number,WorkflowRun>{
  const starts=new Map<string,{at:number;turn?:number;name:string}>(),events=new Map<string,WorkflowEvent[]>();
  const interrupted=new Set<number>();
  let turn:number|undefined;
  for(const row of rows){
    if(row.kind==='turn_start')turn=row.trace?.turn;
    if(row.kind==='turn_end'){
      const ended=row.trace?.turn??turn;
      if(ended!==undefined&&(row.reason==='interrupted'||row.reason==='forked'))interrupted.add(ended);
      turn=undefined;
    }
    const event=row.event;
    if(!event)continue;
    if(event.op==='run-start'){
      if(!starts.has(event.id))starts.set(event.id,{at:row.seq,turn,name:event.name});
    }else{
      const entries=events.get(event.id)||[];
      entries.push(event);events.set(event.id,entries);
    }
  }
  const cards=new Map<number,WorkflowRun>();
  for(const [id,start] of starts){
    const idle:WorkflowState=start.turn!==undefined&&interrupted.has(start.turn)?'interrupted':'running';
    let state:WorkflowState=idle;
    const members=new Map<number,{phase:string|null;entry:WorkflowMember}>();
    for(const event of events.get(id)||[]){
      if(event.op==='agent-start'){
        members.set(event.member,{phase:event.phase,entry:{number:event.member,child:event.child,label:event.label,state:idle}});
      }else if(event.op==='agent-end'){
        const member=members.get(event.member);
        if(member)member.entry.state=event.outcome==='cancelled'||event.outcome==='failed'?event.outcome:'completed';
      }else if(event.op==='run-end'){
        state=event.stop==='cancelled'?'cancelled':event.stop==='error'?'failed':'completed';
      }
    }
    const groups=new Map<string|null,WorkflowMember[]>();
    for(const member of members.values()){
      const group=groups.get(member.phase)||[];
      group.push(member.entry);groups.set(member.phase,group);
    }
    const phases:WorkflowPhase[]=[];
    for(const [phase,group] of groups)phases.push({phase,members:group,mode:mode(group.map(m=>m.state)),summary:phaseSummary(group)});
    const all:WorkflowState[]=[state,...Array.from(members.values()).map(m=>m.entry.state)];
    cards.set(start.at,{id,name:start.name,state,phases,mode:mode(all),count:members.size});
  }
  return cards;
}

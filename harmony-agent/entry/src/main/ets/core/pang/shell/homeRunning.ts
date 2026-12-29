// Ported from ui/app/hub/ChatHubTab.kt (RunningStrip) @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController,ShellState } from '../../foundation/controller';
import { LocalTaskRow,localTasksFor } from '../../tasks/localTaskView';

export interface HomeRun { task:LocalTaskRow;extra:number;detail:string;step?:number }
export function runningAtHome(controller:FoundationController|undefined,state:ShellState,keyboard:boolean):HomeRun[]{
  if(!controller||keyboard||!state.ready||state.chat.active||state.chat.rows.length||
    state.chat.messageEdit||!controller.runtime.active())return [];
  const tasks=localTasksFor(controller,state).rows;
  if(!tasks.length)return [];
  const task=tasks[0];
  const run=controller.runtime.activity(task.conversationId);
  if(!run?.active||run.id!==task.runId||run.conversationId!==task.conversationId)return [];
  // Only final-answer deltas. No draft, private reasoning, credential or provider metadata.
  const detail=run.reply.trimEnd().split(/\r?\n/).pop()?.trim()??'';
  if(run.plan)return [{task,extra:tasks.length-1,step:run.plan.current,detail:detail||run.plan.text}];
  return [{task,extra:tasks.length-1,detail}];
}

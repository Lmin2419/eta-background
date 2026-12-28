// 随身助手原创代码：PANG 40 D1/D6 的本机聊天运行投影。
// The existing controller owns execution. This module neither starts nor schedules tasks.
import { ChatView, FoundationController, ShellState } from '../foundation/controller';

export type LocalTaskPhase = 'preparing' | 'replying' | 'organizing' | 'stopping';
export type LocalTaskAvailability = 'unavailable' | 'idle' | 'active' | 'unmapped';

export interface LocalTaskConversation {
  id: string;
  title: string;
}

/** Narrow input contract: no message, reply, provider config, error detail or history. */
export interface LocalTaskActivity {
  id: string;
  conversationId: string;
  active: boolean;
  phase: string;
}

export interface LocalTaskRow {
  conversationId: string;
  runId: string;
  title: string;
  phase: LocalTaskPhase;
  current: boolean;
}

export interface LocalTaskView {
  availability: LocalTaskAvailability;
  rows: LocalTaskRow[];
  busy: boolean;
}

export function unavailableLocalTaskView(): LocalTaskView {
  return { availability: 'unavailable', rows: [], busy: true };
}

/** Only fixed labels are emitted; runtime diagnostic prose is not displayed as a task status. */
export function taskPhase(phase: string): LocalTaskPhase {
  switch (phase) {
    case '正在准备': return 'preparing';
    case '正在整理上下文': return 'organizing';
    case '正在停止…': return 'stopping';
    default: return 'replying';
  }
}

/**
 * The runtime can answer activity(id) and active(), but cannot enumerate all runs. The caller
 * supplies known conversation identities, plus the actual selected identity (which may still
 * be awaiting its first durable turn). If the runtime says active but no row is resolvable,
 * expose that gap instead of manufacturing a task or declaring idle.
 */
export function projectLocalTasks(
  ready: boolean,
  busy: boolean,
  anyActive: boolean,
  current: LocalTaskConversation,
  known: LocalTaskConversation[],
  activity: (id: string) => LocalTaskActivity | undefined,
): LocalTaskView {
  if (!ready) return unavailableLocalTaskView();
  if (!anyActive) return { availability: 'idle', rows: [], busy };
  const rows: LocalTaskRow[] = [];
  const seen = new Set<string>();
  // Prefer the repository title if it is known; never derive one from model output or a message.
  const currentTitle = known.find(c => c.id === current.id)?.title ?? current.title;
  const candidates: LocalTaskConversation[] = [{ id: current.id, title: currentTitle }, ...known];
  for (const conversation of candidates) {
    const id = conversation.id;
    if (!id || seen.has(id)) continue;
    seen.add(id);
    const run = activity(id);
    if (!run?.active || run.conversationId !== id || !run.id) continue;
    rows.push({
      conversationId: id, runId: run.id, title: conversation.title,
      phase: taskPhase(run.phase), current: id === current.id,
    });
  }
  return { availability: rows.length ? 'active' : 'unmapped', rows, busy };
}

/** Live adapter for the production shell. Use the unfiltered repository list, not its search UI. */
export function localTasksFor(controller: FoundationController | undefined, shell: ShellState): LocalTaskView {
  if (!controller || !shell.ready) return unavailableLocalTaskView();
  const id = controller.ports.chats.selectedId;
  const current: LocalTaskConversation = { id, title: shell.chat.id === id ? shell.chat.title : '' };
  return projectLocalTasks(shell.ready, shell.busy, controller.runtime.active(), current,
    controller.ports.chats.list().map(c => ({ id: c.id, title: c.title })),
    (conversationId: string): LocalTaskActivity | undefined => {
      const run = controller.runtime.activity(conversationId);
      return run ? { id: run.id, conversationId: run.conversationId, active: run.active, phase: run.phase } : undefined;
    });
}

/** Recheck the live identity before any user action, including a delayed tap on an old row. */
function matchingRun(controller: FoundationController, row: LocalTaskRow): LocalTaskActivity | undefined {
  const run = controller.runtime.activity(row.conversationId);
  if (!run?.active || run.conversationId !== row.conversationId || run.id !== row.runId) return undefined;
  return { id: run.id, conversationId: run.conversationId, active: run.active, phase: run.phase };
}

/** Explicitly opening the already-existing local conversation does not issue a model request. */
export async function openLocalTask(controller: FoundationController, row: LocalTaskRow): Promise<boolean> {
  if (!matchingRun(controller, row)) return false;
  await controller.selectConversation(row.conversationId);
  return controller.ports.chats.selectedId === row.conversationId && controller.navigation.screen === 'chat';
}

/**
 * Never switch conversations in order to stop one. Only the already-selected exact live run can
 * reach the existing composer Stop path (which retains its own queue/stop semantics).
 * True means the stop intent was issued, not that the run already settled.
 */
export function stopSelectedLocalTask(controller: FoundationController, row: LocalTaskRow): boolean {
  if (controller.ports.chats.selectedId !== row.conversationId) return false;
  const run = matchingRun(controller, row);
  if (!run || taskPhase(run.phase) === 'stopping') return false;
  controller.stop();
  return true;
}

export interface CapsuleAction {
  kind:'idle'|'stop'|'stopping'|'retry'|'failed'|'queued';
  conversationId:string;
  id:string;
  queued:number;
  inlineFailure?:boolean;
}

/** The failure belongs to the last turn. When its real notice is present
 * the action lives there, so a sticky duplicate cannot obscure history. */
export function inlineFailureId(chat:ChatView):string{
  const last=chat.rows[chat.rows.length-1],message=chat.messages[chat.messages.length-1];
  if(!last||last.active||last.resultStatus!=='failed'||!message||message.kind!=='notice'||
    message.running||message.code!=='RuntimeFailed'||message.id!==last.id+'-notice')return '';
  return last.id;
}

export function capsuleAction(shell:ShellState,tasks:LocalTaskView):CapsuleAction{
  const chat=shell.chat,queued=chat.queuedMessages.length;
  const action:CapsuleAction={kind:'idle',conversationId:chat.id,id:'',queued};
  if(!shell.ready||shell.busy||shell.screen!=='chat'||shell.drawer||shell.linePages.length||
    shell.localPanel||shell.sheet!=='none'||chat.messageSelection.active||chat.messageEdit||shell.mutation)return action;
  const row=tasks.rows.find(r=>r.current&&r.conversationId===chat.id);
  if(row)return {...action,id:row.runId,kind:row.phase==='stopping'?'stopping':'stop'};
  if(chat.active)return action;
  if(queued)return {...action,id:chat.queuedMessages[0].id,kind:'queued'};
  const last=chat.rows[chat.rows.length-1];
  if(!last||last.resultStatus!=='failed'||last.active)return action;
  const retry=!!last.reply||chat.failedRetryNoticeIds.includes(last.id+'-notice');
  return {...action,id:last.id,kind:retry?'retry':'failed',inlineFailure:inlineFailureId(chat)===last.id};
}

/** A tap from an old render must never stop or regenerate the replacement turn. */
export async function performCapsuleAction(controller:FoundationController,expected:CapsuleAction):Promise<boolean>{
  const shell=controller.snapshot(),tasks=localTasksFor(controller,shell),latest=capsuleAction(shell,tasks);
  if(!expected.id||expected.kind!==latest.kind||expected.id!==latest.id||expected.conversationId!==latest.conversationId)return false;
  if(latest.kind==='stop'){
    const row=tasks.rows.find(r=>r.current&&r.runId===latest.id);
    return !!row&&stopSelectedLocalTask(controller,row);
  }
  if(latest.kind==='queued'){await controller.steerQueued(latest.id);return true;}
  if(latest.kind==='retry'){
    const last=shell.chat.rows[shell.chat.rows.length-1];
    if(!last.reply&&!controller.canRetryFailedNotice(latest.conversationId,latest.id+'-notice'))return false;
    await controller.requestMessageMutation(latest.id+'-user','regenerate');return true;
  }
  return false;
}

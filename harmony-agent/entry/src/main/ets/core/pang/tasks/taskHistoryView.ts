// Local task history entry, based on Android TasksScreen completed row navigation @ bc970716.
// Only reads durable local chat metadata and honors an explicit row tap. No dispatch.
import type { FoundationController, ShellState } from '../../foundation/controller';
import { CompletedLocalChatRecord, completedLocalChatRecords, resolveCompletedChatSelection } from './completedChatRecords';

export function completedTasksFor(controller:FoundationController|undefined,shell:ShellState):CompletedLocalChatRecord[]|null{
  if(!controller||!shell.ready)return null;
  return completedLocalChatRecords(controller.ports.chats.completedLocalChatMetadata());
}

function taskPageVisible(shell:ShellState):boolean{
  const top=shell.linePages[shell.linePages.length-1];
  return !shell.drawer&&!shell.localPanel&&shell.sheet==='none'&&!shell.mutation&&!shell.paneMutation&&
    (top?top.name==='Tasks':shell.screen==='tasks');
}

/** Stale/hidden/busy row clicks do not select another conversation or start a reply. */
export async function openCompletedLocalTask(controller:FoundationController,row:CompletedLocalChatRecord):Promise<boolean>{
  const shell=controller.snapshot();
  if(!taskPageVisible(shell))return false;
  const target=resolveCompletedChatSelection(row,completedTasksFor(controller,shell),shell.busy);
  if(!target)return false;
  await controller.selectConversation(target);
  return controller.ports.chats.selectedId===target&&controller.navigation.screen==='chat'&&controller.navigation.linePages.size===0;
}

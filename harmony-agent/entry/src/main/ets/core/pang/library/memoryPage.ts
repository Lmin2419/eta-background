// Pure user-initiated Done action policy from fixed Android AgentMemoryScreen.kt @ bc970716.
import type {MemoryUiState} from '../../eta/memory/agentMemoryStore';
export type MemoryDoneAction='blocked'|'preview'|'save';
export function memoryDoneAction(state:MemoryUiState):MemoryDoneAction {
 if(state.mode!=='edit'||state.isLoading||state.isSaving)return 'blocked';
 if(!state.hasUnsavedChanges)return 'preview';
 return state.canSave?'save':'blocked';
}
export function memoryDoneSaved(state:MemoryUiState):boolean{
 return !state.isLoading&&!state.isSaving&&!state.hasUnsavedChanges&&state.notice==='saved';
}

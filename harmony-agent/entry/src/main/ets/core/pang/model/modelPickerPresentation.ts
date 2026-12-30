// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentModelPicker.kt,
// HomeConversationTopBar.kt and EtaEffortSlider.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AgentModelOptionUi, AgentModelPickerUiState } from '../../eta/modelPicker';
import type { ModelProfile } from '../../profiles';
import { REASONING_EFFORTS, ReasoningEffort } from '../../eta/protocol/providerTypes';
import { foundationReasoningChoices } from '../../eta/foundationReasoningConfig';
export interface PickerCapabilities { vision:boolean; reasoning:boolean; tools:boolean }
export function pickerShowsSearch(picker:AgentModelPickerUiState):boolean {
  return picker.providerGroups.reduce((n,group)=>n+group.models.length,0)>6;
}
export function pickerCapabilities(profiles:readonly ModelProfile[], option:AgentModelOptionUi):PickerCapabilities {
  const p=profiles.find(profile=>profile.id===option.providerId);
  if(!p||p.isEnabled===false)return {vision:false,reasoning:false,tools:false};
  const m=p.metadata?.find(item=>item.id===option.modelId);
  if(m?.enabled===false)return {vision:false,reasoning:false,tools:false};
  return {vision:m?.vision===true, reasoning:foundationReasoningChoices(p,option.modelId).length>0, tools:m?.toolCall===true};
}
export interface EffortSnapshot {
  chatId:string; profileId:string; modelId:string; locked:boolean; efforts:ReasoningEffort[];
}
export type SliderChoice=ReasoningEffort|null;
export function pickerEffortLevels(efforts:readonly ReasoningEffort[]):SliderChoice[] {
  // Reasoning.kt orders OFF before DEFAULT, then the available ranked
  // levels. The protocol adapter can return DEFAULT first.
  const levels=REASONING_EFFORTS.filter(level=>efforts.includes(level));
  return levels.length?[null,...levels]:[];
}
/** No automatic submission, unsupported effort or stale chat/model. Null is the existing inherit state. */
export function commitPickerEffort(opened:EffortSnapshot,current:EffortSnapshot,index:number):SliderChoice|undefined{
  if(opened.locked||current.locked||!current.chatId||opened.chatId!==current.chatId||
    opened.profileId!==current.profileId||opened.modelId!==current.modelId||
    opened.efforts.join(':')!==current.efforts.join(':')||!Number.isInteger(index))return undefined;
  return pickerEffortLevels(current.efforts)[index];
}

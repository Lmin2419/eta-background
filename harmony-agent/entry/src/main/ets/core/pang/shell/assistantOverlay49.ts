// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/AssistantOverlaySettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ModelProfile } from '../../profiles';
import { RuntimePreferences } from '../../eta/runtimePreferences';
import { foundationReasoningChoices } from '../../eta/foundationReasoningConfig';
import { ReasoningEffort } from '../../eta/protocol/providerTypes';
import { auxiliaryModels, AuxiliaryModel } from '../chat/conversationTitle';

export interface AssistantChoice49 {
  primaryName:string;
  customKey:string;
  unavailable:boolean;
  customName:string;
  target?:AuxiliaryModel;
  choices:ReasoningEffort[];
  effort:ReasoningEffort|null;
}
function display(item?:AuxiliaryModel):string{
  return item?.profile.metadata?.find(m=>m.id===item.model)?.name?.trim()||item?.model||'';
}
/** Resolve against enabled models on every use. Keep a temporarily disabled preference on disk. */
export function assistantChoice49(profiles:ModelProfile[],primaryId:string,prefs:RuntimePreferences):AssistantChoice49{
  const models=auxiliaryModels(profiles);
  const primary=models.find(m=>m.profile.id===primaryId&&m.model===m.profile.model);
  const chosen=models.find(m=>m.key===prefs.assistantModel);
  const target=chosen||primary;
  const choices=target?foundationReasoningChoices(target.profile,target.model):[];
  return {primaryName:display(primary),unavailable:!!prefs.assistantModel&&!chosen,customKey:chosen?.key||'',customName:chosen?chosen.provider+' / '+display(chosen):'',
    target,choices,effort:prefs.assistantEffort&&choices.includes(prefs.assistantEffort)?prefs.assistantEffort:null};
}
export function assistantModelPatch(profiles:ModelProfile[],primaryId:string,prefs:RuntimePreferences,key:string):Partial<RuntimePreferences>{
  const next=assistantChoice49(profiles,primaryId,{...prefs,assistantModel:key});
  if(key&&!next.customKey)throw Error('ASSISTANT_MODEL_UNAVAILABLE');
  return {assistantModel:key,assistantEffort:next.effort};
}

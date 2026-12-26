// Credential-free management-only projection; no host or production route imports this candidate.
import { projectModelPicker, type PickerProvider } from '../../eta/modelPicker';
import { REASONING_EFFORTS, type ReasoningEffort } from '../../eta/protocol/providerTypes';
import type { PresetTarget } from './modelPresets';

/** From the already authoritative, unfiltered picker projection, never from a search result.
 * The only optional effort evidence is the existing current local pair's known choices. */
export interface PresetEffortReceipt {
  profileId:string;
  modelId:string;
  efforts:readonly ReasoningEffort[];
  locked:boolean;
}
export interface PresetModelAvailability {
  profileId:string;
  modelId:string;
  label:string;
  /** null = no authoritative effort evidence, not a supported default. */
  knownEfforts:readonly ReasoningEffort[]|null;
}
function clean(value:string,max:number):boolean{
  return value.trim().length>0&&value.length<=max&&!/[\u0000-\u001f\u007f]/.test(value);
}
function identity(profileId:string,modelId:string):string{return JSON.stringify([profileId,modelId]);}

/** Input is the complete existing PickerProvider projection (as foundationPickerProviders returns),
 * not ShellState, ModelProfile, conversation rows, or filterModelGroups results.
 * Reuse existing eligibility gates; never infer capability from label, source or model ID. */
export function projectPresetAvailability(
  fullProviders:readonly PickerProvider[], currentEffort:PresetEffortReceipt|null=null
):PresetModelAvailability[]{
  const picker=projectModelPicker(fullProviders.slice(),null,null);
  const duplicates=new Map<string,number>();
  const candidates:PresetModelAvailability[]=[];
  for(const group of picker.providerGroups){
    for(const option of group.models){
      if(option.providerId!==group.providerId)continue;
      const key=identity(option.providerId,option.modelId);
      duplicates.set(key,(duplicates.get(key)||0)+1);
      if(!clean(option.providerId,128)||!clean(option.modelId,256)||!clean(option.displayName,256))continue;
      const exactReceipt=currentEffort!==null&&!currentEffort.locked&&
        currentEffort.profileId===option.providerId&&currentEffort.modelId===option.modelId&&
        currentEffort.efforts.every(effort=>REASONING_EFFORTS.includes(effort));
      candidates.push({profileId:option.providerId,modelId:option.modelId,label:option.displayName,
        knownEfforts:exactReceipt?[...new Set(currentEffort.efforts)]:null});
    }
  }
  return candidates.filter(row=>duplicates.get(identity(row.profileId,row.modelId))===1);
}

/** Resolve metadata only; cannot change current model or effort. Inherit is distinct
 * from an explicit effort; unknown evidence or a removed profile fails closed. */
export function availablePresetMetadata(
  availability:readonly PresetModelAvailability[], target:PresetTarget
):PresetModelAvailability|null{
  const matching=availability.filter(row=>row.profileId===target.profileId&&row.modelId===target.modelId);
  if(matching.length!==1)return null;
  const row=matching[0];
  if(target.effort!==null&&(!REASONING_EFFORTS.includes(target.effort)||!row.knownEfforts?.includes(target.effort)))return null;
  return {profileId:row.profileId,modelId:row.modelId,label:row.label,
    knownEfforts:row.knownEfforts===null?null:row.knownEfforts.slice()};
}

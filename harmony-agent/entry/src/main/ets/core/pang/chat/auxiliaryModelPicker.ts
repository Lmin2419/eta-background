// Ported from ui/screens/subagent/SubagentSettingsScreen.kt and ui/model/AgentModelPickerUiState.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ModelSearchQuery } from '../../eta/modelPicker';
import { ModelProfile } from '../../profiles';
import { auxiliaryModels } from './conversationTitle';

export interface AuxiliaryOption {
  key:string;
  profile:string;
  provider:string;
  model:string;
  name:string;
}
export interface AuxiliaryGroup {
  id:string;
  name:string;
  options:AuxiliaryOption[];
}
export function auxiliaryGroups(profiles:ModelProfile[]):AuxiliaryGroup[]{
  const groups=new Map<string,AuxiliaryGroup>();
  for(const profile of profiles){
    const names=new Map<string,string>();
    for(const row of profile.metadata||[])if(row.name?.trim())names.set(row.id,row.name.trim());
    for(const item of auxiliaryModels([profile])){
      if(!groups.has(profile.id))groups.set(profile.id,{id:profile.id,name:profile.name,options:[]});
      groups.get(profile.id)!.options.push({key:item.key,profile:profile.id,provider:profile.name,
        model:item.model,name:names.get(item.model)||item.model});
    }
  }
  return [...groups.values()];
}
export function matchingAuxiliaryGroups(groups:AuxiliaryGroup[],query:string,provider:string):AuxiliaryGroup[]{
  const search=new ModelSearchQuery(query),result:AuxiliaryGroup[]=[];
  for(const group of groups){
    if(provider&&provider!==group.id)continue;
    const options=search.isEmpty?group.options:group.options.filter(m=>search.matches([m.name,m.model,m.provider]));
    if(options.length)result.push({id:group.id,name:group.name,options});
  }
  return result;
}

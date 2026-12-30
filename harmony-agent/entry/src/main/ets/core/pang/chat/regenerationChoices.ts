// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/RegenerateWithModel.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AgentModelProviderGroupUi } from '../../eta/modelPicker';
import { renderKey } from '../../eta/renderKey';

// ForEach retains the old list when a search changes rows but not the
// provider. Include the group's contents and all visible heading state.
export function regenerateGroupKey(group:AgentModelProviderGroupUi,index:number,multiple:boolean,selected:string):string{
  return renderKey(group.providerId,[index,multiple,group.providerName,selected,
    group.models.map(model=>[model.id,model.displayName])]);
}

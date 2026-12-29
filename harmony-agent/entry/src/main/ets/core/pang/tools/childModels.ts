// Ported from ui/screens/subagent/SubagentSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ModelProfile, modelCatalog } from '../../profiles';

export interface ChildModelGroup {
  id: string;
  provider: string;
  models: string[];
}

export function childModels(profiles: ModelProfile[]): ChildModelGroup[] {
  const groups: ChildModelGroup[] = [];
  for (const p of profiles) {
    if (p.isEnabled === false) continue;
    const unavailable = new Set((p.metadata || []).filter(m => m.enabled === false).map(m => m.id));
    const models = modelCatalog(p.models, p.model).filter(id => !unavailable.has(id));
    if (models.length) groups.push({ id: p.id, provider: p.name, models });
  }
  return groups;
}

export function visibleChildModels(groups: ChildModelGroup[], provider: string, search: string): ChildModelGroup[] {
  const query = search.trim().toLowerCase();
  const result: ChildModelGroup[] = [];
  for (const group of groups) {
    if (provider && group.id !== provider) continue;
    const models = group.provider.toLowerCase().includes(query) ? group.models :
      group.models.filter(model => model.toLowerCase().includes(query));
    if (models.length) result.push({ id: group.id, provider: group.provider, models });
  }
  return result;
}

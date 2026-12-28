// From ui/app/hub/PangHome.kt and ui/app/AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { foundationReasoningConfig } from '../../eta/foundationReasoningConfig';
import type { AgentModelOptionUi } from '../../eta/modelPicker';
import type { RuntimePreferences } from '../../eta/runtimePreferences';
import type { ReasoningEffort } from '../../eta/protocol/providerTypes';
import type { ModelProfile } from '../../profiles';

export function shortHomePrompt(widthVp:number, fontScale:number):boolean {
  return widthVp < 390 * fontScale;
}

// Use the effective request configuration. A model can support reasoning
// while the user has turned it off just for this conversation.
export function homeModelThinking(model:AgentModelOptionUi|null, profile:ModelProfile|undefined,
  preferences:RuntimePreferences, override:ReasoningEffort|null):boolean {
  if(!model||!profile||model.providerId!==profile.id)return false;
  return foundationReasoningConfig(profile,model.modelId,preferences,override??undefined).thinkingEnabled===true;
}

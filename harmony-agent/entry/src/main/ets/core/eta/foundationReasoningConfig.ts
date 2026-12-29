// Harmony adapter for app/src/main/kotlin/io/github/mangi/eta/data/repository/RuntimeConfigRepository.kt,
// ui/app/AgentAppState.kt @ 3b1794d. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { nativeGeminiCapabilities } from './modelCapabilityEditor';
import { modelRoute } from './catalogRouting';
import type { ModelProfile } from '../profiles';
import type { ModelSettings } from '../model';
import { resolveReasoningCapabilities, geminiReasoningCapabilities } from './reasoningCapabilityResolver';
import { resolveProviderSource } from './providerSourceRegistry';
import { normalizeEffort, ReasoningEffort, selectableEfforts, JsonObject } from './protocol/providerTypes';
import { parseEffort } from './storage/conversationCodec';
import { applyAnthropicReasoning, applyOpenAiCompatibleReasoning, applyResponsesReasoning } from './protocol/providerReasoning';
import { RuntimePreferences } from './runtimePreferences';
export function foundationReasoningConfig(profile: ModelProfile, model: string, preferences: RuntimePreferences, override?:ReasoningEffort): Partial<ModelSettings> {
  profile=modelRoute(profile,model);
  const metadata = profile.metadata?.find(m => m.id === model), source = resolveProviderSource(profile.id, profile.baseUrl, profile.protocol), infer = source === 'custom' && profile.protocol === 'responses';
  const capabilities = profile.protocol==='gemini'?
    profile.geminiVertex?nativeGeminiCapabilities(model,'vertex',metadata):
    profile.geminiGenerateContent||metadata?.geminiGenerateContent?
      metadata?.reasoningOverride===false?{supportedEfforts:[]}:metadata?.reasoningCapabilitiesOverride||metadata?.reasoningCapabilities||geminiReasoningCapabilities(model)||{supportedEfforts:[]}:
      nativeGeminiCapabilities(model,'interactions',metadata): resolveReasoningCapabilities(infer ? 'openai' : source, { modelId: model, ...metadata }, infer);
  // Legacy user preferences had a single switch and profile-specific defaults.
  const selected = preferences.defaultEffort ?? (profile.reasoningEffort ? parseEffort(profile.reasoningEffort) as ReasoningEffort : 'default');
  const inherited = profile.protocol==='gemini' ? normalizeEffort(capabilities!,preferences.thinkingEnabled?selected:'off') : !preferences.thinkingEnabled ? 'off' : capabilities ? normalizeEffort(capabilities, selected) : 'off';
  const effort=override!==undefined&&foundationReasoningChoices(profile,model).includes(override)?override:inherited;
  return { providerSourceType: source, reasoningCapabilities: capabilities, thinkingEnabled: effort !== 'off', reasoningEffort: effort,
    contextWindow: metadata?.contextWindow, autoCompactionEnabled: preferences.autoCompactionEnabled };
}

/** Only offer a choice when the existing adapter can actually encode it. No request is made. */
export function foundationReasoningChoices(profile:ModelProfile,model:string):ReasoningEffort[]{
  profile=modelRoute(profile,model);
  const config=foundationReasoningConfig(profile,model,{thinkingEnabled:true,autoCompactionEnabled:false});
  const cap=config.reasoningCapabilities;if(!cap||profile.isEnabled===false||profile.metadata?.find(m=>m.id===model)?.enabled===false)return [];
  const efforts=selectableEfforts(cap).filter(e=>e!=='default').filter(e=>{
    if(profile.protocol==='gemini')return ['minimal','low','medium','high'].includes(e)||(e==='xhigh'&&!profile.metadata?.find(m=>m.id===model)?.geminiGenerateContent);
    const body:JsonObject={},wire={baseUrl:profile.baseUrl,apiKey:'',systemPrompt:'',model,providerSourceType:config.providerSourceType,reasoningCapabilities:cap,reasoningEffort:e};
    try{if(profile.protocol==='anthropic')applyAnthropicReasoning(body,wire);else if(profile.protocol==='responses')applyResponsesReasoning(body,wire);else if(!profile.protocol||profile.protocol==='chat_completions')applyOpenAiCompatibleReasoning(body,wire);else return false;
      return Object.keys(body).length>0;}catch(_){return false;}
  });
  return efforts.length?['default',...efforts]:[];
}

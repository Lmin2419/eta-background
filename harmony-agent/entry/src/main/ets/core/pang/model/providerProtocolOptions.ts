// Ported supported entries from app/src/main/kotlin/io/github/mangi/eta/data/model/ApiProtocol.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelProtocol } from '../../protocols';
export interface ProviderProtocolOption { id: ModelProtocol; name: string }
export const providerProtocolOptions: ProviderProtocolOption[]=[
  {id:'anthropic',name:'Anthropic Messages'},
  {id:'responses',name:'OpenAI Responses'},
  {id:'chat_completions',name:'OpenAI Chat Completions'},
  {id:'gemini',name:'Gemini Interactions'}
];
/** A custom provider can be created with any of the existing four actual transports. */
export function availableProviderProtocols(builtIn: boolean, current: ModelProtocol): ProviderProtocolOption[] {
  if (!builtIn) return providerProtocolOptions.slice();
  return providerProtocolOptions.filter(option=>current==='gemini'?option.id==='gemini':option.id!=='gemini');
}

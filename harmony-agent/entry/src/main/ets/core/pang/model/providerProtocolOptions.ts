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

/** Distinguish the Gemini wire formats without changing the provider family or
 * rebinding a saved key to a different service. */
export type ProviderWireId=ModelProtocol|'gemini_generate_content'|'gemini_vertex_ai';
export interface ProviderWireOption { id:ProviderWireId; name:string }
export function providerWireOptions(builtIn:boolean,current:ModelProtocol):ProviderWireOption[]{
  const result:ProviderWireOption[]=availableProviderProtocols(builtIn,current);
  if(!builtIn||current==='gemini'){
    result.push({id:'gemini_generate_content',name:'Gemini GenerateContent'},{id:'gemini_vertex_ai',name:'Google Cloud Vertex AI'});
  }
  return result;
}

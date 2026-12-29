// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/model/ProviderUrls.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { modelEndpoint, ModelSettings } from '../../model';
import { ProviderUrls } from '../../eta/protocol/providerUrls';
import { vertexModelRoot } from './providerDeployment';

/** Match the outgoing request, including normalized endpoints. The preview
 * takes no secrets, makes no request and does not grant HTTP access. */
export function previewInferenceUrl(input:Pick<ModelSettings,'baseUrl'|'protocol'|'geminiVertex'|'geminiGenerateContent'|'vertexProject'|'vertexLocation'>):string{
  if(!input.baseUrl.trim())return '';
  const settings:ModelSettings={baseUrl:input.baseUrl,protocol:input.protocol,geminiVertex:input.geminiVertex,
    vertexProject:input.vertexProject,vertexLocation:input.vertexLocation,model:'',screenshots:false,apiKey:'',allowInsecureHttp:true};
  try{
    const base=modelEndpoint(settings).replace(/\/chat\/completions$/,'');
    if(input.protocol==='responses')return ProviderUrls.openAiResponsesUrl(base);
    if(input.protocol==='anthropic')return ProviderUrls.anthropicMessagesUrl(base);
    if(input.protocol==='gemini'){
      if(input.geminiVertex)return vertexModelRoot(settings)+'/{model}:streamGenerateContent?alt=sse';
      if(input.geminiGenerateContent)return base+'/models/{model}:streamGenerateContent?alt=sse';
      return ProviderUrls.geminiInteractionsUrl(base);
    }
    return ProviderUrls.openAiChatCompletionsUrl(base);
  }catch(_){return '';}
}

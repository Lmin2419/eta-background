// Ported from ui/pages/providers/ProviderConfigDraft.kt and agent/model/ProviderUrls.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { validGeminiModelId,normalizedGeminiId } from '../../eta/geminiModelCapabilities';
import type { ModelProtocol } from '../../protocols';

export const VERTEX_DEFAULT='https://aiplatform.googleapis.com/v1beta1';
export interface ProviderDeployment {
  hostedWebSearchEnabled?:boolean;
  geminiGenerateContent?:boolean;
  geminiVertex?:boolean;
  vertexProject?:string;
  vertexLocation?:string;
}
export interface DeploymentSource extends ProviderDeployment {protocol?:ModelProtocol}
export function supportsHostedSearch(source:DeploymentSource):boolean{
  return source.protocol==='responses'||source.protocol==='gemini'&&!source.geminiVertex&&!source.geminiGenerateContent;
}
export function providerDeployment(source:DeploymentSource):ProviderDeployment{
  if(source.hostedWebSearchEnabled===true&&supportsHostedSearch(source))return {hostedWebSearchEnabled:true};
  if(source.protocol!=='gemini')return {};
  if(source.geminiVertex===true){
    if(source.vertexProject!==undefined&&typeof source.vertexProject!=='string'||
      source.vertexLocation!==undefined&&typeof source.vertexLocation!=='string')throw Error('VERTEX_CONFIG_INVALID');
    return {geminiGenerateContent:true,geminiVertex:true,vertexProject:source.vertexProject?.trim()||'',
      vertexLocation:source.vertexLocation?.trim().toLowerCase()||'global'};
  }
  return source.geminiGenerateContent===true?{geminiGenerateContent:true}:{};
}
export function sameDeployment(a:DeploymentSource,b:DeploymentSource):boolean{
  return JSON.stringify(providerDeployment(a))===JSON.stringify(providerDeployment(b));
}
interface VertexConfig extends ProviderDeployment {baseUrl:string}
const official='aiplatform.googleapis.com';
function officialHost(host:string):boolean{
  return host===official||host.endsWith('-'+official)||host==='aiplatform.us.rep.googleapis.com'||host==='aiplatform.eu.rep.googleapis.com';
}
const scope=/^\/v1(?:beta1)?\/projects\/([A-Za-z0-9_-]+)\/locations\/([a-z0-9-]+)$/;
const endpoint=/^(https?):\/\/(\[::1\]|[a-z0-9.-]+)(:\d{1,5})?(\/[^\s\\?#]*)?$/i;
/** Validate before using any headers or issuing a test request. Scoped paths
 * take precedence over free-form fields, and conflicting fields are refused. */
export function vertexModelRoot(config:VertexConfig):string{
  const raw=config.baseUrl.trim().replace(/\/+$/,'');
  const parts=endpoint.exec(raw);
  if(!parts||parts[3]&&(Number(parts[3].slice(1))<1||Number(parts[3].slice(1))>65535))throw Error('VERTEX_CONFIG_INVALID');
  const host=parts[2].toLowerCase(),path=parts[4]||'',project=config.vertexProject?.trim()||'';
  const location=config.vertexLocation?.trim().toLowerCase()||'global';
  if(parts[1].toLowerCase()!=='https'&&!['localhost','127.0.0.1','[::1]'].includes(host)||
    project&&!/^[A-Za-z0-9_-]+$/.test(project)||!/^[a-z0-9-]+$/.test(location))throw Error('VERTEX_CONFIG_INVALID');
  const scoped=scope.exec(path);
  let base=raw;
  if(officialHost(host)){
    if(!project&&!scoped&&['','/v1','/v1beta1'].includes(path))throw Error('VERTEX_PROJECT_REQUIRED');
    if(!scoped&&!['','/v1','/v1beta1'].includes(path)||
      scoped&&project&&(project!==scoped[1]||location!==scoped[2]))throw Error('VERTEX_CONFIG_INVALID');
    const region=scoped?.[2]||location;
    const target=region==='global'?official:region==='us'||region==='eu'?'aiplatform.'+region+'.rep.googleapis.com':region+'-'+official;
    base='https://'+target+(parts[3]||'')+(path||'/v1beta1');
  }
  if(project&&!/\/projects\//i.test(path))base+='/projects/'+project+'/locations/'+location;
  return base+'/publishers/google/models';
}
export function vertexInference(config:VertexConfig,model:string,streaming:boolean):string{
  if(!validGeminiModelId(model))throw Error('VERTEX_MODEL_INVALID');
  const id=normalizedGeminiId(model);
  return vertexModelRoot(config)+'/'+id+(streaming?':streamGenerateContent?alt=sse':':generateContent');
}

// OfficialModelCatalog.modelsForProvider @ 263f2bc56. Only suggested
// presets are regional. User-entered IDs are verified by the provider.
export function vertexPresetRegion(config:VertexConfig):boolean{
  const parts=endpoint.exec(config.baseUrl.trim().replace(/\/+$/,''));
  if(!parts)return false;
  if(!officialHost(parts[2].toLowerCase()))return true;
  const location=scope.exec(parts[4]||'')?.[2]||config.vertexLocation?.trim().toLowerCase()||'global';
  return ['global','us','eu'].includes(location);
}

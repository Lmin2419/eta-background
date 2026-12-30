// Ported from app/src/main/kotlin/io/github/mangi/eta/data/provider/CommunityCatalog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelProfile } from '../profiles';
import { normalizeBaseUrl } from './protocol/providerUrls';
import type { ModelProtocol } from '../protocols';
export function safeChatBaseUrl(raw:string):string|null{
  if(/[\u0000-\u001f\u007f]/.test(raw))return null;
  const m=/^https:\/\/([a-z\d.-]+)(?::(\d{1,5}))?(\/[^\s\\?#]*)?$/i.exec(raw.trim());if(!m)return null;
  const host=m[1].toLowerCase();if(host==='localhost'||host.endsWith('.localhost')||host.endsWith('.local')||/^[\d.]+$/.test(host)||host.split('.').some(l=>!l||l.startsWith('-')||l.endsWith('-')))return null;
  if(m[2]&&(Number(m[2])<1||Number(m[2])>65535))return null;
  const path=normalizeBaseUrl(m[3]||'');
  if(['/chat/completions','/responses','/messages','/models'].some(p=>path.toLowerCase().endsWith(p)))return null;
  return 'https://'+host+(m[2]&&m[2]!=='443'?':'+m[2]:'')+path;
}

export function sameCatalogOrigin(provider:string,override:string):boolean{
  const a=safeChatBaseUrl(provider),b=safeChatBaseUrl(override);
  return !!a&&!!b&&a.split('/')[2]===b.split('/')[2];
}
export function catalogProtocol(value:unknown):ModelProtocol|undefined{
  if(value==='chat_completions'||value==='responses'||value==='anthropic'||value==='gemini')return value;
  return undefined;
}
export function catalogReasoningField(value:unknown):string|undefined{
  const field=typeof value==='string'?value.trim().toLowerCase():'';
  return ['reasoning_content','reasoning','reasoning_text','reasoning_details'].includes(field)?field:undefined;
}
/** ProviderConnectionProfile.kt: native Gemini sessions, Vertex deployments
 * and the built-in Google provider do not admit per-model protocol changes. */
export function supportsModelProtocolOverride(p:ModelProfile):boolean{
  return !(p.isBuiltIn&&p.id==='builtin-gemini')&&
    (p.protocol!=='gemini'||(!!p.geminiGenerateContent&&!p.geminiVertex));
}
/** A model can change API format or a path, never the authority entitled to the provider's key.
 * Recheck here after restore, provider edits and catalog updates, before looking up the key. */
export function modelRoute<T extends ModelProfile>(profile:T,id:string):T & {geminiGenerateContent?:boolean}{
  const model=profile.metadata?.find(m=>m.id===id);
  if(!model)return profile;
  // Earlier catalog imports recorded GenerateContent on each model only.
  const legacy=model.source==='catalog'&&model.geminiGenerateContent&&profile.protocol==='gemini'&&
    !profile.geminiVertex&&!profile.geminiGenerateContent&&!profile.isBuiltIn&&!model.protocolOverride;
  const allowed=supportsModelProtocolOverride(profile)||legacy;
  if(model.source!=='catalog'&&(!allowed||!model.protocolOverride&&!model.baseUrlOverride))
    return model.maxOutputTokensOverride?{...profile,maxOutputTokens:model.maxOutputTokensOverride}:profile;
  const baseUrl=allowed&&model.baseUrlOverride||profile.baseUrl;
  if(allowed&&model.baseUrlOverride&&!sameCatalogOrigin(profile.baseUrl,baseUrl))throw Error('目录模型地址与服务来源不一致');
  const protocol=allowed&&catalogProtocol(model.protocolOverride)||profile.protocol;
  const maxOutputTokens=model.maxOutputTokensOverride??(model.maxOutputTokens&&profile.maxOutputTokens?Math.min(model.maxOutputTokens,profile.maxOutputTokens):profile.maxOutputTokens);
  return {...profile,protocol,baseUrl,maxOutputTokens,geminiGenerateContent:protocol==='gemini'&&(allowed&&model.geminiGenerateContent||profile.geminiGenerateContent||profile.geminiVertex)};
}

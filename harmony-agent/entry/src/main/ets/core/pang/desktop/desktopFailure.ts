// Ported from DesktopFailureHint.kt and DesktopErrorText.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type FailureHint='key'|'model'|'image'|'effort'|'workspace'|'preset'|'search'|'plugin'|'login'|'ready'|'duplicate'|'identity'|'moved'|'rate'|'';
export interface DesktopFailure {hint:FailureHint;detail:string;chooseModel:boolean;}
const rateCodes=['429','http_429','rate_limit_exceeded','rate_limit_error'];
const rateMessages=['rate limited: try again later','http 429','429 too many requests','http 429 too many requests','http 429: too many requests'];
export function failureHint(code:string,message:string):FailureHint{
  const text=message.toLowerCase();
  const contains=(...words:string[])=>words.some(word=>text.includes(word));
  if(code==='session/workspace-attach-failed')return 'moved';
  if(contains('session search is unavailable','session search is disabled'))return 'search';
  if(code==='unknown-op')return 'plugin';
  if(['session-create/no-id','bad-response'].includes(code))return 'identity';
  if(['workspace/not-found','workspace/archived','workspace/invalid'].includes(code)||contains('workspace')&&contains('archived'))return 'workspace';
  if(['preset/not-found','preset/invalid','agent-preset/conflict'].includes(code))return 'preset';
  if(['login/required','auth/login-required'].includes(code)||contains('not logged in','sign in required'))return 'login';
  if(contains('no configured model'))return 'model';
  if(contains('model')&&contains('does not support image input'))return 'image';
  if(code==='UNSUPPORTED_REASONING_EFFORT'||contains('does not support reasoning effort'))return 'effort';
  if(contains('eaddrinuse','address already in use'))return 'duplicate';
  if(code==='service/unavailable'||contains('service not ready','plugin not loaded'))return 'ready';
  if(contains('no api key','missing api key','invalid api key','api key is required','no credential for provider route',
    'provider credentials are unavailable','the api key resolved from')||['MISSING_CREDENTIAL','INVALID_CREDENTIAL'].includes(code))return 'key';
  if(['model/not-found','UNKNOWN_MODEL','NO_ADAPTER','session/model-unavailable','session/provider-models-unavailable',
    'models/provider-models-unavailable'].includes(code)||contains('select an available model before sending a message',
    'no adapter registered for provider','pi-ai adapter does not own provider')||
    contains('provider')&&contains('has no available models'))return 'model';
  if(contains('model')&&contains('unavailable','not found','not available','not supported','unknown','disabled','no access','does not exist'))return 'model';
  if(contains('agent preset','agentpreset'))return 'preset';
  if(contains('enoent','no such file or directory')||contains('workspace')&&contains('not found','does not exist'))return 'workspace';
  if(rateCodes.includes(code.toLowerCase())||
    ['','error','internal','gateway/internal'].includes(code)&&rateMessages.includes(text.trim()))return 'rate';
  return '';
}
export function safeDiagnostic(message:string):string{
  // Never retain the original error, even for the user-initiated copy action.
  return message.slice(0,4096)
    .replace(/(["']?(?:[a-z]+[_-])*(?:api[_-]?key|token|password|secret|authorization|cookie)["']?\s*[:=]\s*)(?:"[^"\r\n]*"|'[^'\r\n]*'|[^\r\n,}]+)/gi,'$1•••')
    .replace(/\b(?:bearer\s+[^\s,;]+|sk-[a-z\d_-]+|eyJ[\w-]+\.[\w-]+\.[\w-]+)/gi,'•••')
    .replace(/(?:https?|file):\/\/[^\r\n"'<>]+/gi,'•••')
    .replace(/(^|[^\w:/\\])(?:[a-z]:[\\/]|\\\\|\/)[^\r\n]+/gim,'$1•••')
    .trim();
}
export function desktopFailure(code:string,message:string):DesktopFailure{
  const hint=failureHint(code,message);
  const detail=message.trim().toLowerCase()==='null'?'':safeDiagnostic(message);
  return {hint,detail,chooseModel:['key','model','image','effort'].includes(hint)};
}

export interface AgentPreset {id:string;name:string;description:string;isDefault:boolean;broken:string|null;}
export function presetAction(presets:AgentPreset[]):'default'|'ask'|'repair'{
  if(!presets.length)return 'default';
  const usable=presets.filter(p=>p.broken===null);
  if(!usable.length)return 'repair';
  if(usable.length>1||presets.some(p=>p.isDefault&&p.broken!==null))return 'ask';
  return 'default';
}

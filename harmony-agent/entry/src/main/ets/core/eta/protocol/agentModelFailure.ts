// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/model/AgentModelFailure.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject, object, string, array } from './providerTypes';
import { describeParameterError } from './providerParameterDiagnostics';
const transientStatus = [408, 429, 500, 502, 503, 504, 524, 529];
const transientCodes = new Set([
  'rate_limit_exceeded','rate_limit_error','too_many_requests','overloaded','overloaded_error',
  'model_overloaded','capacity_exceeded','slow_down','server_error','internal_server_error',
  'internal_error','api_error','provider_unavailable','service_unavailable','service_unavailable_error',
  'upstream_unavailable','upstream_error','upstream_stream_read_error','bad_gateway','gateway_timeout',
  'request_timeout','timeout','resource_exhausted','unavailable','internal','deadline_exceeded','aborted'
]);
const transientText=/overloaded|server_busy|servers are currently busy|currently experiencing high demand|model is at capacity|rate.?limit|too many requests|service.?(?:is.?)?(?:temporarily.?)?unavailable|provider.?(?:is.?)?temporarily.?unavailable|upstream.?(?:sse.?)?(?:stream|request).?failed|unable to forward upstream|stream disconnected before completion|stream was interrupted|connection.?(?:closed|reset|lost|refused)|socket hang up|please retry your request|try your request again|you can retry your request/i;
const transientCapacity=/rate.?limit|too many requests|throttling|service.?unavailable|overloaded/i;
const overflowText=/maximum context length|prompt (?:is )?too long|prompt exceeds max length|input is too long|exceeds the context window|context window exceeded|context window exceeds|model_context_window_exceeded|exceeded model token limit|token limit exceeded|too many tokens|request payload size exceeds|decoded body exceeds \d+ bytes|range of input length should be|(?:input|total|prompt) token(?: count)?.*exceed|exceeds the maximum.*input tokens/i;
const overflowCodes=new Set(['context_length_exceeded','context_window_exceeded','model_context_window_exceeded','prompt_too_long','input_too_long','request_too_large']);
const billingCodes=new Set(['insufficient_quota','quota_exceeded','billing_error','usage_limit_reached',
  'gousagelimiterror','freeusagelimiterror','subscription_sharing_usage_limit_exceeded',
  'subscription_sharing_workplace_individual_usage_limit_exceeded']);
function normalized(code:unknown):string{
  return typeof code==='string'||typeof code==='number'?String(code).trim().toLowerCase():'';
}
export function explicitBilling(error:JsonObject):boolean{
  return billingCodes.has(normalized(error.code))||billingCodes.has(normalized(error.type));
}
function permanent(error:JsonObject,body:string):boolean{
  return explicitBilling(error)||/insufficient_quota|quota exceeded|out of budget|billing|usage limit|available balance|gousagelimiterror|freeusagelimiterror/i.test(body);
}
function special(error:JsonObject,status?:number):AgentModelFailure|null{
  if(error.status==='UNAUTHENTICATED'||array(error.details).some(d=>['API_KEY_INVALID','API_KEY_EXPIRED'].includes(string(object(d)?.reason)))){
    return new AgentModelFailure('PROVIDER_AUTH_FAILED',false,'模型接口认证失败，请检查 API Key。');
  }
  if(status===429)return null;
  const codes=[normalized(error.code),normalized(error.type)],message=string(error.message);
  const overloaded=codes.some(c=>transientCodes.has(c))||normalized(error.status)==='429'||transientCapacity.test(message);
  if(codes.some(c=>overflowCodes.has(c))||!overloaded&&overflowText.test(message)){
    return new AgentModelFailure('CONTEXT_OVERFLOW',false,'模型上下文超过容量限制。',undefined,
      status===400||status===413||status===422);
  }
  return null;
}
/** Classification only: no automatic retry. Server message text is never exposed to UI/diagnostics. */
export class AgentModelFailure extends Error {
  constructor(readonly code: string, readonly retryable: boolean, message: string,readonly retryAfterMs?:number,readonly rejectedBeforeGeneration=false) { super(message); }
  static incompleteStream(message: string): AgentModelFailure { return new AgentModelFailure('STREAM_INCOMPLETE', true, message); }
  static stream(error: JsonObject): AgentModelFailure {
    const known = special(error); if (known) return known;
    const codes = [error.code, error.type, error.status, object(error.metadata)?.error_type].map(normalized), detail = describeParameterError(error);
    return new AgentModelFailure('PROVIDER_STREAM_ERROR', !permanent(error, string(error.message)) && (codes.some(c => transientCodes.has(c) || transientStatus.includes(Number(c))) || transientText.test(string(error.message))), '模型接口 SSE 返回错误' + (detail ? '（' + detail + '）' : ''));
  }
  static http(status: number, body: string, parameters = false): AgentModelFailure {
    let error: JsonObject = {}; try { error = object(object(JSON.parse(body))?.error) || {}; } catch (_) { /* No server content is shown. */ }
    const known = special(error,status); if (known) return known; const fixed = permanent(error, body), detail = parameters && !fixed && status === 400 ? describeParameterError(error) : null;
    const messages: Record<number, string> = { 400: '模型请求参数无效（HTTP 400），请检查模型配置。', 401: '模型接口认证失败（HTTP 401），请检查 API Key。', 403: '模型接口拒绝访问（HTTP 403），请检查账户与模型权限。', 404: '模型接口或模型不存在（HTTP 404），请检查接口地址与模型名称。', 429: '模型接口暂时限流（HTTP 429）。' };
    return new AgentModelFailure('HTTP_' + status, transientStatus.includes(status) && !fixed, fixed ? `模型接口额度或计费受限（HTTP ${status}），请检查服务商账户。` : detail ? `模型请求参数无效（HTTP 400；${detail}），请检查模型配置。` : messages[status] || '模型接口返回 HTTP ' + status);
  }
}

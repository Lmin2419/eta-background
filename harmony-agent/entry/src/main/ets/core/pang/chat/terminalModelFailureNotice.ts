// Fixed notice text from strings_runtime_trace.xml and ModelIssue37.kt (values-b+zh+Hans)
// at bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AgentModelFailure } from '../../eta/protocol/agentModelFailure';
import { ContextExecutionFailure } from '../../eta/context/textContextRunner';

const reasons:Record<string,string>={
  limit:'模型接口暂时限流（HTTP 429）。',
  network:'连接中断，请检查网络后重试。',
  timeout:'模型请求等待超时（连接或写入超时，或读取响应等待超过 5 分钟）。',
  outage:'服务商暂时不可用，请稍后重试。',
  frame:'服务返回的数据不完整，请检查模型接口再重试。',
  bad_request:'模型请求参数无效（HTTP 400），请检查模型配置。',
  unauthorized:'模型接口认证失败（HTTP 401），请检查 API Key。',
  billing:'服务商额度不足，请检查余额或换模型。',
  forbidden:'模型接口拒绝访问（HTTP 403），请检查账户与模型权限。',
  not_found:'模型接口或模型不存在（HTTP 404），请检查接口地址与模型名称。',
  too_large:'请求过大，请缩小图片或减少附件。',
  auth:'模型接口认证失败，请检查 API Key。',
  context:'模型上下文超过容量限制。'
};

/** The existing durable notice is text; append only fixed, typed reasons.
 * Never retrieve error.message, transcript, arbitrarily shaped cause, or provider body.
 * Only the transport supplies MODEL_BILLING for an explicit billing code. Ambiguous HTTP 429 stays generic. */
export function terminalModelFailureNotice(value:unknown):string {
  const failure=value instanceof AgentModelFailure?value:
    value instanceof ContextExecutionFailure&&value.cause instanceof AgentModelFailure?value.cause:null;
  if(!failure)return '';
  if(failure.code==='HTTP_429')return failure.retryable===true?reasons.limit:'';
  // Only the known transient statuses or an explicitly classified incomplete stream.
  // Unrecognized codes, arbitrary Error text, and retryable=false 429 stay generic.
  if(failure.retryable===true){
    if(failure.code==='MODEL_CONNECTION_FAILED')return reasons.network;
    if(failure.code==='MODEL_TIMEOUT')return reasons.timeout;
    if(['HTTP_408','HTTP_500','HTTP_502','HTTP_503','HTTP_504','HTTP_524','HTTP_529'].includes(failure.code))return reasons.outage;
    if(failure.code==='STREAM_INCOMPLETE')return reasons.frame;
    return '';
  }
  if(failure.retryable!==false)return '';
  switch(failure.code){
    case 'HTTP_400':return reasons.bad_request;
    case 'HTTP_401':return reasons.unauthorized;
    case 'MODEL_OUTAGE':return reasons.outage;
    case 'MODEL_BILLING':
    case 'HTTP_402':return reasons.billing;
    case 'HTTP_403':return reasons.forbidden;
    case 'HTTP_404':return reasons.not_found;
    case 'HTTP_413':return reasons.too_large;
    case 'INVALID_PROVIDER_FRAME':return reasons.frame;
    case 'PROVIDER_AUTH_FAILED':return reasons.auth;
    case 'CONTEXT_OVERFLOW':return reasons.context;
    default:return '';
  }
}

// Older and restored runs store a sentence, not a structured error code.
// Recognize only complete built-in messages. Preserve unknown and custom text.
const introduction='本轮未完成。请检查连接和配置后再发送；不会自动重复执行。';
const partialWarning='已保留收到的部分内容，不代表任务已完成。';
export interface FailureNoticeParts {reason:string;partial:boolean}
export function failureNoticeParts(text:string):FailureNoticeParts|undefined{
  const partial=text.endsWith(' '+partialWarning);
  const notice=partial?text.slice(0,-partialWarning.length-1):text;
  if(notice===introduction)return {reason:'',partial};
  for(const reason of Object.keys(reasons)){
    if(notice===introduction+' '+reasons[reason])return {reason,partial};
  }
  return undefined;
}

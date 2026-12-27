// Fixed notice text from strings_runtime_trace.xml and ModelIssue37.kt (values-b+zh+Hans)
// at bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AgentModelFailure } from '../../eta/protocol/agentModelFailure';
import { ContextExecutionFailure } from '../../eta/context/textContextRunner';

/** The existing durable notice is text; append only fixed, typed reasons.
 * Never retrieve error.message, transcript, arbitrarily shaped cause, or provider body.
 * Only the transport supplies MODEL_BILLING for an explicit billing code. Ambiguous HTTP 429 stays generic. */
export function terminalModelFailureNotice(value:unknown):string {
  const failure=value instanceof AgentModelFailure?value:
    value instanceof ContextExecutionFailure&&value.cause instanceof AgentModelFailure?value.cause:null;
  if(!failure)return '';
  if(failure.code==='HTTP_429')return failure.retryable===true?'模型接口暂时限流（HTTP 429）。':'';
  // Only the known transient statuses or an explicitly classified incomplete stream.
  // Unrecognized codes, arbitrary Error text, and retryable=false 429 stay generic.
  if(failure.retryable===true){
    if(failure.code==='MODEL_CONNECTION_FAILED')return '连接中断，请检查网络后重试。';
    if(failure.code==='MODEL_TIMEOUT')return '模型请求等待超时（连接或写入超时，或读取响应等待超过 5 分钟）。';
    if(['HTTP_408','HTTP_500','HTTP_502','HTTP_503','HTTP_504','HTTP_524','HTTP_529'].includes(failure.code))return '服务商暂时不可用，请稍后重试。';
    if(failure.code==='STREAM_INCOMPLETE')return '服务返回的数据不完整，请检查模型接口再重试。';
    return '';
  }
  if(failure.retryable!==false)return '';
  switch(failure.code){
    case 'HTTP_400':return '模型请求参数无效（HTTP 400），请检查模型配置。';
    case 'HTTP_401':return '模型接口认证失败（HTTP 401），请检查 API Key。';
    case 'MODEL_OUTAGE':return '服务商暂时不可用，请稍后重试。';
    case 'MODEL_BILLING':
    case 'HTTP_402':return '服务商额度不足，请检查余额或换模型。';
    case 'HTTP_403':return '模型接口拒绝访问（HTTP 403），请检查账户与模型权限。';
    case 'HTTP_404':return '模型接口或模型不存在（HTTP 404），请检查接口地址与模型名称。';
    case 'HTTP_413':return '请求过大，请缩小图片或减少附件。';
    case 'INVALID_PROVIDER_FRAME':return '服务返回的数据不完整，请检查模型接口再重试。';
    case 'PROVIDER_AUTH_FAILED':return '模型接口认证失败，请检查 API Key。';
    case 'CONTEXT_OVERFLOW':return '模型上下文超过容量限制。';
    default:return '';
  }
}

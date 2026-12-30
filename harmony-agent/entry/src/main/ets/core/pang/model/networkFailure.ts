// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/model/{AgentModelFailure,ModelIssue37}.kt @ bc97071
import {AgentModelFailure} from '../../eta/protocol/agentModelFailure';
import {object} from '../../eta/protocol/providerTypes';

/** NetworkKit could not resolve or connect, before an HTTP exchange.
 * A timeout or a broken connection after writing is never proof of this. */
export class ModelNotConnected extends AgentModelFailure {}

/** Only the platform transport may turn a NetworkKit error code into a model failure. */
export function modelNetworkFailure(code:number,received=false):Error {
  if(code===2300028)return new AgentModelFailure('MODEL_TIMEOUT',true,'模型请求等待超时（连接或写入超时，或读取响应等待超过 5 分钟）。');
  if([2300005,2300006,2300007,2300016,2300018,2300052,2300055,2300056,2300092,2300095,2300096].includes(code)){
    const message='模型连接中断或暂时无法建立，请检查网络与服务商状态。';
    if(!received&&(code===2300005||code===2300006||code===2300007))return new ModelNotConnected('MODEL_CONNECTION_FAILED',true,message);
    return new AgentModelFailure('MODEL_CONNECTION_FAILED',true,message);
  }
  // TLS and configuration failures are not transient network errors.
  return new Error('模型请求失败'+(Number.isInteger(code)?'（错误码 '+code+'）':'')+'，请检查网络、证书和接口地址；不自动跟随重定向');
}

/** RetryAfter37 accepts delta-seconds and RFC 1123 dates, never body text. */
export function retryAfterMs(headers:unknown,now=Date.now()):number|undefined{
  const values=object(headers);
  if(!values)return;
  const keys=Object.keys(values).filter(k=>k.toLowerCase()==='retry-after');
  if(keys.length!==1)return;
  const header=values[keys[0]];
  if(typeof header!=='string')return;
  const value=header.trim();
  if(/^[0-9]+$/.test(value)){
    const delay=Number(value)*1000;
    return Number.isSafeInteger(delay)?delay:undefined;
  }
  if(!/^(Mon|Tue|Wed|Thu|Fri|Sat|Sun), [0-9]{1,2} (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) [0-9]{4} [0-9]{2}:[0-9]{2}:[0-9]{2} (GMT|[+-][0-9]{4})$/i.test(value))return;
  const date=Date.parse(value);
  return Number.isFinite(date)?Math.max(0,date-now):undefined;
}

// OpenAiChatCompletionsProvider.kt, OpenAiResponsesProvider.kt and
// AnthropicMessagesProvider.kt use response.peekBody(16_384).string().
// NetworkKit supplies decoded text. Count UTF-8 bytes without encoding a
// potentially huge document or returning part of a surrogate pair.
const ERROR_PREVIEW_BYTES=16_384;
function errorPreview(body:string):string{
  let end=0,bytes=0;
  for(const char of body){
    const point=char.codePointAt(0)!;
    bytes+=point<=0x7f?1:point<=0x7ff?2:point<=0xffff?3:4;
    if(bytes>ERROR_PREVIEW_BYTES)break;
    end+=char.length;
  }
  return body.slice(body.charCodeAt(0)===0xfeff?1:0,end);
}

/** An explicit billing code is stronger than HTTP 429. Free text never becomes evidence of billing. */
export function modelHttpFailure(status:number,body:string,delay?:number):AgentModelFailure {
  const preview=errorPreview(body);
  let billing=false;
  try{
    const error=object(object(JSON.parse(preview))?.error);
    billing=[error?.code,error?.type].some(value=>typeof value==='string'&&
      ['insufficient_quota','quota_exceeded','billing_error','usage_limit_reached'].includes(value));
  }catch{ /* Only a structured code can select the billing notice. */ }
  if(billing)return new AgentModelFailure('MODEL_BILLING',false,'服务商额度不足，请检查余额或换模型。');
  const failure=AgentModelFailure.http(status,preview);
  if(status>=500&&status<600&&!failure.retryable&&failure.code==='HTTP_'+status){
    return new AgentModelFailure('MODEL_OUTAGE',false,'服务商暂时不可用，请稍后重试。');
  }
  return failure.retryable&&delay!==undefined?
    new AgentModelFailure(failure.code,true,failure.message,delay):failure;
}

/** NetworkKit may deliver a whole error document before returning requestInStream's HTTP status.
 * Keep plain JSON and non-SSE error bodies out of the streaming parser until the status is known.
 * SSE stays live. On failure the buffered body is used only to classify it, never displayed. */
export class ModelHttpStream {
  private statusCode=0;
  private retryAfter?:number;
  headers(value:unknown):void{this.retryAfter=retryAfterMs(value);}
  private pending='';
  private stream=false;
  private ended=false;
  constructor(private deliver:(chunk:string)=>boolean|void){}
  push(chunk:string):boolean {
    if(this.ended)return false;
    if(this.statusCode&&(this.statusCode<200||this.statusCode>=300)){
      // Each UTF-16 unit consumes at least one UTF-8 byte. The exact prefix is
      // measured after reassembly so a pair can span two callbacks.
      this.pending+=chunk.slice(0,ERROR_PREVIEW_BYTES-this.pending.length);
      return false;
    }
    if(!this.stream){
      this.pending+=chunk;
      const first=this.pending.trimStart();
      if(!/^(?:data:|event:|id:|retry:|:)/.test(first))return false;
      this.stream=true;chunk=this.pending;this.pending='';
    }
    if(this.deliver(chunk)===false)this.ended=true;
    return this.finish();
  }
  status(code:number):boolean {
    this.statusCode=code;
    if(code&&(code<200||code>=300))this.pending=this.pending.slice(0,ERROR_PREVIEW_BYTES);
    return this.finish();
  }
  end(tail:string):boolean {
    if(tail&&this.push(tail))return true;
    this.ended=true;
    return this.finish();
  }
  private finish():boolean {
    if(!this.statusCode||!this.ended)return false;
    if(this.statusCode<200||this.statusCode>=300)throw modelHttpFailure(this.statusCode,this.pending,this.retryAfter);
    if(!this.stream&&this.pending)this.deliver(this.pending);
    this.pending='';
    return true;
  }
}

// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/model/{AgentModelFailure,ModelIssue37}.kt @ bc97071
import {AgentModelFailure} from '../../eta/protocol/agentModelFailure';
import {object} from '../../eta/protocol/providerTypes';

/** Only the platform transport may turn a NetworkKit error code into a model failure. */
export function modelNetworkFailure(code:number):Error {
  if(code===2300028)return new AgentModelFailure('MODEL_TIMEOUT',true,'模型请求等待超时（连接或写入超时，或读取响应等待超过 5 分钟）。');
  if([2300005,2300006,2300007,2300016,2300018,2300052,2300055,2300056,2300092,2300095,2300096].includes(code)){
    return new AgentModelFailure('MODEL_CONNECTION_FAILED',true,'模型连接中断或暂时无法建立，请检查网络与服务商状态。');
  }
  // TLS and configuration failures are not transient network errors.
  return new Error('模型请求失败'+(Number.isInteger(code)?'（错误码 '+code+'）':'')+'，请检查网络、证书和接口地址；不自动跟随重定向');
}

/** An explicit billing code is stronger than HTTP 429. Free text never becomes evidence of billing. */
export function modelHttpFailure(status:number,body:string):AgentModelFailure {
  let billing=false;
  if(body.length<=65536){
    try{
      const error=object(object(JSON.parse(body))?.error);
      billing=[error?.code,error?.type].some(value=>typeof value==='string'&&
        ['insufficient_quota','quota_exceeded','billing_error','usage_limit_reached'].includes(value));
    }catch{ /* non-JSON response: classify only the status */ }
  }
  if(billing)return new AgentModelFailure('MODEL_BILLING',false,'服务商额度不足，请检查余额或换模型。');
  const failure=AgentModelFailure.http(status,body.length<=65536?body:'');
  if(status>=500&&status<600&&!failure.retryable&&failure.code==='HTTP_'+status){
    return new AgentModelFailure('MODEL_OUTAGE',false,'服务商暂时不可用，请稍后重试。');
  }
  return failure;
}

/** NetworkKit may deliver a whole error document before returning requestInStream's HTTP status.
 * Keep plain JSON and non-SSE error bodies out of the streaming parser until the status is known.
 * SSE stays live. On failure the buffered body is used only to classify it, never displayed. */
export class ModelHttpStream {
  private statusCode=0;
  private pending='';
  private stream=false;
  private ended=false;
  constructor(private deliver:(chunk:string)=>boolean|void){}
  push(chunk:string):boolean {
    if(this.ended)return false;
    if(!this.stream){
      this.pending+=chunk;
      const first=this.pending.trimStart();
      if(!/^(?:data:|event:|id:|retry:|:)/.test(first))return false;
      this.stream=true;chunk=this.pending;this.pending='';
    }
    if(this.statusCode<200&&this.statusCode!==0||this.statusCode>=300)return false;
    if(this.deliver(chunk)===false)this.ended=true;
    return this.finish();
  }
  status(code:number):boolean {
    this.statusCode=code;
    return this.finish();
  }
  end(tail:string):boolean {
    if(tail&&this.push(tail))return true;
    this.ended=true;
    return this.finish();
  }
  private finish():boolean {
    if(!this.statusCode||!this.ended)return false;
    if(this.statusCode<200||this.statusCode>=300)throw modelHttpFailure(this.statusCode,this.pending);
    if(!this.stream&&this.pending)this.deliver(this.pending);
    this.pending='';
    return true;
  }
}

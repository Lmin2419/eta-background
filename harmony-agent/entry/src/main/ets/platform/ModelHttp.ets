import { WebHttpTransport, WebText, WebOptions } from '../core/eta/web/webHttpTransport';
import { createWebHttp } from './WebHttp';
import { AgentModelFailure } from '../core/eta/protocol/agentModelFailure';
import { modelHttpFailure, modelNetworkFailure, ModelHttpStream, retryAfterMs } from '../core/pang/model/networkFailure';
import { http } from '@kit.NetworkKit';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { HttpGetOptions, HttpTransport } from '../core/model';

// A rejected SDK promise may have no value, a BusinessError or an ordinary
// exception. Never pass the latter's message or URL through to chat.
function networkCode(error:BusinessError|undefined):number{
  return error&&Number.isInteger(error.code)?error.code:Number.NaN;
}
function validStatus(code:number):boolean{
  return Number.isInteger(code)&&code>=100&&code<600;
}
function decode(decoder:util.TextDecoder,data:Uint8Array,stream:boolean):string{
  try{return decoder.decodeToString(data,{stream:stream});}
  catch(_){throw AgentModelFailure.incompleteStream('服务返回的数据不完整，请检查模型接口再重试。');}
}
// 系统自己的默认值。这一项不能留空：写成 undefined 会被当成 0，收到第一个字节就断开（2300023）。
const MODEL_REPLY_BYTES=5*1024*1024;
// AgentHttpClient.kt @ 263f2bc56 separates model POSTs from pooled
// browsing traffic. NetworkKit has no per-origin pool or before-send
// observer equivalent to OkHttp. Avoid socket reuse on supported hosts
// instead of guessing that an ambiguous failed POST can be sent again.
function isolateModel(options:http.HttpRequestOptions):void{
  if(deviceInfo.sdkApiVersion>=26)options.reuseConnections=false;
}
function openRequest():http.HttpRequest{
  if(!Number.isInteger(deviceInfo.sdkApiVersion)||deviceInfo.sdkApiVersion<23){
    throw new Error('模型网络连接需要 API 23 及以上系统，以禁止携带密钥的自动重定向');
  }
  try{
    const request=http.createHttp();
    if(request)return request;
  }catch(e){throw modelNetworkFailure(networkCode(e as BusinessError));}
  throw modelNetworkFailure(Number.NaN);
}

export class HarmonyHttpTransport implements HttpTransport {
  private webLog?:(stage:string)=>void;
  constructor(webLog?:(stage:string)=>void){this.webLog=webLog;}
  private abortRequest:(()=>void)|undefined;
  private web: WebHttpTransport | undefined;
  webGet(url:string,options:WebOptions):Promise<WebText>{
    if(!this.web)this.web=createWebHttp(this.webLog);
    return this.web.get(url,options);
  }
  cancel():void{
    const web=this.web;
    this.web=undefined;
    this.abortRequest?.();
    try{web?.close();}catch(_){/* The active model request already received cancellation. */}
  }
  private release(request:http.HttpRequest,abort:()=>void):void{
    if(this.abortRequest===abort)this.abortRequest=undefined;
    // NetworkKit may throw while releasing an already closed socket.
    // A cleanup failure must not turn a delivered response into a retry.
    try{request.destroy();}catch(_){/* Released once, including cancellation. */}
  }
  async stream(url:string,headers:Record<string,string>,body:string,onChunk:(chunk:string)=>boolean|void,
    onStatus?:((status:number)=>void)):Promise<void>{
    const request=openRequest();
    let abort=():void=>{};
    try{
      await new Promise<void>((resolve,reject)=>{
        let settled=false,received=false,hasBody=false;
        let timer:number=-1;
        const fail=(error:Error):void=>{if(settled)return;settled=true;clearTimeout(timer);reject(error);};
        const finish=():void=>{
          if(!hasBody){fail(AgentModelFailure.incompleteStream('模型返回空消息'));return;}
          if(!settled){settled=true;clearTimeout(timer);resolve();}
        };
        const idle=():void=>{clearTimeout(timer);timer=setTimeout(()=>fail(modelNetworkFailure(2300028)),300000);};
        abort=():void=>fail(new Error('CANCELLED'));
        this.abortRequest=abort;
        const parser=new ModelHttpStream((text:string)=>{
          if(text.trim())hasBody=true;
          return onChunk(text);
        });
        try{
          const decoder=util.TextDecoder.create('utf-8',{fatal:true});
          request.on('headersReceive',(value:Object):void=>{
            if(!settled){received=true;parser.headers(value);}
          });
          request.on('dataReceive',(data:ArrayBuffer):void=>{
            if(settled)return;
            try{
              received=true;
              if(parser.push(decode(decoder,new Uint8Array(data),true)))finish();
              if(!settled)idle();
            }catch(e){fail(e as Error);}
          });
          request.on('dataEnd',():void=>{
            if(settled)return;
            try{if(parser.end(decode(decoder,new Uint8Array(0),false)))finish();}
            catch(e){fail(e as Error);}
          });
          idle();
          const options:http.HttpRequestOptions={method:http.RequestMethod.POST,header:headers,extraData:body,
            connectTimeout:15000,readTimeout:300000,usingCache:false,maxRedirects:0};
          isolateModel(options);
          request.requestInStream(url,options)
            .then((code:number):void=>{
              if(settled)return;
              if(!validStatus(code)){fail(modelNetworkFailure(Number.NaN,received));return;}
              try{onStatus?.(code);if(parser.status(code))finish();}
              catch(e){fail(e as Error);}
            }).catch((e:BusinessError)=>fail(modelNetworkFailure(networkCode(e),received)));
        }catch(e){fail(modelNetworkFailure(networkCode(e as BusinessError),received));}
      });
    }finally{this.release(request,abort);}
  }
  async post(url: string, headers: Record<string,string>, body: string): Promise<string> {
    return this.send(url,headers,http.RequestMethod.POST,body);
  }
  async get(url: string, headers: Record<string,string>, options?:HttpGetOptions): Promise<string> {
    return this.send(url,headers,http.RequestMethod.GET,undefined,options);
  }
  private async send(url: string, headers: Record<string,string>, method: http.RequestMethod, body?: string, options?:HttpGetOptions): Promise<string> {
    const request=openRequest();
    let abort=():void=>{};
    try{
      const response=await new Promise<http.HttpResponse>((resolve,reject)=>{
        abort=():void=>reject(new Error('CANCELLED'));
        this.abortRequest=abort;
        try{
          const requestOptions:http.HttpRequestOptions={
            method:method,header:headers,
            expectDataType:http.HttpDataType.STRING,connectTimeout:options?.timeoutMs??15000,readTimeout:options?.timeoutMs??(method===http.RequestMethod.POST?300000:60000),
            usingCache:false,maxRedirects:0,maxLimit:options?.maxBytes??MODEL_REPLY_BYTES
          };
          if(method===http.RequestMethod.POST)isolateModel(requestOptions);
          if(body!==undefined)requestOptions.extraData=body;
          request.request(url,requestOptions).then((response:http.HttpResponse)=>resolve(response)).catch((e:BusinessError)=>reject(modelNetworkFailure(networkCode(e))));
        }catch(e){reject(modelNetworkFailure(networkCode(e as BusinessError)));}
      });
      if(!response||!validStatus(response.responseCode))throw modelNetworkFailure(Number.NaN);
      const text=typeof response.result==='string'?response.result:'';
      if((options?.rejectAccepted&&response.responseCode===202)||response.responseCode<200||response.responseCode>=300){
        if(method===http.RequestMethod.POST)throw modelHttpFailure(response.responseCode,text,retryAfterMs(response.header));
        throw new Error('模型服务返回 HTTP '+response.responseCode+'，请检查 API 地址、密钥和额度');
      }
      if(!text.trim())throw AgentModelFailure.incompleteStream('模型返回空消息');
      return text;
    }finally{this.release(request,abort);}
  }
}

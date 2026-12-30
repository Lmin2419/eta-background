import { WebHttpTransport, WebText, WebOptions } from '../core/eta/web/webHttpTransport';
import { createWebHttp } from './WebHttp';
import { AgentModelFailure } from '../core/eta/protocol/agentModelFailure';
import { modelHttpFailure, modelNetworkFailure, ModelHttpStream, retryAfterMs } from '../core/pang/model/networkFailure';
import { http } from '@kit.NetworkKit';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { HttpGetOptions, HttpTransport } from '../core/model';

/** The NetworkKit code (e.g. DNS, TLS, timeout) is what a device report needs; the text stays the same. */
function errorCode(e:BusinessError|undefined):string{return e&&typeof e.code==='number'?'（错误码 '+e.code+'）':'';}

export class HarmonyHttpTransport implements HttpTransport {
  private webLog?:(stage:string)=>void;
  constructor(webLog?:(stage:string)=>void){this.webLog=webLog;}
  private request: http.HttpRequest | undefined;
  private abortStream: (()=>void) | undefined;
  private web: WebHttpTransport | undefined;
  webGet(url:string,options:WebOptions):Promise<WebText>{
    if(!this.web)this.web=createWebHttp(this.webLog);
    return this.web.get(url,options);
  }
  cancel(): void { this.web?.close(); this.web=undefined; this.abortStream?.(); this.request?.destroy(); this.request = undefined; }
  async stream(url:string, headers:Record<string,string>, body:string, onChunk:(chunk:string)=>boolean|void,onStatus?:((status:number)=>void)):Promise<void> {
    if(deviceInfo.sdkApiVersion<23)throw new Error('模型网络连接需要 API 23 及以上系统');
    const request=http.createHttp();this.request=request;
    const decoder=util.TextDecoder.create('utf-8',{fatal:true});
    try {
      await new Promise<void>((resolve,reject)=>{
        const parser=new ModelHttpStream(onChunk);
        let settled=false,received=false;
        let timer:number=-1;
        const fail=(error:Error):void=>{if(settled)return;settled=true;clearTimeout(timer);reject(error);};
        const finish=():void=>{if(!settled){settled=true;clearTimeout(timer);resolve();}};
        const idle=():void=>{clearTimeout(timer);timer=setTimeout(()=>fail(modelNetworkFailure(2300028)),300000);};
        this.abortStream=():void=>fail(new Error('CANCELLED'));
        request.on('headersReceive',(value:Object):void=>{if(!settled){received=true;parser.headers(value);}});
        request.on('dataReceive',(data:ArrayBuffer):void=>{
          if(settled)return;
          try {
            received=true;
            if(parser.push(decoder.decodeToString(new Uint8Array(data),{stream:true})))finish();
            if(!settled)idle();
          }catch(e){fail(e as Error);}
        });
        request.on('dataEnd',():void=>{
          if(settled)return;
          try {if(parser.end(decoder.decodeToString(new Uint8Array(0),{stream:false})))finish();}
          catch(e){fail(e as Error);}
        });
        idle();
        request.requestInStream(url,{method:http.RequestMethod.POST,header:headers,extraData:body,
          connectTimeout:15000,readTimeout:300000,usingCache:false,maxRedirects:0})
          .then((code:number):void=>{
            if(settled)return;
            try {onStatus?.(code);if(parser.status(code))finish();}
            catch(e){fail(e as Error);}
          }).catch((e:BusinessError)=>fail(modelNetworkFailure(e.code,received)));
      });
    } finally {this.abortStream=undefined;request.destroy();if(this.request===request)this.request=undefined;}
  }
  async post(url: string, headers: Record<string,string>, body: string): Promise<string> {
    return this.send(url,headers,http.RequestMethod.POST,body);
  }
  async get(url: string, headers: Record<string,string>, options?:HttpGetOptions): Promise<string> {
    return this.send(url,headers,http.RequestMethod.GET,undefined,options);
  }
  private async send(url: string, headers: Record<string,string>, method: http.RequestMethod, body?: string, options?:HttpGetOptions): Promise<string> {
    if (deviceInfo.sdkApiVersion < 23) throw new Error('模型网络连接需要 API 23 及以上系统，以禁止携带密钥的自动重定向');
    const request = http.createHttp(); this.request = request;
    try {
      const response = await request.request(url, {
        method: method, header: headers, extraData: body,
        expectDataType: http.HttpDataType.STRING, connectTimeout: options?.timeoutMs ?? 15000, readTimeout: options?.timeoutMs ?? 60000,
        usingCache: false, maxRedirects: 0, maxLimit: options?.maxBytes
      });
      if ((options?.rejectAccepted && response.responseCode === 202) || response.responseCode < 200 || response.responseCode >= 300) {
        if(method===http.RequestMethod.POST)throw modelHttpFailure(response.responseCode,response.result as string,retryAfterMs(response.header));
        throw new Error('模型服务返回 HTTP ' + response.responseCode + '，请检查 API 地址、密钥和额度');
      }
      return response.result as string;
    } catch (e) {
      if(e instanceof AgentModelFailure)throw e;
      if(method===http.RequestMethod.POST)throw modelNetworkFailure((e as BusinessError).code);
      const message = (e as Error).message;
      if (message.startsWith('模型服务返回 HTTP ')) throw new Error(message);
      throw new Error('模型请求失败'+errorCode(e as BusinessError)+'：请检查网络、证书和接口地址；不自动跟随重定向');
    } finally { request.destroy(); if (this.request === request) this.request = undefined; }
  }
}


import {http} from '@kit.NetworkKit';
import {BusinessError,deviceInfo} from '@kit.BasicServicesKit';
import {util} from '@kit.ArkTS';
import {RunControl} from '../core/types';
import {SkillNetwork,SkillResponse} from '../core/eta/skills/publicGitHubSkillSource';

// Dedicated anonymous GET requests. Do not reuse a browser or model connection.
export class PublicSkillNetwork implements SkillNetwork {
  private report?:(stage:string)=>void;
  constructor(report?:(stage:string)=>void){this.report=report;}
  decode(bytes:Uint8Array):string{
    if(!bytes.length)return '';
    return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(bytes);
  }
  private create():http.HttpRequest{
    try{
      const version=deviceInfo.sdkApiVersion;
      if(!Number.isInteger(version)||version<23)throw Error('UNSUPPORTED_SDK');
      const request=http.createHttp();
      if(!request)throw Error('NO_HANDLE');
      return request;
    }catch(error){
      const denied=(error as BusinessError)?.code===201;
      this.report?.(denied?'skill.network.create.denied':'skill.network.create');
      throw Error(denied?'GITHUB_NETWORK_DENIED':'GITHUB_NETWORK_ERROR');
    }
  }
  async get(url:string,headers:Record<string,string>,maxBytes:number,control:RunControl):Promise<SkillResponse>{
    control.check();
    if(!url.startsWith('https://api.github.com/repos/')&&!url.startsWith('https://codeload.github.com/'))
      throw Error('INVALID_GITHUB_SOURCE');
    const request=this.create();
    let closed=false;
    const close=():void=>{
      if(closed)return;
      closed=true;
      try{request.destroy();}catch(_){this.report?.('skill.network.close');}
    };
    const stop=control.onStop(close);
    let phase='request';
    try{
      const response=await request.request(url,{
        method:http.RequestMethod.GET,header:headers,expectDataType:http.HttpDataType.ARRAY_BUFFER,
        connectTimeout:15000,readTimeout:60000,usingCache:false,maxRedirects:0,maxLimit:maxBytes
      });
      control.check();
      phase='response';
      if(!response||!Number.isInteger(response.responseCode)||response.responseCode<100||response.responseCode>599||
        (response.responseCode===200&&(!(response.result instanceof ArrayBuffer)||!response.result.byteLength)))
        throw Error('INVALID_GITHUB_RESPONSE');
      const source=response.header as Record<string,string>;
      const fields:Record<string,string>={};
      if(source)Object.keys(source).forEach((name:string):void=>{
        const key=name.toLowerCase();
        if(['etag','x-ratelimit-remaining','x-ratelimit-reset','retry-after'].includes(key))fields[key]=String(source[name]);
      });
      const body=response.result instanceof ArrayBuffer?new Uint8Array(response.result):new Uint8Array(0);
      return {status:response.responseCode,headers:fields,body};
    }catch(error){
      control.check();
      const denied=(error as BusinessError)?.code===201;
      this.report?.('skill.network.'+phase+(denied?'.denied':''));
      if(phase==='response')throw Error('INVALID_GITHUB_RESPONSE');
      throw Error(denied?'GITHUB_NETWORK_DENIED':'GITHUB_NETWORK_ERROR');
    }finally{stop();close();}
  }
}

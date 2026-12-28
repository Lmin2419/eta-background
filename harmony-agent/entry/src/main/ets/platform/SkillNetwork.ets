import {http} from '@kit.NetworkKit';
import {deviceInfo} from '@kit.BasicServicesKit';
import {util} from '@kit.ArkTS';
import {RunControl} from '../core/types';
import {SkillNetwork,SkillResponse} from '../core/eta/skills/publicGitHubSkillSource';

// Dedicated anonymous GET requests. Do not reuse a browser or model connection.
export class PublicSkillNetwork implements SkillNetwork {
  decode(bytes:Uint8Array):string{return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(bytes);}
  async get(url:string,headers:Record<string,string>,maxBytes:number,control:RunControl):Promise<SkillResponse>{
    control.check();
    if(deviceInfo.sdkApiVersion<23||(!url.startsWith('https://api.github.com/repos/')&&!url.startsWith('https://codeload.github.com/')))
      throw Error('INVALID_GITHUB_SOURCE');
    const request=http.createHttp();
    const stop=control.onStop(()=>request.destroy());
    try{
      const response=await request.request(url,{
        method:http.RequestMethod.GET,header:headers,expectDataType:http.HttpDataType.ARRAY_BUFFER,
        connectTimeout:15000,readTimeout:60000,usingCache:false,maxRedirects:0,maxLimit:maxBytes
      });
      control.check();
      const source=response.header as Record<string,string>;
      const fields:Record<string,string>={};
      Object.keys(source).forEach((name:string):void=>{
        const key=name.toLowerCase();
        if(['etag','x-ratelimit-remaining','x-ratelimit-reset','retry-after'].includes(key))fields[key]=String(source[name]);
      });
      return {status:response.responseCode,headers:fields,body:new Uint8Array(response.result as ArrayBuffer)};
    }catch(_){control.check();throw Error('GITHUB_NETWORK_ERROR');}
    finally{stop();if(!control.cancelled)request.destroy();}
  }
}

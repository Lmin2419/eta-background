import { http } from '@kit.NetworkKit';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { WebHttpTransport, WebReceiver } from '../core/eta/web/webHttpTransport';

// Anonymous, web-only requests use a fresh NetworkKit handle for each redirect.
// Certificate validation stays at the system default. No model headers or browser cookies are reused.
function begin(url:string,headers:Record<string,string>,timeout:number,listener:WebReceiver):()=>void{
  if(deviceInfo.sdkApiVersion<23)throw Error('WEB_NETWORK_ERROR');
  const request=http.createHttp();
  try{
    request.on('headersReceive',(value:Object):void=>{
      const fields=value as Record<string,string>;
      let type='',location='',challenge=false;
      Object.keys(fields).forEach((name:string):void=>{
        const key=name.toLowerCase();
        if(key==='content-type')type=String(fields[name]);
        if(key==='location')location=String(fields[name]);
        if(key==='cf-mitigated')challenge=String(fields[name]).toLowerCase()==='challenge';
      });
      listener.headers(type,location,challenge);
    });
    request.on('dataReceive',(data:ArrayBuffer):void=>listener.data(new Uint8Array(data)));
    request.on('dataEnd',():void=>listener.end());
    request.requestInStream(url,{method:http.RequestMethod.GET,header:headers,usingCache:false,
      connectTimeout:timeout,readTimeout:timeout,maxRedirects:0})
      .then((status:number):void=>listener.status(status))
      .catch((error:BusinessError):void=>listener.error(error.code));
  }catch(e){
    request.destroy();
    throw e as Error;
  }
  return ():void=>request.destroy();
}
export function createWebHttp():WebHttpTransport{
  return new WebHttpTransport(begin,(bytes:Uint8Array,charset:string,fatal:boolean,stream:boolean):string=>{
    return util.TextDecoder.create(charset,{fatal:fatal}).decodeToString(bytes,{stream:stream});
  });
}

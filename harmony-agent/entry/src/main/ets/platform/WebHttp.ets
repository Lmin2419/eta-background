import { http } from '@kit.NetworkKit';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { WebHttpTransport, WebReceiver } from '../core/eta/web/webHttpTransport';

// Anonymous, web-only requests use a fresh NetworkKit handle for each redirect.
// Certificate validation stays at the system default. No model headers or browser cookies are reused.
function begin(url:string,headers:Record<string,string>,timeout:number,listener:WebReceiver,report?:(stage:string)=>void):()=>void{
  let current:http.HttpRequest|undefined;
  let closed=false,phase='create';
  const close=():void=>{
    if(closed)return;
    closed=true;
    try{current?.destroy();}catch(_){report?.('web.network.close');}
  };
  const fail=(stage:string,code:number=0):void=>{
    if(closed)return;
    report?.('web.network.'+stage+(code===201?'.denied':''));
    listener.error(code);
  };
  try{
    const version=deviceInfo.sdkApiVersion;
    if(!Number.isInteger(version)||version<23)throw Error('UNSUPPORTED_SDK');
    const request=http.createHttp();
    if(!request)throw Error('NO_HANDLE');
    current=request;
    phase='request';
    request.on('headersReceive',(value:Object):void=>{
      if(closed)return;
      const fields=value as Record<string,string>;
      let type='',location='',challenge=false;
      if(fields)Object.keys(fields).forEach((name:string):void=>{
        const key=name.toLowerCase();
        if(key==='content-type')type=String(fields[name]);
        if(key==='location')location=String(fields[name]);
        if(key==='cf-mitigated')challenge=String(fields[name]).toLowerCase()==='challenge';
      });
      listener.headers(type,location,challenge);
    });
    request.on('dataReceive',(data:ArrayBuffer):void=>{
      if(closed)return;
      if(!(data instanceof ArrayBuffer)){fail('data');return;}
      if(data.byteLength)listener.data(new Uint8Array(data));
    });
    request.on('dataEnd',():void=>{if(!closed)listener.end();});
    request.requestInStream(url,{method:http.RequestMethod.GET,header:headers,usingCache:false,
      connectTimeout:timeout,readTimeout:timeout,maxRedirects:0})
      .then((status:number):void=>{
        if(closed)return;
        if(!Number.isInteger(status)||status<100||status>599){fail('status');return;}
        listener.status(status);
      })
      .catch((error:BusinessError):void=>fail('request',error?.code||0));
  }catch(error){fail(phase,(error as BusinessError)?.code||0);}
  return close;
}
export function createWebHttp(report?:(stage:string)=>void):WebHttpTransport{
  const start=(url:string,headers:Record<string,string>,timeout:number,listener:WebReceiver):()=>void=>
    begin(url,headers,timeout,listener,report);
  return new WebHttpTransport(start,(bytes:Uint8Array,charset:string,fatal:boolean,stream:boolean):string=>{
    if(!bytes.length)return '';
    return util.TextDecoder.create(charset,{fatal:fatal}).decodeToString(bytes,{stream:stream});
  });
}

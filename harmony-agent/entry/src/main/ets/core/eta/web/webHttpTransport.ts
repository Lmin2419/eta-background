// Ported from agent/web/WebHttpTransport.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {resolveLink} from './webPageContent';
import {webUrl} from './webUrl';
import {decodeWebResponse,DecodeBytes,WebDecoded,WEB_MAX_BYTES} from './webResponseDecoder';
import type {HttpTransport} from '../../model';

export interface WebOptions {timeoutMs:number;maxBytes:number;accept:string;allowXml:boolean}
export interface WebText extends WebDecoded {status:number;finalUrl:string;challengeDetected:boolean;truncated:boolean}
export interface WebBackend extends HttpTransport {
  webGet?(url:string,options:WebOptions):Promise<WebText>;
}
export interface WebReceiver {
  headers:(contentType:string,location:string,challenge:boolean)=>void;
  status:(value:number)=>void;
  data:(bytes:Uint8Array)=>void;
  end:()=>void;
  error:(code:number)=>void;
}
export type WebStart=(url:string,headers:Record<string,string>,timeout:number,listener:WebReceiver)=>()=>void;
interface Reply {
  status:number;contentType:string;location:string;challengeDetected:boolean;bytes:Uint8Array;truncated:boolean;
}
export class WebRequestFailure extends Error {
  host:string;
  constructor(code:string,url:string){
    super(code);
    this.host=/^https:\/\/(\[[^\]]+\]|[^:/?#]+)/i.exec(url)?.[1]||'';
  }
}
function failureCode(code:number):string{
  if(code===201)return 'WEB_PERMISSION_DENIED';
  if(code===2300028)return 'WEB_TIMEOUT';
  if(code===2300006)return 'WEB_DNS_ERROR';
  if(code===2300007)return 'WEB_CONNECTION_ERROR';
  if([2300035,2300058,2300059,2300060,2300066,2300077,2300083,2300090,2300091].includes(code))return 'WEB_TLS_ERROR';
  if([2300001,2300008,2300016].includes(code))return 'WEB_PROTOCOL_ERROR';
  return 'WEB_NETWORK_ERROR';
}
// Only a normalized success body and a small allowlist of metadata cross the transport boundary.
export class WebHttpTransport {
  private start:WebStart;
  private decode:DecodeBytes;
  private closed=false;
  private active=new Set<()=>void>();
  constructor(start:WebStart,decode:DecodeBytes){this.start=start;this.decode=decode;}
  close():void{this.closed=true;this.active.forEach(cancel=>cancel());}
  private request(url:string,accept:string,timeout:number,max:number):Promise<Reply>{
    return new Promise<Reply>((resolve,reject)=>{
      let status=0,contentType='',location='',challengeDetected=false,done=false,ended=false,truncated=false;
      let buffer=new Uint8Array(Math.min(max,16384)),length=0,abort:(()=>void)|undefined;
      const cleanup=()=>{
        done=true;clearTimeout(timer);this.active.delete(cancel);
        abort?.();
      };
      const fail=(code:string)=>{
        if(done)return;
        cleanup();reject(new WebRequestFailure(code,url));
      };
      const cancel=()=>fail('WEB_CANCELLED');
      const timer=setTimeout(()=>fail('WEB_TIMEOUT'),timeout);
      const finish=()=>{
        if(done||!status)return;
        const success=status>=200&&status<300;
        if(success&&!ended&&!truncated)return;
        cleanup();
        resolve({status,contentType,location,challengeDetected,bytes:success?buffer.slice(0,length):new Uint8Array(0),
          truncated:success&&truncated});
      };
      this.active.add(cancel);
      try{
        abort=this.start(url,{Accept:accept},timeout,{
          headers:(type,where,challenge)=>{contentType=type;location=where;challengeDetected=challenge;},
          status:value=>{status=value;finish();},
          data:bytes=>{
            if(done||truncated)return;
            const count=Math.min(bytes.length,max-length);
            if(length+count>buffer.length){
              const next=new Uint8Array(Math.min(max,Math.max(length+count,buffer.length*2)));
              next.set(buffer);buffer=next;
            }
            buffer.set(bytes.subarray(0,count),length);
            length+=count;truncated=count<bytes.length;finish();
          },
          end:()=>{ended=true;finish();},
          error:code=>fail(failureCode(code))
        });
        if(done)abort();
      }catch{fail('WEB_NETWORK_ERROR');}
    });
  }
  async get(rawUrl:string,options:WebOptions):Promise<WebText>{
    const {maxBytes,timeoutMs,allowXml,accept}=options;
    if(!Number.isInteger(maxBytes)||maxBytes<1||maxBytes>WEB_MAX_BYTES||
      !Number.isInteger(timeoutMs)||timeoutMs<1||timeoutMs>30000)throw Error('INVALID_ARGUMENT');
    const deadline=Date.now()+timeoutMs,visited=new Set<string>();
    let url=webUrl(rawUrl);
    for(let redirect=0;;redirect++){
      if(this.closed)throw Error('WEB_CANCELLED');
      if(visited.has(url))throw Error('WEB_REDIRECT_LOOP');
      visited.add(url);
      const remaining=deadline-Date.now();
      if(remaining<=0)throw new WebRequestFailure('WEB_TIMEOUT',url);
      const reply=await this.request(url,accept,remaining,maxBytes);
      if(this.closed)throw Error('WEB_CANCELLED');
      const {status,challengeDetected,truncated}=reply;
      if([301,302,303,307,308].includes(status)){
        if(redirect>=5)throw Error('WEB_REDIRECT_LIMIT');
        const target=resolveLink(url,reply.location);
        if(!target)throw Error('WEB_REDIRECT_INVALID');
        url=webUrl(target);
        continue;
      }
      const decoded=status>=200&&status<300?
        decodeWebResponse(reply.bytes,reply.contentType,truncated,this.decode,allowXml):
        {text:'',contentType:'',charset:'',lossy:false};
      return {...decoded,status,finalUrl:url,challengeDetected,truncated};
    }
  }
}

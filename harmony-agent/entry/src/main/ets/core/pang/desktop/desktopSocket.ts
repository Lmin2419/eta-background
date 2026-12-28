// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/remote/{DesktopBridgeConfig,DesktopBridgeTls,DesktopBridgeClient}.kt @ bc97071
export interface DesktopAddress {host:string;port:number;authority:string;pin:string}
export interface DesktopPair {address:DesktopAddress; token:string}
export function desktopPair(code:string):DesktopPair|null{
  const match=/^pxp:\/\/([a-z0-9.-]+)(?::([0-9]{1,5}))?\/?\?([^#\s]+)$/i.exec(code.trim());
  if(!match)return null;
  const host=match[1],port=Number(match[2]||443);
  if(host.length>253||host.split('.').some(label=>!(/^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i.test(label)))||port<1||port>65535)return null;
  let token='',pin='';
  for(const part of match[3].split('&')){
    const pos=part.indexOf('=');
    const key=part.slice(0,pos);
    let value='';
    try{value=decodeURIComponent(part.slice(pos+1));}catch{return null;}
    if(key==='token'&&!token&&/^[a-z0-9._~+\/-]+=*$/i.test(value))token=value;
    else if(key==='pin'&&!pin&&/^[A-Za-z0-9_-]{43}$/.test(value))pin=value;
    else return null;
  }
  const authority=host+(port===443?'':':'+port);
  return pin&&token?{address:{host,port,authority,pin},token}:null;
}

export type DesktopError='network'|'certificate'|'auth'|'protocol'|'timeout'|'storage'|'pair'|'request'|'large'|'';
/** The TLS layer never receives the token. The fingerprint must come from this same socket's validated leaf. */
export interface DesktopTls {
  open(address:DesktopAddress,receive:(bytes:Uint8Array)=>void,closed:()=>void):Promise<string>;
  write(bytes:Uint8Array):Promise<void>;
  close():void;
}
export interface DesktopCodec {
  random(size:number):Uint8Array;
  encode(s:string):Uint8Array;
  decode(bytes:Uint8Array):string;
  base64(bytes:Uint8Array):string;
  sha1(bytes:Uint8Array):Promise<Uint8Array>;
}
const MAX=16*1024*1024;
function join(first:Uint8Array,second:Uint8Array):Uint8Array{
  if(!first.byteLength)return second;
  const bytes=new Uint8Array(first.length+second.length);
  bytes.set(first);bytes.set(second,first.length);return bytes;
}
export class DesktopSocket {
  private phase:'tls'|'upgrade'|'connected'|'closed'='tls';
  private expected='';
  private input=new Uint8Array(0) as Uint8Array;
  private parts=new Uint8Array(0) as Uint8Array;
  private fragmented=false;
  private timer:ReturnType<typeof setTimeout>|undefined;
  private queue:Promise<void>=Promise.resolve();
  private idle=60000;
  heartbeat(intervalMs:number):void{
    this.idle=intervalMs*4;
    if(this.phase==='connected')this.deadline(this.idle);
  }
  constructor(private tls:DesktopTls,private codec:DesktopCodec,private ready:()=>void,
    private message:(value:string)=>void,private disconnected:(error:DesktopError)=>void){}
  private deadline(ms:number):void{
    clearTimeout(this.timer);
    this.timer=setTimeout(()=>this.fail('timeout'),ms);
  }
  private fail(reason:DesktopError):void{
    if(this.phase==='closed')return;
    this.close();this.disconnected(reason);
  }
  close():void{
    if(this.phase==='closed')return;
    clearTimeout(this.timer);
    this.phase='closed';
    this.tls.close();
  }
  async connect(config:DesktopPair):Promise<void>{
    this.deadline(15000);
    try{
      const actual=await this.tls.open(config.address,bytes=>this.receive(bytes),()=>this.fail('network'));
      if(this.phase!=='tls')return;
      if(actual!==config.address.pin){this.fail('certificate');return;}
      const key=this.codec.base64(this.codec.random(16));
      const accept=await this.codec.sha1(this.codec.encode(key+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11'));
      if(this.phase!=='tls')return;
      this.expected=this.codec.base64(accept);
      this.phase='upgrade';
      await this.tls.write(this.codec.encode('GET /v1/ws HTTP/1.1\r\nHost: '+config.address.authority+
        '\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: '+key+
        '\r\nAuthorization: Bearer '+config.token+'\r\n\r\n'));
    }catch(error){this.fail(error instanceof Error&&error.message==='certificate'?'certificate':'network');}
  }
  // dsh-bridge/lib/ws.js MAX_MESSAGE_BYTES. A large selection must not break the pinned link.
  send(json:string):boolean{
    const encoded=this.codec.encode(json);
    if(encoded.length>MAX)return false;
    this.frame(1,encoded);return true;
  }
  private frame(op:number,body:Uint8Array):void{
    if(this.phase!=='connected'||body.length>MAX){this.fail('protocol');return;}
    const count=body.length,offset=count<126?2:count<=65535?4:10;
    const bytes=new Uint8Array(offset+4+count);
    bytes[0]=128|op;bytes[1]=128|(offset===2?count:offset===4?126:127);
    const view=new DataView(bytes.buffer);
    if(offset===4)view.setUint16(2,count);
    if(offset===10)view.setUint32(6,count);
    const mask=this.codec.random(4);
    bytes.set(mask,offset);
    for(let i=0;i<count;i++)bytes[offset+4+i]=body[i]^mask[i%4];
    this.queue=this.queue.then(async()=>{if(this.phase==='connected')await this.tls.write(bytes);}).catch(()=>this.fail('network'));
  }
  private receive(bytes:Uint8Array):void{
    if(this.phase==='closed')return;
    if(this.phase==='tls'){this.fail('protocol');return;}
    try{
      this.input=join(this.input,bytes);
      if(this.phase==='upgrade'){
        let end=-1;
        for(let i=3;i<Math.min(16384,this.input.length);i++){
          if(this.input[i-3]===13&&this.input[i-2]===10&&this.input[i-1]===13&&this.input[i]===10){end=i-3;break;}
        }
        if(end<0){if(this.input.length>=16384)this.fail('protocol');return;}
        const lines=this.codec.decode(this.input.subarray(0,end)).split('\r\n');
        if(/^HTTP\/1\.1 (401|403)\b/.test(lines[0])){this.fail('auth');return;}
        const headers=new Map<string,string>();
        for(const line of lines.slice(1)){
          const pos=line.indexOf(':');
          if(pos<1)throw new Error('header');
          headers.set(line.slice(0,pos).toLowerCase(),line.slice(pos+1).trim());
        }
        if(!/^HTTP\/1\.1 101\b/.test(lines[0])||headers.get('upgrade')?.toLowerCase()!=='websocket'||
          !headers.get('connection')?.toLowerCase().split(/\s*,\s*/).includes('upgrade')||
          headers.get('sec-websocket-accept')!==this.expected||headers.has('sec-websocket-extensions'))throw new Error('upgrade');
        this.input=this.input.subarray(end+4);
        this.phase='connected';this.ready();
        // The first client write may fail synchronously inside ready().
        // A closed transport must not acquire another idle timer.
        if(this.phase!=='connected')return;
      }
      this.deadline(this.idle);
      while(this.phase==='connected'&&this.input.length>=2){
        const data=this.input,view=new DataView(data.buffer,data.byteOffset,data.length);
        const fin=!!(data[0]&128),op=data[0]&15,n=data[1]&127;
        const offset=n<126?2:n===126?4:10;
        if(data.length<offset)return;
        if((data[0]&112)||(data[1]&128)||(offset===10&&view.getUint32(2)))throw new Error('frame');
        const length=offset===2?n:offset===4?view.getUint16(2):view.getUint32(6);
        if(length>MAX||(op>=8&&(!fin||length>125)))throw new Error('length');
        if(data.length<offset+length)return;
        const payload=data.subarray(offset,offset+length);
        this.input=data.subarray(offset+length);
        if(op===8){this.fail('network');return;}
        if(op===9){this.frame(10,payload);continue;}
        if(op===10)continue;
        if(op!==(this.fragmented?0:1)||this.parts.length+length>MAX)throw new Error('message');
        this.parts=join(this.parts,payload);this.fragmented=!fin;
        if(fin){
          const text=this.codec.decode(this.parts);
          this.parts=new Uint8Array(0);this.message(text);
        }
      }
    }catch{this.fail('protocol');}
  }
}

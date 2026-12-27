// Synthetic in-memory peer for DesktopBridgeClient/Protocol @ bc97071. No device, credentials or network.
import {createHash,randomBytes,randomUUID} from 'node:crypto';
import {setImmediate as flush} from 'node:timers/promises';
import {DesktopClient} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {DesktopCodec} from '../../../entry/src/main/ets/core/pang/desktop/desktopSocket';
type Frame=Record<string,unknown>;
const codec:DesktopCodec={
  random:randomBytes,sha1:async bytes=>createHash('sha1').update(bytes).digest(),
  encode:s=>Buffer.from(s),decode:data=>Buffer.from(data).toString(),base64:data=>Buffer.from(data).toString('base64')
};
export class DeskPeer {
  requests:Frame[]=[];
  hello:Frame={features:['heartbeat','reading'],protocol:1};
  snapshot:Frame={cursor:3,items:[{seq:3,k:'user',text:'example'}]};
  reply:(request:Frame)=>Frame|null|undefined=()=>undefined;
  private saved='';
  private incoming:(bytes:Uint8Array)=>void=()=>{};
  disconnect:()=>void=()=>{};
  client=new DesktopClient({
    codec,uuid:randomUUID,read:async()=>this.saved,save:async value=>{this.saved=value;},clear:async()=>{this.saved='';},
    tls:()=>({
      open:async(address,onBytes,close)=>{this.incoming=onBytes;this.disconnect=close;return address.pin;},
      write:async bytes=>{
        const wire=Buffer.from(bytes);
        if(wire[0]===71){
          const key=/Sec-WebSocket-Key: (.*)\r/.exec(wire.toString())![1];
          const answer=createHash('sha1').update(key+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
          this.incoming(Buffer.from('HTTP/1.1 101 OK\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: '+answer+'\r\n\r\n'));
          return;
        }
        const n=wire[1]&127,start=n<126?2:n===126?4:10;
        const json=wire.subarray(start+4);
        for(let i=0;i<json.length;i++)json[i]^=wire[start+i%4];
        const request:Frame=JSON.parse(json.toString());this.requests.push(request);
        const data=this.reply(request);
        this.push({id:request.id,t:'res',ok:data!==null,data:data??(request.op==='hello'?this.hello:
          request.op==='sessions.list'?{sessions:[{id:'desk',title:'test'}]}:{ok:true})});
        if(request.op==='sessions.follow')this.push({t:'snapshot',sessionId:'desk',...this.snapshot});
      },close(){}
    })
  });
  push(frame:Frame):void{
    const payload=Buffer.from(JSON.stringify(frame));
    const header=payload.length<126?Buffer.from([129,payload.length]):Buffer.from([129,126,payload.length>>8,payload.length&255]);
    this.incoming(Buffer.concat([header,payload]));
  }
  async open(features:string[]=[]):Promise<DesktopClient>{
    this.hello.features=['heartbeat','reading',...features];
    await this.client.pair('pxp://peer.example?pin='+'A'.repeat(43)+'&token=sample');
    await flush();
    this.client.select('desk');await flush();
    return this.client;
  }
  all(op:string):Frame[]{return this.requests.filter(frame=>frame.op===op);}
}

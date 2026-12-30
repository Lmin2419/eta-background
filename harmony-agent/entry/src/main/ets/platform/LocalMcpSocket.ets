// Ported from agent/mcp/server/McpHttpServer.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { socket } from '@kit.NetworkKit';
import { util } from '@kit.ArkTS';
import { LocalMcpRequest } from '../core/pang/tools/localMcpRequest';
import { LocalSocket,ServerBinding } from '../core/pang/tools/localMcp';

const MAX_CONNECTIONS=16;
const IDLE_TIMEOUT_MS=60000;

export class LocalMcpSocket implements LocalSocket {
  private report:(stage:string)=>void;
  constructor(report:(stage:string)=>void=()=>{}){this.report=report;}

  private async release(client:socket.TCPSocketConnection):Promise<void>{
    try{await client.close();}catch(_){this.report('mcp.local.client.close');}
  }

  async bind(port:number,handle:(request:string)=>Promise<string>):Promise<ServerBinding>{
    let server:socket.TCPSocketServer;
    try{
      server=socket.constructTCPSocketServerInstance();
      if(!server)throw Error('MCP_SERVICE_UNAVAILABLE');
    }catch(_){
      this.report('mcp.local.create');
      throw Error('MCP_LISTEN_FAILED');
    }
    const clients=new Map<socket.TCPSocketConnection,()=>Promise<void>>();
    let closed=false;
    const close=async():Promise<void>=>{
      if(closed)return;
      closed=true;
      // A client can be closed by the OS without a matching close callback.
      for(const stop of Array.from(clients.values()))await stop();
      try{await server.close();}catch(e){
        this.report('mcp.local.close');
        throw Error('MCP_CLOSE_FAILED');
      }
    };
    try{
      server.on('connect',(c:socket.TCPSocketConnection)=>{
        if(!c){this.report('mcp.local.client.empty');return;}
        if(closed||clients.size>=MAX_CONNECTIONS){void this.release(c);return;}
        let done=false;
        let timer=-1;
        const forget=():boolean=>{
          clearTimeout(timer);
          done=true;
          return clients.delete(c);
        };
        const closeClient=async():Promise<void>=>{
          if(forget())await this.release(c);
        };
        const resetIdle=():void=>{
          clearTimeout(timer);
          timer=setTimeout(()=>{void closeClient();},IDLE_TIMEOUT_MS);
        };
        clients.set(c,closeClient);
        try{
          const decoder=util.TextDecoder.create('utf-8',{fatal:true});
          const request=new LocalMcpRequest((bytes:Uint8Array):string=>decoder.decodeToString(bytes));
          resetIdle();
          c.on('close',()=>{forget();});
          c.on('error',()=>{this.report('mcp.local.client.error');void closeClient();});
          c.on('message',(event:socket.SocketMessageInfo)=>{
            if(closed||done)return;
            try{
              if(!event?.message?.byteLength){void closeClient();return;}
              resetIdle();
              const raw=request.push(new Uint8Array(event.message));
              if(raw===undefined)return;
              done=true;
              void handle(raw).then(async(reply:string)=>{
                if(!closed&&clients.has(c))await c.send({data:reply});
              }).catch(()=>{this.report('mcp.local.reply');}).finally(()=>{void closeClient();});
            }catch(_){void closeClient();}
          });
        }catch(_){this.report('mcp.local.client.start');void closeClient();}
      });
      await server.listen({address:'127.0.0.1',family:1,port});
    }catch(_){
      this.report('mcp.local.listen');
      try{await close();}catch(_){/* reported at close */ }
      throw Error('MCP_LISTEN_FAILED');
    }
    return {close:close};
  }
}

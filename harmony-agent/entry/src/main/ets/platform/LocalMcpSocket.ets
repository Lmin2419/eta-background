import { socket } from '@kit.NetworkKit';
import { util } from '@kit.ArkTS';
import { completeRequest,LocalSocket,ServerBinding } from '../core/pang/tools/localMcp';

export class LocalMcpSocket implements LocalSocket {
  async bind(port:number,handle:(request:string)=>Promise<string>):Promise<ServerBinding>{
    const server:socket.TCPSocketServer=socket.constructTCPSocketServerInstance();
    const clients=new Set<socket.TCPSocketConnection>();
    let closed=false;
    server.on('connect',(c:socket.TCPSocketConnection)=>{
      if(closed||clients.size>=8){void c.close().catch(()=>{});return;}
      clients.add(c);
      const decoder=util.TextDecoder.create('utf-8');
      let raw='',done=false;
      const timer=setTimeout(()=>{void closeClient();},10000);
      const closeClient=async():Promise<void>=>{
        clearTimeout(timer);done=true;
        if(clients.delete(c))await c.close().catch(()=>{});
      };
      c.on('close',()=>{clearTimeout(timer);done=true;clients.delete(c);});
      c.on('error',()=>{void closeClient();});
      c.on('message',(event:socket.SocketMessageInfo)=>{
        if(closed||done)return;
        try{
          raw+=decoder.decodeToString(new Uint8Array(event.message),{stream:true});
          if(!completeRequest(raw))return;
          done=true;
          void handle(raw).then(async(reply:string)=>{
            if(!closed&&clients.has(c))await c.send({data:reply});
          }).catch(()=>{}).finally(()=>{void closeClient();});
        }catch(_){void closeClient();}
      });
    });
    try{await server.listen({address:'127.0.0.1',family:1,port});}
    catch(e){await server.close().catch(()=>{});throw Error('MCP_LISTEN_FAILED');}
    return {close:async():Promise<void>=>{
      closed=true;
      for(const c of Array.from(clients))await c.close().catch(()=>{});
      clients.clear();await server.close();
    }};
  }
}

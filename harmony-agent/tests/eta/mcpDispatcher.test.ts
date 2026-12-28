// Ported from agent/mcp/server/McpServerDispatcherTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {createServer,connect} from 'node:net';
import {LocalMcpRequest,MCP_BODY_BYTES} from '../../entry/src/main/ets/core/pang/tools/localMcpRequest';
import {LocalMcp} from '../../entry/src/main/ets/core/pang/tools/localMcp';
import {McpHttpClient} from '../../entry/src/main/ets/core/eta/mcp/mcpHttpClient';
import {emptyMcpServer,MCP_LATEST,MCP_LEGACY} from '../../entry/src/main/ets/core/eta/mcp/mcpTypes';
import {FetchMcpTransport} from './mcpFixture';

// Both product endpoints use a throwaway localhost listener and in-memory stores.
async function loopback(){
  let dispatch:(raw:string)=>Promise<string>;
  let metadata='';
  const keys=new Map<string,string>();
  const methods:string[]=[];
  const server=createServer(socket=>{
    const request=new LocalMcpRequest(bytes=>new TextDecoder('utf-8',{fatal:true}).decode(bytes));
    socket.setTimeout(5000,()=>socket.destroy());
    socket.on('error',()=>{socket.destroy();});
    socket.on('data',data=>{
      if(data.toString().startsWith('DELETE ')){socket.end('HTTP/1.1 405 Error\r\nConnection: close\r\nContent-Length: 0\r\n\r\n');return;}
      const raw=request.push(data);
      if(raw===undefined)return;
      socket.pause();
      if(raw.startsWith('POST '))methods.push(JSON.parse(raw.split('\r\n\r\n')[1]).method);
      void dispatch(raw).then(reply=>socket.end(reply));
    });
  });
  await new Promise<void>((resolve,reject)=>server.on('error',reject).listen(0,'127.0.0.1',resolve));
  const port=(server.address() as {port:number}).port;
  const host=new LocalMcp({read:async()=>metadata,write:async raw=>{metadata=raw;}},{
    put:async(k,v)=>{keys.set(k,v);},get:async k=>keys.get(k)||'',remove:async k=>{keys.delete(k);}
  },randomUUID,{bind:async(p,fn)=>{
    assert.equal(p,port);dispatch=fn;
    return {close:()=>new Promise<void>(resolve=>server.close(()=>resolve()))};
  }},async()=>'{"ok":true,"battery":80}');
  await host.configure(true,port);
  const {url,headers}=JSON.parse(host.clientConfig()).mcpServers.pang;
  const transport=new FetchMcpTransport();
  const client=(protocolMode='auto')=>new McpHttpClient({...emptyMcpServer('PANG',url),protocolMode},
    headers.Authorization.substring('Bearer '.length),transport);
  const modern=async(method:string,headerMethod=method,version=MCP_LATEST,params={})=>{
    const response=await fetch(url,{method:'POST',headers:{...headers,'Content-Type':'application/json',
      'Mcp-Method':headerMethod,'MCP-Protocol-Version':version},body:JSON.stringify({
        jsonrpc:'2.0',method,id:9,params:{...params,_meta:{'io.modelcontextprotocol/protocolVersion':version}}})});
    return {status:response.status,...await response.json() as {result?:Record<string,unknown>;error?:{code:number}}};
  };
  const chunked=()=>new Promise<string>((resolve,reject)=>{
    const payload=Buffer.from(JSON.stringify({jsonrpc:'2.0',id:3,method:'tools/list',params:{
      _meta:{'io.modelcontextprotocol/protocolVersion':MCP_LATEST,'io.modelcontextprotocol/clientInfo':{name:'合成客户端'}}}}));
    const split=payload.indexOf('合')+1;
    const socket=connect(port,'127.0.0.1',()=>{
      socket.write('POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:'+port+'\r\nContent-Type: application/json\r\nAuthorization: '+
        headers.Authorization+'\r\nMcp-Method: tools/list\r\nMCP-Protocol-Version: '+MCP_LATEST+'\r\nTransfer-Encoding: chunked\r\n\r\n');
      for(const part of [payload.subarray(0,split),payload.subarray(split)]){
        socket.write(part.length.toString(16)+'\r\n');socket.write(part);socket.write('\r\n');
      }
      socket.write('0\r\n\r\n');
    });
    let answer='';
    socket.setTimeout(5000,()=>socket.destroy(Error('loopback timeout')));
    socket.on('error',reject).on('data',part=>{answer+=part.toString();}).on('end',()=>resolve(answer));
  });
  return {client,host,methods,modern,chunked,metadata:()=>metadata,close:async()=>{await transport.releaseDone;await host.foreground(false);}};
}

test('etaOwnClientDiscoversAndCallsToolsWithModernProtocol',async()=>{
  const f=await loopback();
  const discovery=f.client(),caller=f.client();
  try{
    const list=await discovery.discoverCatalog();
    assert.equal(list.protocolVersion,MCP_LATEST);
    assert.equal(list.cacheTtlMs,30000);
    assert.deepEqual(list.tools.map(t=>t.name),['device_status','time_now']);
    const result=await caller.callTool(list.tools[0],{});
    assert.equal(result.resultType,'complete');
    assert.equal(result.isError,false);
    assert.deepEqual(result._meta,{'io.modelcontextprotocol/serverInfo':{name:'PANG',version:'1.0'}});
    assert.deepEqual(result.content,[{type:'text',text:'{"ok":true,"battery":80}'}]);
    assert.deepEqual(f.methods,['tools/list','tools/call']);
    assert.deepEqual(f.host.calls().map(c=>c.name),['device_status']);
    assert.doesNotMatch(f.metadata(),/battery/);
    const server=await f.modern('server/discover');
    assert.equal(server.result?.cacheScope,'private');assert.equal(server.result?.ttlMs,300000);
    assert.equal(server.result?.resultType,'complete');
  }finally{discovery.close();caller.close();await f.close();}
});

test('legacyClientsUseInitializeAndSessions',async()=>{
  const f=await loopback(),client=f.client(MCP_LEGACY);
  try{
    const list=await client.discoverCatalog();
    assert.equal(list.protocolVersion,MCP_LEGACY);assert.equal(list.cacheTtlMs,null);
    const result=await client.callTool(list.tools[0],{});
    assert.equal(result.isError,false);assert.equal(result.resultType,undefined);
    assert.deepEqual(f.methods,['initialize','notifications/initialized','tools/list','tools/call']);
  }finally{client.close();await f.close();}
});

test('modernRequestsValidateMirroredHeadersAndVersion',async()=>{
  const f=await loopback();
  try{
    const wrongHeader=await f.modern('tools/list','server/discover');
    assert.equal(wrongHeader.status,400);assert.equal(wrongHeader.error?.code,-32020);
    const unsupported=await f.modern('tools/list','tools/list','2099-01-01');
    assert.equal(unsupported.status,400);assert.equal(unsupported.error?.code,-32022);
    assert.deepEqual(f.host.calls(),[]);
  }finally{await f.close();}
});

test('chunkedRequestBodiesAreAccepted',async()=>{
  const f=await loopback();
  try{
    const result=await f.chunked();
    assert.match(result,/^HTTP\/1.1 200/);
    assert.equal(JSON.parse(result.split('\r\n\r\n')[1]).result.tools[0].name,'device_status');
    assert.deepEqual(f.methods,['tools/list']);
  }finally{await f.close();}
});

test('MCP framing joins UTF-8 before decoding and supports Android body sizes',()=>{
  const parser=()=>new LocalMcpRequest(bytes=>new TextDecoder('utf8',{fatal:true}).decode(bytes));
  const head='POST /mcp HTTP/1.1\r\nContent-Length: ';
  const body='测'.repeat(30000);
  const logical=head+Buffer.byteLength(body)+'\r\n\r\n'+body;
  const raw=Buffer.from(logical);
  const reader=parser();
  for(let start=0;start<raw.length;start+=257){
    const part=reader.push(raw.subarray(start,start+257));
    assert.equal(part,start+257>=raw.length?logical:undefined);
  }
  const exact=head+MCP_BODY_BYTES+'\r\n\r\n'+'x'.repeat(MCP_BODY_BYTES);
  assert.equal(parser().push(Buffer.from(exact)),exact);
  assert.throws(()=>parser().push(Buffer.from(head+(MCP_BODY_BYTES+1)+'\r\n\r\n')),/MCP_FRAME/);
});

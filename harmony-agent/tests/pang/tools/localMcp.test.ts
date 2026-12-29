import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer,connect } from 'node:net';
import { randomUUID } from 'node:crypto';
import { LocalMcp,LocalSocket,completeRequest } from '../../../entry/src/main/ets/core/pang/tools/localMcp';

function fixture(socket:LocalSocket){
  let data='';
  const secrets=new Map<string,string>();
  const create=()=>new LocalMcp({read:async()=>data,write:async raw=>{data=raw;}},{
    put:async(id,s)=>{secrets.set(id,s);},get:async id=>secrets.get(id)||'',remove:async id=>{secrets.delete(id);}
  },randomUUID,socket,async()=>'synthetic battery status');
  return {create,data:()=>data};
}
function request(body:object,auth:string,sid='',port=8790,extra=''){
  const text=JSON.stringify({jsonrpc:'2.0',id:1,...body});
  return 'POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:'+port+'\r\nContent-Type: application/json\r\nAuthorization: '+auth+'\r\n'+extra+
    (sid?'Mcp-Session-Id: '+sid+'\r\n':'')+'Content-Length: '+Buffer.byteLength(text)+'\r\n\r\n'+text;
}
const readAuth=(host:LocalMcp):string=>JSON.parse(host.clientConfig()).mcpServers.pang.headers.Authorization;

test('loopback only, disabled until opted in, token rotation, modern headers, pause and persistence',async()=>{
  let handle:((raw:string)=>Promise<string>)|undefined;
  const f=fixture({bind:async(_port,fn)=>{handle=fn;return {close:async()=>{}};}});
  const h=f.create();await h.load();assert.equal(h.active(),false);
  await assert.rejects(h.configure(true,80));assert.throws(()=>readAuth(h));
  await h.configure(true,8790);const auth=readAuth(h);
  assert.ok(handle);assert.equal(f.data().includes(auth.slice(7)),false);
  const meta={'io.modelcontextprotocol/protocolVersion':'2026-07-28'};
  const list={method:'tools/list',params:{_meta:meta}},headers='Mcp-Method: tools/list\r\nMCP-Protocol-Version: 2026-07-28\r\n';
  assert.match(await handle(request(list,'wrong')),/HTTP\/1.1 401/);
  assert.match(await handle(request(list,auth)),/HTTP\/1.1 400/);
  const packet=request(list,auth,'',8790,headers);
  assert.equal(completeRequest(packet.slice(0,-1)),false);assert.equal(completeRequest(packet),true);
  assert.match(await handle(packet),/device_status/);
  await h.configure(true,8790,true);
  assert.match(await handle(packet),/HTTP\/1.1 401/);
  await h.foreground(false);assert.equal(h.active(),false);assert.match(await handle(packet),/HTTP\/1.1 503/);
  const reopened=f.create();await reopened.load();assert.equal(reopened.active(),true);
  await reopened.configure(false,8790);assert.equal(reopened.active(),false);
});

test('real localhost stream handles fragmented legacy initialize and authenticated calls without writing results to history',async()=>{
  let port=0;
  const f=fixture({bind:async(_port,handle)=>{
    const server=createServer(client=>{
      let raw='';
      client.on('data',chunk=>{
        raw+=chunk.toString();
        if(completeRequest(raw))void handle(raw).then(reply=>client.end(reply));
      });
    });
    await new Promise<void>((resolve,reject)=>server.on('error',reject).listen(0,'127.0.0.1',resolve));
    port=(server.address() as {port:number}).port;
    return {close:async()=>{server.close();}};
  }});
  const h=f.create();await h.configure(true,8790);
  try{
    const auth=readAuth(h);
    const send=(msg:object,sid='')=>new Promise<string>((resolve,reject)=>{
      let reply='';
      const packet=request(msg,auth,sid);
      const client=connect(port,'127.0.0.1',()=>{client.write(packet.slice(0,50));client.write(packet.slice(50));});
      client.setTimeout(5000,()=>client.destroy(Error('test timeout')));
      client.on('error',reject).on('data',buf=>{reply+=buf.toString();}).on('end',()=>resolve(reply));
    });
    const handshake=await send({method:'initialize',params:{protocolVersion:'2025-06-18'}});
    const sid=/Mcp-Session-Id: ([^\r]+)/.exec(handshake)?.[1];assert.ok(sid);
    const call={method:'tools/call',params:{name:'device_status'}};
    assert.match(await send(call),/HTTP\/1.1 404/);
    assert.match(await send(call,sid),/synthetic battery status/);
    assert.doesNotMatch(f.data(),/battery status/);
    assert.equal(h.calls()[0].name,'device_status');
    assert.equal(h.calls().length,1);
  }finally{await h.foreground(false);}
  const reopened=f.create();await reopened.load();
  try{assert.equal(reopened.calls().length,1);}finally{await reopened.foreground(false);}
});

test('read-only tier is enforced at dispatch, survives reopening and never persists client configuration',async()=>{
  let serve!:(raw:string)=>Promise<string>;
  const f=fixture({bind:async(_port,fn)=>{serve=fn;return {close:async()=>{}};}});
  const host=f.create();
  await host.load();await host.configure(true,8790);
  const auth=readAuth(host);
  assert.ok(host.clientConfig('command').includes(auth));
  assert.ok(host.clientConfig('token')===auth.slice(7));
  const meta={'io.modelcontextprotocol/protocolVersion':'2026-07-28'};
  const listing=()=>serve(request({method:'tools/list',params:{_meta:meta}},auth,'',8790,
    'Mcp-Method: tools/list\r\nMCP-Protocol-Version: 2026-07-28\r\n'));
  assert.match(await listing(),/time_now/);
  await host.setBasic(false);assert.equal(host.toolNames().length,0);
  assert.match(await listing(),/"tools":\[\]/);
  const call={method:'tools/call',params:{name:'time_now',arguments:{},_meta:meta}};
  const headers='Mcp-Method: tools/call\r\nMCP-Protocol-Version: 2026-07-28\r\nMcp-Name: time_now\r\n';
  assert.match(await serve(request(call,auth,'',8790,headers)),/Unknown tool/);
  assert.ok(!f.data().includes(auth.slice(7)));
  await host.foreground(false);
  for(const kind of ['token','json','command'] as const)assert.throws(()=>host.clientConfig(kind));
  const reopened=f.create();await reopened.load();
  assert.equal(reopened.basicEnabled(),false);
  await reopened.setBasic(true);
  assert.match(await listing(),/time_now/);
  assert.doesNotMatch(await serve(request(call,auth,'',8790,headers)),/Unknown tool/);
});

test('recent calls publish only client metadata, tool name, result and elapsed time',async()=>{
  let now=1700000000000,stored='',listener!:(raw:string)=>Promise<string>;
  const host=new LocalMcp({read:async()=>stored,write:async row=>{stored=row;}},
    {get:async()=>'offline-id'.repeat(4),put:async()=>{},remove:async()=>{}},randomUUID,
    {bind:async(_port,fn)=>{listener=fn;return {close:async()=>{}};}},
    async()=>{now+=42;return 'private output';},()=>now);
  await host.configure(true,8790);
  const auth=readAuth(host);
  const handshake=await listener(request({method:'initialize',params:{clientInfo:{name:'Reader'}}},auth));
  const sid=/Mcp-Session-Id: ([^\r]+)/.exec(handshake)?.[1];
  assert.ok(sid);
  const args={summary:'private input'};
  await listener(request({method:'tools/call',params:{name:'device_status',arguments:args}},auth,sid));
  assert.equal(host.calls()[0].client,'Reader');
  assert.equal(host.calls()[0].duration,42);
  assert.equal(host.calls()[0].ok,true);
  const meta={'io.modelcontextprotocol/protocolVersion':'2026-07-28','io.modelcontextprotocol/clientInfo':{name:'Viewer'}};
  const headers='Mcp-Method: tools/call\r\nMCP-Protocol-Version: 2026-07-28\r\nMcp-Name: time_now\r\n';
  await listener(request({method:'tools/call',params:{name:'time_now',_meta:meta}},auth,'',8790,headers));
  assert.equal(host.calls()[0].client,'Viewer');
  assert.doesNotMatch(stored,/private output|private input|offline-id/);
  now+=86400001;
  assert.equal(host.calls().length,0);
});

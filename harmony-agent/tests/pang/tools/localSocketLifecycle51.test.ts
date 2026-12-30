// McpHttpServer.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// No networking. Exercise the device adapter against system callback doubles.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as parser from '../../../entry/src/main/ets/core/pang/tools/localMcpRequest';
import type {LocalSocket} from '../../../entry/src/main/ets/core/pang/tools/localMcp';

const code=ts.transpileModule(readFileSync('entry/src/main/ets/platform/LocalMcpSocket.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
function setup(){
  const events:string[]=[],timers=new Map<number,{fn:()=>void,ms:number}>();
  let seq=0;
  const faults={register:false,read:false,listen:false,construct:false};
  let connect:(client:unknown)=>void=()=>{};
  const server={on:(kind:string,cb:typeof connect)=>{if(faults.register)throw Error('not allowed');connect=cb;},
    listen:async({address}:{address:string})=>{assert.equal(address,'127.0.0.1');if(faults.listen)throw Error('denied');},
    close:async()=>{events.push('server closed');}};
  const socket={constructTCPSocketServerInstance:()=>faults.construct?undefined:server};
  const util={TextDecoder:{create:()=>{if(faults.read)throw Error('unsupported');return {};}}};
  const exports={} as {LocalMcpSocket:new(log:(stage:string)=>void)=>LocalSocket};
  runInNewContext(code,{exports,Set,Map,Uint8Array,
    setTimeout:(fn:()=>void,ms:number)=>{timers.set(++seq,{fn,ms});return seq;},
    clearTimeout:(id:number)=>timers.delete(id),
    require:(name:string)=>name.endsWith('localMcpRequest')?parser:{socket,util}});
  function client(failure:'none'|'register'|'close'='none'){
    const row={closed:0,disconnected:()=>{},message:(_event:unknown)=>{}};
    connect({on:(name:string,cb:()=>void)=>{
      if(failure==='register')throw Error('attachment unavailable');
      if(name==='close')row.disconnected=cb;
      if(name==='message')row.message=cb;
    },close:()=>{row.closed++;if(failure==='close')throw Error('detached');return Promise.resolve();}});
    return row;
  }
  const host=new exports.LocalMcpSocket(stage=>events.push(stage));
  return {events,timers,faults,client,empty:()=>connect(undefined),start:()=>host.bind(8790,async()=>'')};
}
test('missing service, denied registration and denied listen fail cleanly and allow a subsequent start',async()=>{
  for(const stage of ['construct','register','listen'] as const){
    const f=setup();f.faults[stage]=true;
    await assert.rejects(f.start(),/MCP_LISTEN_FAILED/);
    assert.equal(f.events.filter(v=>v==='server closed').length,stage==='construct'?0:1);
    f.faults[stage]=false;
    const next=await f.start();await next.close();
    assert.equal(f.timers.size,0);
  }
});
test('the same 16 client slots and 60s idle period as Android, with no remaining timers after closing',async()=>{
  const f=setup(),server=await f.start();
  const slots=Array.from({length:16},()=>f.client());
  assert.ok(slots.every(slot=>slot.closed===0));
  assert.equal(f.timers.size,16);
  assert.ok([...f.timers.values()].every(t=>t.ms===60000));
  assert.equal(f.client().closed,1);
  slots[3].disconnected();
  const next=f.client();
  assert.equal(next.closed,0);
  await server.close();await server.close();
  assert.equal(next.closed,1);
  assert.equal(f.timers.size,0);
  assert.equal(f.events.filter(v=>v==='server closed').length,1);
});
test('empty connection and a failed decoder or event registration do not retain half-open clients',async()=>{
  const f=setup(),server=await f.start();
  f.empty();
  f.faults.read=true;assert.equal(f.client().closed,1);
  f.faults.read=false;assert.equal(f.client('register').closed,1);
  assert.equal(f.timers.size,0);
  await server.close();
});
test('one client refusing close cannot prevent releasing the remaining clients and the server',async()=>{
  const f=setup(),server=await f.start();
  const stale=f.client('close'),next=f.client();
  await server.close();
  assert.equal(stale.closed,1);assert.equal(next.closed,1);
  assert.equal(f.timers.size,0);
  assert.ok(f.events.includes('server closed'));
  assert.ok(f.events.includes('mcp.local.client.close'));
});

test('idle timer follows the last nonempty fragment and late messages cannot restart a closed client',async()=>{
  const f=setup(),server=await f.start();
  const row=f.client();
  const [first]=f.timers.keys();
  row.message({message:Uint8Array.of(65).buffer});
  assert.equal(f.timers.has(first),false);
  assert.equal(f.timers.size,1);
  const [newest]=f.timers.values();
  assert.equal(newest.ms,60000);
  newest.fn();
  row.message({message:Uint8Array.of(66).buffer});
  assert.equal(row.closed,1);
  const empty=f.client();
  empty.message({message:new ArrayBuffer(0)});
  assert.equal(empty.closed,1);
  assert.equal(f.timers.size,0);
  await server.close();
});

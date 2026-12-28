import test from 'node:test';
import assert from 'node:assert/strict';
import {exposure,localTools,toCallToolResult} from '../../entry/src/main/ets/core/eta/mcp/mcpToolPolicy';
import {projectToolSections} from '../../entry/src/main/ets/core/pang/tools/toolCapabilities';
import {chatToolNames} from '../../entry/src/main/ets/core/foundation/chatTools';
import {BROWSER_TOOLS} from '../../entry/src/main/ets/core/browser';
import {CALL,SEARCH} from '../../entry/src/main/ets/core/eta/mcp/mcpChatCatalog';
import {LocalMcp} from '../../entry/src/main/ets/core/pang/tools/localMcp';

test('everyLocalToolIsClassifiedOrExplicitlyExcluded',()=>{
  const device={reminders:true,images:true,memory:true,roles:true,workspace:true};
  const cards=projectToolSections(device,true).flatMap(s=>s.groups.flatMap(g=>g.entries.map(e=>e.name)));
  const names=[...cards,...chatToolNames(BROWSER_TOOLS),'browser_batch','browser_readable','browser_scroll',
    CALL,SEARCH,'read_file','subagent','skills_list','skills_read','skills_read_resource','skills_list_curated',
    'skills_inspect_github','skills_install_from_github'];
  for(const name of names)assert.equal(exposure(name),['time_now','system_status'].includes(name)?'read':'private',name);
  assert.equal(exposure('new_tool'),undefined);
  assert.deepEqual(localTools([]).map(t=>t.name),['device_status','time_now']);
  assert.deepEqual(localTools(['time_now','system_status']),[]);
});

test('toolResultMapsErrorsAndDataUrlImages',()=>{
  const text='{"ok":false,"code":"NO_OBSERVATION"}';
  const result=toCallToolResult(text,[{reference:'data:image/png;base64,AAAA',bytes:3},{reference:'/local/example.png',bytes:3}]);
  assert.equal(result.isError,true);
  assert.deepEqual(result.content,[{type:'text',text},{type:'image',mimeType:'image/png',data:'AAAA'},
    {type:'text',text:'[1 image(s) omitted]'}]);
  assert.equal(toCallToolResult('{"ok":true}').isError,false);
  assert.equal(toCallToolResult('ordinary text').isError,false);
  assert.equal(toCallToolResult('Unavailable',[],true).isError,true);
  assert.deepEqual(toCallToolResult('ok',[{reference:'data:text/plain;base64,AAAA',bytes:3},
    {reference:'data:image/png;base64,AAAA',bytes:1},{reference:'data:image/png;base64,AAAA',bytes:4*1024*1024+1}
  ]).content,[{type:'text',text:'ok'},{type:'text',text:'[3 image(s) omitted]'}]);
  const data='A'.repeat(4*Math.ceil((4*1024*1024-1)/3));
  const full=toCallToolResult('ok',[{reference:'data:image/png;base64,'+data,bytes:4*1024*1024-1},
    {reference:'data:image/png;base64,AAAA',bytes:3}]);
  assert.equal(full.content.length,3);
  assert.equal(full.content[1].type,'image');
  assert.deepEqual(full.content[2],{type:'text',text:'[1 image(s) omitted]'});
});

test('local discovery and calls observe updated tool switches without restarting the service',async()=>{
  let disabled:string[]=[],reads=0;
  let serve:((raw:string)=>Promise<string>)|undefined;
  const host=new LocalMcp({read:async()=>'',write:async()=>{}},
    {get:async()=>'fixture'.repeat(6),put:async()=>{},remove:async()=>{}},()=> 'synthetic',
    {bind:async(_,handle)=>{serve=handle;return {close:async()=>{}};}},
    async()=>{reads++;return '{"ok":false,"code":"UNAVAILABLE"}';},()=>123,()=>disabled);
  await host.configure(true,8790);
  try{
    const invoke=async(name?:string)=>{
      const method=name?'tools/call':'tools/list',version='2026-07-28';
      const data=JSON.stringify({jsonrpc:'2.0',id:1,method,params:{name,_meta:{'io.modelcontextprotocol/protocolVersion':version}}});
      const auth=JSON.parse(host.clientConfig()).mcpServers.pang.headers.Authorization;
      const packet=['POST /mcp HTTP/1.1','Host: 127.0.0.1:8790','Content-Type: application/json',
        'Authorization: '+auth,'Content-Length: '+Buffer.byteLength(data),'Mcp-Method: '+method,
        'Mcp-Protocol-Version: '+version,...(name?['Mcp-Name: '+name]:[]),'',data].join('\r\n');
      assert.ok(serve);return JSON.parse((await serve(packet)).split('\r\n\r\n')[1]);
    };
    assert.equal((await invoke()).result.tools.length,2);
    disabled=['system_status'];
    assert.deepEqual((await invoke()).result.tools.map((t:{name:string})=>t.name),['time_now']);
    assert.equal((await invoke('device_status')).error.code,-32602);
    assert.equal(reads,0);
    disabled=['time_now','system_status'];
    assert.deepEqual((await invoke()).result.tools,[]);
    disabled=[];
    const result=(await invoke('device_status')).result;
    assert.equal(result.isError,true);
    assert.equal(host.calls()[0].ok,false);
    assert.equal(reads,1);
  }finally{await host.foreground(false);}
});

import test from 'node:test';
import assert from 'node:assert/strict';
import {ToolSettingsStore,toolDefaults} from '../../../entry/src/main/ets/core/pang/tools/toolSettings';
import {WebTools} from '../../../entry/src/main/ets/core/webTools';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {productTools} from '../../../entry/src/main/ets/core/foundation/productTools';
import {chatToolNames} from '../../../entry/src/main/ets/core/foundation/chatTools';

test('custom search roundtrip applies path and key, disabled names never execute, failed storage retains old settings',async()=>{
  let raw='',failed=false,i=0;
  const keys=new Map<string,string>();
  const repo=()=>new ToolSettingsStore({read:async()=>raw,write:async v=>{if(failed)throw Error('disk');raw=v;}},
    {put:async(k,v)=>{keys.set(k,v);},get:async k=>keys.get(k)!,remove:async k=>{keys.delete(k);}},()=>String(++i));
  const r=repo(),s=r.snapshot();
  s.search={...s.search,backend:'custom',key:'example-credential',url:'https://example.test/search',path:'$.data.list',headers:'X-Test: synthetic-value'};
  s.disabled=['file_delete','web_fetch'];await r.save(s);
  assert.doesNotMatch(raw,/example-credential|synthetic-value/);
  failed=true;await assert.rejects(r.save(s),/disk/);assert.equal(keys.size,1);
  const restored=repo();await restored.load();assert.deepEqual(restored.snapshot(),s);
  const tools=productTools({cancel(){},get:async()=>'',post:async(url,h,body)=>{
    assert.equal(url,s.search.url);assert.equal(h.Authorization,'Bearer example-credential');assert.equal(h['X-Test'],'synthetic-value');
    assert.deepEqual(JSON.parse(body),{query:'a"b',count:5});
    return JSON.stringify({data:{list:[{title:'result',url:'https://example.test/a',snippet:'sunny'}]}});
  }},{foreground:()=>true,calendar:async()=>1,status:async()=>'',contact:async()=>'',location:async()=>''},
  {list:async()=>[],read:async()=>'',write:async()=>{},remove:async()=>assert.fail()},async()=>true,[],restored.snapshot());
  assert.ok(!chatToolNames(tools.definitions).includes('web_fetch'));
  assert.equal((await tools.device.execute('file_delete',{name:'x'},new RunControl())).ok,false);
  assert.match(JSON.stringify(await tools.device.execute('web_search',{query:'a"b'},new RunControl())),/sunny/);
});
test('GET fetch encodes URL as one parameter, DeepSeek uses separate credentials and endpoint',async()=>{
  const s=toolDefaults(),value='https://example.test/a?a=x&b=y';
  s.fetch={...s.fetch,backend:'custom',url:'https://fetch.example/read?url={{url}}',method:'GET',path:'page.body'};
  s.search.backend='deepseek';s.deepKey='synthetic-key';
  const tools=new WebTools({cancel(){},get:async(url,h)=>{
    assert.equal(url,'https://fetch.example/read?url='+encodeURIComponent(value));assert.equal(h.Authorization,undefined);
    return JSON.stringify({page:{body:'page result'}});
  },post:async(url,h,body)=>{
    assert.equal(url,'https://api.deepseek.com/v1/tools/search');assert.equal(h.Authorization,'Bearer synthetic-key');
    assert.equal(JSON.parse(body).count,3);return '{"results":[]}';
  }},s);
  assert.match(JSON.stringify(await tools.execute('web_fetch',{url:value},new RunControl())),/page result/);
  assert.ok((await tools.execute('web_search',{query:'weather',max_results:3},new RunControl())).ok);
});
test('unreadable credentials isolate both web tools without changing disabled tools or overwriting the recoverable configuration',async()=>{
  let raw='',readable=true,key='',seq=0;
  const repo=()=>new ToolSettingsStore({read:async()=>raw,write:async v=>{raw=v;}},
    {put:async(_alias,value)=>{key=value;},get:async()=>{if(!readable)throw Error('Unavailable');return key;},remove:async()=>{}},()=>String(++seq));
  const settings=toolDefaults();settings.disabled=['file_delete'];settings.deepKey='fixture-only';
  await repo().save(settings);const original=raw;readable=false;
  const next=repo();await next.load();assert.equal(next.credentialsLost,true);
  assert.deepEqual(next.runtime().disabled,['file_delete','web_search','web_fetch']);
  assert.equal(raw,original);assert.equal(next.snapshot().deepKey,'');
  readable=true;await next.load();assert.equal(next.credentialsLost,false);assert.deepEqual(next.runtime(),settings);
});

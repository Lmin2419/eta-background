import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { emptyMcpServer,mcpToEntity } from '../../../entry/src/main/ets/core/eta/mcp/mcpTypes';

const original=JSON.stringify([mcpToEntity({...emptyMcpServer('示例','https://catalog.invalid/',0),id:'demo'})]);
function fixture(raw=original){
  const storage={
    raw,writes:0,unreadable:false,unwritable:false,failAfterWrite:false,
    async read(){if(this.unreadable)throw Error('READ_FAILED');return this.raw;},
    async write(value:string){
      this.writes++;
      if(this.unwritable)throw Error('WRITE_FAILED');
      this.raw=value;
      this.unreadable=this.failAfterWrite;
    }
  };
  const create=()=>previewController(false,undefined,{mcpStorage:storage}).mcp!;
  return {storage,ui:create(),create};
}

test('首次空目录可以新增，损坏或拒绝读取时显示单独的重试状态',async()=>{
  const {storage,ui}=fixture('');
  await ui.open();
  assert.deepEqual(ui.snapshot().servers,[]);
  assert.equal(ui.snapshot().readFailed,false);
  ui.show('add');
  assert.equal(ui.snapshot().modal,'add');
  ui.dismiss();
  for(const raw of ['{', '{}','[{}]']){
    storage.raw=raw;
    await ui.open();
    assert.equal(ui.snapshot().readFailed,true);
    assert.equal(ui.snapshot().notice,'');
    ui.show('add');
    assert.equal(ui.snapshot().modal,'');
    assert.equal(storage.writes,0);
    assert.equal(storage.raw,raw);
  }
  storage.raw=original;
  storage.unreadable=true;
  await ui.open();
  assert.equal(ui.snapshot().readFailed,true);
  storage.unreadable=false;
  await ui.open();
  assert.equal(ui.snapshot().readFailed,false);
  assert.equal(ui.snapshot().servers[0].name,'示例');
  assert.equal(storage.writes,0);
});

test('重开详情若服务列表不可读，不显示旧项也不能写回，重试仍返回同一项',async()=>{
  const {storage,ui}=fixture();
  await ui.open('demo');
  assert.equal(ui.selected()?.enabled,true);
  storage.unreadable=true;
  await ui.open('demo');
  assert.equal(ui.snapshot().readFailed,true);
  assert.equal(ui.snapshot().selectedId,'demo');
  assert.equal(ui.selected(),null);
  assert.deepEqual(ui.snapshot().servers,[]);
  await ui.setEnabled(false);
  assert.equal(storage.writes,0);
  storage.unreadable=false;
  await ui.open(ui.snapshot().selectedId);
  assert.equal(ui.selected()?.name,'示例');
  assert.equal(ui.selected()?.enabled,true);
  assert.equal(storage.writes,0);
});

test('只改本地开关，区分写入失败与写入成功后重读失败，重试不重复写入',async()=>{
  const {storage,ui,create}=fixture();
  await ui.open('demo');
  storage.unwritable=true;
  await ui.setEnabled(false);
  assert.equal(ui.snapshot().notice,'save_failed');
  assert.equal(ui.selected()?.enabled,true);
  assert.equal(storage.raw,original);
  storage.unwritable=false;
  storage.failAfterWrite=true;
  await ui.setEnabled(false);
  assert.equal(ui.snapshot().readFailed,true);
  assert.equal(ui.snapshot().notice,'');
  assert.equal(ui.selected(),null);
  assert.equal(JSON.parse(storage.raw)[0].enabled,false);
  storage.unreadable=false;
  await ui.open('demo');
  assert.equal(ui.selected()?.enabled,false);
  const reopened=create();
  await reopened.open('demo');
  assert.equal(reopened.selected()?.enabled,false);
  assert.equal(storage.writes,2);
});

test('本地设置仅重读文件，拒绝、损坏和空记录均不会修改原文件或启动服务',async()=>{
  const storage={
    raw:'',writes:0,failed:true,
    async read(){if(this.failed)throw Error('READ_FAILED');return this.raw;},
    async write(value:string){this.writes++;this.raw=value;}
  };
  const host=previewController(false,undefined,{hostStorage:storage}).ports.localMcp!;
  await assert.rejects(host.load(),/READ_FAILED/);
  assert.equal(host.settingsUnavailable,true);
  await assert.rejects(host.setBasic(false),/LOCAL_SETTINGS_UNAVAILABLE/);
  assert.equal(storage.writes,0);
  storage.failed=false;
  for(const bad of [null,{time:0},{time:2,ok:true,name:2}]){
    storage.raw=JSON.stringify({enabled:false,port:8790,calls:[bad]});
    await assert.rejects(host.retrySettingsRead(),/INVALID_HOST/);
    assert.equal(host.settingsUnavailable,true);
    assert.equal(host.active(),false);
    assert.equal(storage.writes,0);
  }
  storage.raw='';
  await host.retrySettingsRead();
  assert.equal(host.settingsUnavailable,false);
  assert.deepEqual(host.calls(),[]);
  assert.equal(host.active(),false);
  assert.equal(storage.writes,0);
});

test('本地调用记录重开只展示最近 24 小时，空白不填虚构记录',async()=>{
  const now=Date.now();
  const raw=JSON.stringify({enabled:false,port:8790,basic:false,calls:[
    {time:now-1000,name:'示例',ok:false,code:'ERROR',duration:23},
    {time:now-86500000,name:'旧记录',ok:true}
  ]});
  const host=previewController(false,undefined,{hostStorage:{read:async()=>raw,write:async()=>{throw Error('UNEXPECTED_WRITE');}}}).ports.localMcp!;
  await host.load();
  assert.equal(host.active(),false);
  assert.equal(host.basicEnabled(),false);
  assert.deepEqual(host.calls().map(item=>[item.name,item.ok,item.duration]),[['示例',false,23]]);
});

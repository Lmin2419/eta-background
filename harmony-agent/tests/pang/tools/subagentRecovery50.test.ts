import test from 'node:test';
import assert from 'node:assert/strict';
import { Subagents,childDefaults,emptyChildDocument } from '../../../entry/src/main/ets/core/pang/tools/subagents';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

const stored=JSON.stringify({
  settings:{...childDefaults(),enabled:true,maxConcurrent:5,maxSteps:37},
  sessions:[{chat:'old',name:'writer',readonly:true,history:[{role:'user',content:'Keep this draft.'}]}]
});
function fixture(raw=stored){
  const store={
    raw,writes:0,readFailure:false,writeFailure:false,
    async read(){if(this.readFailure)throw Error('READ_FAILED');return this.raw;},
    async write(value:string){this.writes++;if(this.writeFailure)throw Error('WRITE_FAILED');this.raw=value;}
  };
  return {store,children:new Subagents(store)};
}

test('首次空文件不触发写入，保存后新对象可读回，实际清空后不再使用旧选择',async()=>{
  const {store,children}=fixture('');
  await children.load();
  assert.deepEqual(children.snapshot(),childDefaults());
  await children.forget('empty');
  assert.equal(store.writes,0);
  await children.save({...childDefaults(),enabled:true});
  const reopened=new Subagents(store);
  await reopened.load();
  assert.equal(reopened.snapshot().enabled,true);
  store.raw='';
  await reopened.load();
  assert.deepEqual(reopened.snapshot(),childDefaults());
});

test('读取被拒后阻止保存、备份和会话清理，重试恢复旧对话与非预设值',async()=>{
  const {store,children}=fixture();
  store.readFailure=true;
  await assert.rejects(children.load(),/READ_FAILED/);
  assert.equal(children.unavailable,true);
  assert.throws(()=>children.snapshot(),/SUBAGENTS_UNAVAILABLE/);
  await assert.rejects(children.save(childDefaults()),/SUBAGENTS_UNAVAILABLE/);
  await assert.rejects(children.forget('old'),/SUBAGENTS_UNAVAILABLE/);
  await assert.rejects(children.ensureReadable());
  assert.equal(store.writes,0);
  assert.equal(store.raw,stored);
  store.readFailure=false;
  await children.ensureReadable();
  assert.equal(children.unavailable,false);
  assert.equal(children.snapshot().maxConcurrent,5);
  assert.equal(children.snapshot().maxSteps,37);
  await children.save({...children.snapshot(),enabled:false});
  const reopened=new Subagents(store);
  await reopened.load();
  assert.equal(reopened.snapshot().enabled,false);
  assert.deepEqual(JSON.parse(store.raw).sessions,JSON.parse(stored).sessions);
});

test('重读损坏或缺项不回写旧状态，排队等待的保存也不能覆盖受损文件',async()=>{
  for(const corrupt of ['{', 'null', ' ',JSON.stringify({...emptyChildDocument(),sessions:[{chat:'old',readonly:true,history:[]}]})]){
    const {store,children}=fixture();
    await children.load();
    store.raw=corrupt;
    const read=children.load();
    const save=children.save(childDefaults());
    await assert.rejects(read);
    await assert.rejects(save,/SUBAGENTS_UNAVAILABLE/);
    assert.throws(()=>children.snapshot(),/SUBAGENTS_UNAVAILABLE/);
    assert.equal(store.raw,corrupt);
    assert.equal(store.writes,0);
    store.raw=stored;
    await children.load();
    assert.equal(children.snapshot().enabled,true);
  }
});

test('写失败回滚原选择，随后保存只更新设置，删除只移除目标会话',async()=>{
  const {store,children}=fixture();
  await children.load();
  store.writeFailure=true;
  await assert.rejects(children.save(childDefaults()),/WRITE_FAILED/);
  assert.equal(children.snapshot().enabled,true);
  assert.equal(store.raw,stored);
  store.writeFailure=false;
  await children.save(childDefaults());
  assert.deepEqual(JSON.parse(store.raw).sessions,JSON.parse(stored).sessions);
  await children.forget('another');
  assert.equal(store.writes,2);
  await children.forget('old');
  assert.deepEqual(JSON.parse(store.raw),emptyChildDocument());
});

test('用户确认恢复后才解除损坏保护，历史会话清空且启用开关保持关闭',async()=>{
  const {store,children}=fixture('{');
  await assert.rejects(children.load());
  const restored={...childDefaults(),enabled:true,maxSteps:37};
  store.raw=JSON.stringify({settings:{...restored,enabled:false},sessions:[]});
  children.acceptRestore(restored);
  assert.equal(children.unavailable,false);
  assert.deepEqual(children.snapshot(),{...restored,enabled:false});
  await children.save({...children.snapshot(),maxConcurrent:3});
  assert.deepEqual(JSON.parse(store.raw).sessions,[]);
});

test('两个会话删除入口先检查分身数据，读失败主会话仍在，重读后能继续',async()=>{
  for(const pane of [false,true]){
    const {store,children}=fixture();
    const app=previewController(false,undefined,{subagents:children});
    await app.initialize();
    const id=app.ports.chats.selectedId;
    assert.ok(app.ports.chats.get(id));
    store.readFailure=true;
    await assert.rejects(children.load());
    if(pane){
      app.requestPaneMutation(id,'delete');
      await app.confirmPaneMutation();
      assert.equal(app.snapshot().paneMutation?.id,id);
    }else await app.removeConversation(id);
    assert.ok(app.ports.chats.get(id));
    assert.equal(app.snapshot().error,'SUBAGENTS_UNAVAILABLE');
    assert.equal(store.writes,0);
    store.readFailure=false;
    if(pane)await app.confirmPaneMutation();
    else await app.removeConversation(id);
    assert.ok(!app.ports.chats.get(id));
    assert.ok(app.ports.chats.selectedId);
    assert.equal(store.raw,stored);
  }
});

test('分身页逐次保存高强度、并发 6 与 32 步，写入失败不改变已保存的值',async()=>{
  const {store,children}=fixture('');
  await children.load();
  await children.save({...childDefaults(),enabled:true});
  await children.save({...children.snapshot(),effort:'high'});
  assert.equal(children.snapshot().maxConcurrent,4);
  const draft=children.snapshot();
  draft.maxConcurrent=6;
  assert.equal(children.snapshot().maxConcurrent,4);
  await children.save(draft);
  assert.equal(children.snapshot().maxConcurrent,6);
  assert.equal(JSON.parse(store.raw).settings.maxConcurrent,6);
  const prior=store.raw;
  store.writeFailure=true;
  await assert.rejects(children.save({...children.snapshot(),maxSteps:32}));
  assert.equal(store.raw,prior);
  assert.equal(children.snapshot().maxSteps,24);
  store.writeFailure=false;
  await children.save({...children.snapshot(),maxSteps:32});
  const next=new Subagents(store);
  await next.load();
  assert.deepEqual(next.snapshot(),{...childDefaults(),enabled:true,effort:'high',maxConcurrent:6,maxSteps:32});
});

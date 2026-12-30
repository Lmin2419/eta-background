import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationRunProjection } from '../../../entry/src/main/ets/core/eta/foundationRunProjection';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { chatToolSteps } from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import { browserAction } from '../../../entry/src/main/ets/core/pang/chat/agentToolActivity';
import { toWorkSteps, workSummary } from '../../../entry/src/main/ets/core/eta/agentWorkSteps';

test('preview chat shows the running tool then its result and final answer under stable step identity',async()=>{
  const controller=previewController();
  await controller.initialize();
  const state=controller.snapshot(), id=state.chat.id;
  const seen=new Map<string,string>();
  const off=controller.subscribe(()=>{
    for(const m of controller.snapshot().chat.messages)if(m.kind==='tool')seen.set(m.status,m.id);
  });
  try{
    controller.runtime.start(id,'search-fixture-45',state.selectedProviderId,'示例模型');
    await controller.runtime.idle();
    const messages=controller.snapshot().chat.messages;
    assert.deepEqual(messages.map(m=>m.kind),['user','tool','assistant']);
    assert.deepEqual([...seen.keys()],['Running','Success']);
    assert.equal(seen.get('Running'),seen.get('Success'));
    const m=messages.find(m=>m.kind==='tool')!;
    assert.equal(m.argumentsSummary,'Fixture weather');
    assert.equal(m.resultSummary,'Fixture forecast: sunny');
    assert.match(controller.snapshot().chat.rows[0].reply,/这是预览数据/);
  }finally{off();await controller.flush();}
});

test('failed and interrupted steps survive reload without replaying or exposing remote tool IDs',async()=>{
  let raw='',serial=0;
  const storage={read:async()=>raw,write:async(value:string)=>{raw=value;}};
  const load=async()=>{
    const repo=new ConversationRepository(storage,()=>String(++serial));
    await repo.load();
    return repo;
  };
  const repo=await load(), id=await repo.create();
  const turn=await repo.begin(id,'weather','model','preview','chat');
  const projection=new FoundationRunProjection(turn.turnId,()=>0,()=>{});
  const search={kind:'tool',text:'',stepId:'step_0_0',toolName:'web_search',detail:'weather\ntoday'};
  const events=[search,{...search,kind:'error',detail:'offline'}, {...search,stepId:'step_0_1',toolName:'mcp_fixture',detail:'remote'}];
  for(const event of events){
    await repo.step(id,turn.turnId,event);
    projection.step(event,event.detail);
  }
  assert.deepEqual(workSummary(projection.messages()),{thinkingCount:0,toolCount:2,failedCount:1});
  projection.finish();
  projection.step({...search,kind:'result'},'late');
  const restored=chatToolSteps((await load()).get(id)).get(turn.turnId)!;
  assert.deepEqual(restored,projection.messages());
  assert.deepEqual(restored.map(m=>m.status),['Failed','Unknown']);
  assert.equal(restored[0].argumentsSummary,search.detail);
  assert.equal(restored[0].resultSummary,'offline');
  assert.doesNotMatch(raw,/mcp_fixture/);
});

test('consecutive browser actions keep separate expandable rows and statuses after restarting chat',async()=>{
  let raw='',serial=0;
  const storage={read:async()=>raw,write:async(value:string)=>{raw=value;}};
  async function load(){
    const repo=new ConversationRepository(storage,()=>String(++serial));await repo.load();return repo;
  }
  const tools=['browser_open','browser_read','browser_snapshot','browser_input','browser_click','browser_scroll','browser_readable','browser_batch'];
  const repo=await load(),id=await repo.create();
  const turn=await repo.begin(id,'browser','model','preview','chat');
  let index=0;
  for(const toolName of tools){
    for(const status of ['result','error']){
      const event={kind:'tool',text:'',stepId:'step_0_'+index++,toolName,detail:'selected page'};
      await repo.step(id,turn.turnId,event);
      await repo.step(id,turn.turnId,{...event,kind:status,detail:status==='result'?'success':'cancelled'});
    }
  }
  const cards=chatToolSteps(repo.get(id)).get(turn.turnId)!;
  const before=toWorkSteps(cards);
  assert.equal(before.length,tools.length*2);
  assert.ok(before.every(row=>row.kind==='single'));
  assert.equal(new Set(before.map(row=>row.key)).size,before.length);
  for(const name of tools)assert.equal(browserAction(name),true);
  assert.equal(browserAction('browser_unknown'),false);
  const restarted=(await load()).get(id);
  const restored=chatToolSteps(restarted).get(turn.turnId)!;
  assert.deepEqual(restored.map(item=>item.status),tools.flatMap(()=>['Success','Failed']));
  assert.deepEqual(toWorkSteps(restored),before);
});

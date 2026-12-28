import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
import { previewController,previewReplyChunks } from '../../../entry/src/main/ets/core/foundation/previewFixture';

test('A11 manual stop and damaged summary keep every original turn, then success and history reopen preserve the draft',async()=>{
  const c=previewController();await c.initialize();
  const id=c.snapshot().chat.id;
  const send=async(prompt:string)=>{
    c.draft(prompt);await c.send();await c.runtime.idle();
    const view=c.snapshot().chat;
    assert.equal(view.canCompact,true);
    assert.equal(view.compactionProblem,undefined);
    assert.equal(view.rows[view.rows.length-1].resultStatus,'completed');
    assert.ok(view.rows[view.rows.length-1].reply.startsWith('History '+prompt+'.'));
  };
  for(const kind of ['stop','error','save']){
    await send('compact-'+kind+'-48');
    const before=c.snapshot().chat.rows.map(r=>[r.id,r.reply]);
    c.draft('draft48');
    const run=c.compactContext(id);
    if(kind==='stop'){
      await new Promise(resolve=>setTimeout(resolve,40));
      assert.equal(c.snapshot().chat.compaction,'manual');
      c.cancelCompaction(id);
    }
    await run;
    const result=c.snapshot().chat;
    assert.deepEqual(result.rows.map(r=>[r.id,r.reply]),before);
    assert.equal(result.input,'draft48');
    assert.equal(c.snapshot().error,'');
    if(kind!=='save'){
      assert.equal(result.compactionProblem,kind==='stop'?'stopped':'failed');
      assert.equal(result.compaction,'');
      assert.equal(c.ports.chats.get(id)?.modelCheckpoint,undefined);
      c.dismissCompactionProblem('other');
      assert.ok(c.snapshot().chat.compactionProblem);
      c.dismissCompactionProblem(id);
      assert.equal(c.snapshot().chat.compactionProblem,undefined);
    }
  }
  const rows=c.snapshot().chat.rows.map(r=>r.reply);
  assert.equal(rows.length,3);
  assert.equal(c.snapshot().chat.compaction,'saved');
  assert.equal(c.snapshot().chat.canCompact,false);
  await c.flush();await c.newConversation();
  assert.equal(c.snapshot().chat.compaction,'');
  await c.selectConversation(id);
  assert.equal(c.snapshot().chat.compaction,'saved');
  assert.equal(c.compactionSummary(id),'预览摘要');
  assert.deepEqual(c.snapshot().chat.rows.map(r=>r.reply),rows);
  assert.equal(c.snapshot().chat.input,'draft48');
  await send('compact-error-48');
  await c.compactContext(id);
  assert.equal(c.snapshot().chat.compactionProblem,'failed');
  assert.equal(c.snapshot().chat.compaction,'saved');
  assert.equal(c.compactionSummary(id),'预览摘要');
  await c.flush();
});

test('A11 the offline native model matches only the last synthetic answer of a summary request',()=>{
  const root=fileURLToPath(new URL('../../../scripts/pang-ci/native/',import.meta.url));
  const data=JSON.parse(execFileSync('python3',['-B','-c',`
import model_server as m,json
def request(rows):
    return {'messages':[{'role':'system','content':'你负责为随身助手生成继续任务所需的上下文摘要'},
        {'role':'user','content':'待整理的历史：\\n'+''.join(json.dumps(r)+'\\n' for r in rows)}]}
def row(kind):
    return {'role':'assistant','content':m.chunks('compact-'+kind+'-48')[0]}
out=[]
for k in ('stop','error','save'):
    b=request([row('stop'),row(k)])
    out.append([row(k)['content'],m.compaction_fixture(b)])
    assert not m.compaction_fixture({**b,'tools':[{}]})
    assert not m.compaction_fixture(request([{**row(k),'role':'user'}]))
    assert not m.compaction_fixture(request([{**row(k),'content':row(k)['content']+'extra'}]))
print(json.dumps(out))`],{cwd:root,encoding:'utf8'})) as string[][];
  for(const [i,kind] of ['stop','error','save'].entries()){
    const prompt='compact-'+kind+'-48';
    const body=JSON.stringify({messages:[{role:'user',content:prompt}]});
    assert.deepEqual(data[i],[previewReplyChunks(body)[0],kind==='save'?'':kind]);
  }
});

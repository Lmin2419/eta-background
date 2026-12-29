// Ported from PlanTool.kt and TurnProcessFold.kt. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {ConversationRepository,parseConversationDocument} from '../../../entry/src/main/ets/core/conversations';
import {ConversationRun} from '../../../entry/src/main/ets/core/conversationRun';
import {planTools,planSummary,fromPlanSummary,planDone,planProgress,planForWork} from '../../../entry/src/main/ets/core/pang/chat/planTool';
import {toWorkSteps} from '../../../entry/src/main/ets/core/eta/agentWorkSteps';
import {appendBackupMessages} from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import {toolActivityMessage} from '../../../entry/src/main/ets/core/eta/model/conversation';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';

test('plan handles the Android statuses and eight-step schema including skipped, unstarted and invalid input',async()=>{
  const {device}=planTools(),control=new RunControl(),args={steps:['Wait',{text:' Prepare\n  notes ',status:'DOING'},
    {text:'optional',status:'skipped'},{text:' ',status:'todo'}, {text:'start',status:'done'}]};
  assert.equal(planSummary(args),'○Wait\n▸Prepare notes\n–optional\n✓start');
  assert.deepEqual(await device.execute('update_plan',args,control),{ok:true,data:{total:4,current:2,done:2}});
  assert.equal((await device.execute('update_plan',{steps:[]},control)).code,'INVALID_ARGUMENT');
  assert.equal(planDone(fromPlanSummary(planSummary(args))),2);
  assert.equal(fromPlanSummary(planSummary({steps:Array(12).fill('a'.repeat(30))})).length,8);
  assert.equal(planSummary({steps:['a'.repeat(23)+'🪴']}),'○'+'a'.repeat(23));
  const summary=(detail:string)=>({id:'p',tool:'update_plan',status:'completed' as const,startedAt:1,detail,argsLength:detail.length});
  assert.deepEqual(planProgress([summary(planSummary(args))]),{current:2,total:4,text:'Prepare notes'});
  assert.deepEqual(planProgress([summary('✓one\n○two')]),{current:2,total:2,text:'two'});
  assert.equal(planProgress([summary('▸one'),summary('✓one')]),undefined);
  assert.equal(planProgress([summary('▸one'),summary('raw response')]),undefined);
  assert.equal(planProgress([summary('▸one'),summary('–one')]),undefined);
  assert.equal(planProgress([summary('▸one'),summary('–one\ninterrupted')]),undefined);
  const work=toWorkSteps(['○one','✓one'].map((args,i)=>toolActivityMessage('m'+i,'update_plan','Success',args)));
  assert.deepEqual(planForWork(work[0]),[{text:'one',status:'done'}]);
  control.stop();await assert.rejects(device.execute('update_plan',args,control));
});
test('ordinary home request writes a plan summary, projects it into the timeline and reopens with matching progress',async()=>{
  const c=previewController();await c.initialize();
  c.draft('plan-fixture-49');await c.send();await c.runtime.idle();await c.flush();
  const view=c.snapshot().chat;
  const tool=view.messages.find(m=>m.kind==='tool');
  assert.equal(tool?.toolName,'update_plan');
  assert.equal(tool?.argumentsSummary,'✓Map\n▸Draft\n–Record\n○Review');
  const document=parseConversationDocument(JSON.stringify(c.ports.chats.snapshot()));
  const stored=document.conversations.find(row=>row.id===view.id)!;
  assert.deepEqual(planProgress(stored.turns[0].steps),{current:2,total:4,text:'Draft'});
  assert.equal(chatToolSteps(stored).get(stored.turns[0].id)?.[0].argumentsSummary,tool.argumentsSummary);
});
test('Android restore carries measured reasoning time and recorded plans, never treats free-form tool results as plans',()=>{
  const rows=appendBackupMessages([{type:'user',id:'request',content:'question'},{type:'thinking',content:'a',elapsedSeconds:60},
    {type:'thinking',content:'b',elapsedSeconds:5},{type:'tool',id:'plan',toolName:'update_plan',argumentsSummary:'▸Write',resultSummary:'OK'},
    {type:'assistant',id:'answer',content:'reply'}],40);
  assert.equal(rows[0].reasoningSeconds,65);
  assert.equal(planProgress(rows[0].steps)?.text,'Write');
  const invalid=appendBackupMessages([{type:'user',id:'request',content:'question'},
    {type:'tool',id:'plan',toolName:'update_plan',resultSummary:'▸Write'}],40);
  assert.equal(planProgress(invalid[0].steps),undefined);
});
test('time includes only reasoning intervals, excludes tool latency and remains available after reloading',async()=>{
  let raw='',next=0,now=0;
  const storage={async read(){return raw;},async write(value:string){raw=value;}};
  const repo=new ConversationRepository(storage,()=>String(++next),()=>now);await repo.load();
  const id=await repo.create('p','chat');
  const run=new ConversationRun(repo,{conversationId:id,text:'start',modelLabel:'m',profileId:'p',mode:'chat',secrets:[]},
    (_context,journal)=>({stop(){},async run(){
      run.capture('first',true);now=61000;
      await journal({kind:'tool',stepId:'step1',toolName:'update_plan',detail:'▸First',text:''});
      now+=50000;await journal({kind:'result',stepId:'step1',toolName:'update_plan',detail:'ok',text:''});
      run.capture('first second',true);now+=2000;run.capture('reply');now+=20000;return 'reply';
    }}),()=>now);
  await run.run();const saved=parseConversationDocument(raw).conversations.find(row=>row.id===id)!;
  assert.equal(saved.turns[0].reasoningSeconds,63);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {completedLocalChatRecords,localChatElapsedLabel,resolveCompletedChatSelection,LocalChatRecordMetadata} from '../../../entry/src/main/ets/core/pang/tasks/completedChatRecords';
class Storage{raw='';async read(){return this.raw;}async write(value:string){this.raw=value;}}
const meta=(runId:string,end:number|null,status='completed',mode='chat'):LocalChatRecordMetadata=>({runId,conversationId:'own-local-c',title:'Fixed own title',status,mode,startedAt:1000,endedAt:end});

test('real local persisted synthetic turns project actual terminal status and timing; reload interrupted is explicitly unknown',async()=>{
  const storage=new Storage();let time=1000,seq=0;const id=()=>`synthetic-${++seq}`;
  const repo=new ConversationRepository(storage,id,()=>time);await repo.load();const c=await repo.create('fixture-profile','chat');await repo.rename(c,'Fixed own title');
  const first=await repo.begin(c,'private fixture question','fixed-model','fixture-profile','chat','first');time=4095;await repo.finish(c,first.turnId,'completed','private fixture response');
  const second=await repo.begin(c,'second fixture question','fixed-model','fixture-profile','chat','second');time=5000;await repo.finish(c,second.turnId,'failed','','opaque error');
  const third=await repo.begin(c,'third fixture question','fixed-model','fixture-profile','chat','third');time=90000;
  const reopened=new ConversationRepository(storage,id,()=>time);assert.equal(await reopened.load(),1);
  // Only test-owned synthetic data is read here: the production adapter must supply narrow headers.
  const saved=reopened.get(c)!;assert.equal(saved.turns.at(-1)?.id,third.turnId);assert.equal(saved.turns.at(-1)?.endedAt,90000);
  const narrow=saved.turns.map(t=>({conversationId:c,runId:t.id,title:saved.title,mode:t.mode,status:t.status,startedAt:t.startedAt,endedAt:t.endedAt??null}));
  const rows=completedLocalChatRecords(narrow)!;
  assert.deepEqual(rows.map(r=>[r.runId,r.status,r.completedAt,r.durationMs]),[['second','failed',5000,905],['first','completed',4095,3095],['third','interrupted',null,null]]);
  assert.ok(rows.every(r=>r.title==='Fixed own title'));assert.doesNotMatch(JSON.stringify(rows),/fixture question|fixture response|opaque error/);
  assert.equal(localChatElapsedLabel(rows[1].durationMs),'0:03');assert.equal(localChatElapsedLabel(rows[2].durationMs),null);
  assert.equal(resolveCompletedChatSelection(rows[0],rows,false),c);assert.equal(resolveCompletedChatSelection(rows[0],rows,true),null);
  assert.equal(resolveCompletedChatSelection(rows[0],rows.slice(1),false),null);assert.equal(resolveCompletedChatSelection(rows[0],null,false),null);
  assert.equal(resolveCompletedChatSelection(rows[0],[{...rows[0],status:'completed'}],false),null);
});

test('bounded latest twenty, no device/running rows, invalid/missing wall time stays unknown',()=>{
  const input=Array.from({length:25},(_,i)=>meta('row-'+i,1000+i));input.push(meta('device',99999,'completed','device'),meta('running',99999,'running'));
  const rows=completedLocalChatRecords(input)!;assert.equal(rows.length,20);assert.equal(rows[0].runId,'row-24');assert.equal(rows.at(-1)?.runId,'row-5');
  const unknown=completedLocalChatRecords([meta('old',null),meta('clock-back',500),meta('bad',NaN),meta('stopped',2000,'stopped')])!;
  assert.deepEqual(unknown.map(r=>[r.runId,r.completedAt,r.durationMs]),[['stopped',2000,1000],['clock-back',500,null],['old',null,null],['bad',null,null]]);
  assert.equal(completedLocalChatRecords(null),null);assert.deepEqual(completedLocalChatRecords([]),[]);assert.equal(completedLocalChatRecords([meta('dup',1000),meta('dup',2000)]),null);
  assert.equal(completedLocalChatRecords([meta('unknown',1000,'other')]),null);
});

test('Android string manifest matches dedicated three-language resources with no duplicate key',()=>{
  const root=new URL('../../../entry/src/main/resources/',import.meta.url),manifest=JSON.parse(readFileSync(new URL('RESOURCE_REFERENCES.source',import.meta.url),'utf8')) as {keys:string[];sources:{locale:string;values:string[]}[]};
  for(const s of manifest.sources){const rows=JSON.parse(readFileSync(new URL(s.locale+'/element/pang41_tasks_string.json',root),'utf8')).string as {name:string;value:string}[];
    assert.deepEqual(rows,manifest.keys.map((name,i)=>({name,value:s.values[i]})));}
});

test('renaming one conversation beyond 80 characters leaves both completed tasks selectable after reopening',async()=>{
  const storage=new Storage();let i=0;
  const ids=()=> 'own-'+(++i);
  const repository=new ConversationRepository(storage,ids);
  await repository.load();
  const title='会议纪要📝'.repeat(32);
  for(const name of ['other',title]){
    const chat=await repository.create('profile');
    const turn=await repository.begin(chat,'private question','model','profile','chat',ids());
    await repository.finish(chat,turn.turnId,'completed','private answer');
    await repository.rename(chat,name);
  }
  const reopened=new ConversationRepository(storage,ids);
  await reopened.load();
  const rows=completedLocalChatRecords(reopened.completedLocalChatMetadata());
  assert.ok(rows);
  assert.equal(rows.length,2);
  for(const name of ['other',title]){
    const row=rows.find(item=>item.title===name);
    assert.ok(row);
    const id=resolveCompletedChatSelection(row,rows,false);
    assert.ok(id);
    assert.equal(reopened.get(id)?.title,name);
  }
  assert.doesNotMatch(JSON.stringify(rows),/private question|private answer/);
});

test('a large history projects exactly the latest twenty and still rejects duplicate identities',()=>{
  const all=Array.from({length:10_001},(_,i)=>meta('run-'+i,2000+i));
  const rows=completedLocalChatRecords(all);
  assert.ok(rows);
  assert.equal(rows.length,20);
  assert.equal(rows[0].runId,'run-10000');
  assert.equal(rows[19].runId,'run-9981');
  assert.equal(completedLocalChatRecords([...all,all[0]]),null);
});

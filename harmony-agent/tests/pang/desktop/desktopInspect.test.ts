// Android DesktopDesk.kt and DesktopDeskSheets.kt @ bc97071, synthetic frames only.
import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {emptyUsage,usageProjection,readLedger,workspacePath} from '../../../entry/src/main/ets/core/pang/desktop/desktopInspect';

test('only relative workspace paths are passed to the bridge, text offsets count lines',async t=>{
  for(const path of ['../sample','/outside','a//b','a\\b','x/./z','a/\u0000b','C:/file'])assert.equal(workspacePath(path),false);
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.reply=r=>r.op==='workspace.list'?{entries:[{name:'demo',type:'file'},{name:'..',type:'directory'}]}:
    r.op==='workspace.search'?{matches:[{path:'dir/photo.png',type:'file'}]}:
    r.op==='workspace.bytes'?{data:'YWJj'}:r.op==='workspace.read'?{text:'一\n二',offset:1,lines:2}:undefined;
  const client=await peer.open(['browse']);
  assert.deepEqual((await client.files('dir'))?.items.map(f=>f.path),['dir/demo']);
  assert.equal(await client.previewFile('../file'),null);
  assert.equal(peer.all('workspace.read').length,0);
  const first=await client.previewFile('dir/demo');assert.equal(first?.next,3);
  await client.previewFile('dir/demo',first?.next);assert.equal(peer.all('workspace.read')[1].offset,3);
  const photo=(await client.files('dir',' photo '))!.items[0];
  assert.equal(peer.all('workspace.search')[0].query,'photo');
  assert.equal((await client.previewFile(photo.path))?.image,'data:image/png;base64,YWJj');
  assert.equal((await client.previewFile('doc.PDF'))?.pdf,'YWJj');
  const pending=client.previewFile('dir/demo');client.select('');
  assert.equal(await pending,null);
});
test('context pressure projection preserves missing fields, ledger time uses step averages',()=>{
  const state=usageProjection(emptyUsage(),{pressure:{contextWindow:8192,pressureTokens:100},
    breakdown:{system:25,tools:10,messages:65},stats:{toolMs:10,llmMs:50},usage:{outputTokens:123}});
  const next=usageProjection(state,{pressure:{pressureTokens:125}});
  assert.equal(next.window,8192);assert.equal(next.used,125);assert.equal(next.totalMs,60);
  assert.equal(next.output,123);assert.equal(next.tools,10);
  const ledger=readLedger({hasMore:true,nextBefore:7,turns:[
    {seq:10,turn:2,startedAt:10,endedAt:null},
    {seq:9,turn:1,startedAt:1,endedAt:501,ttftMs:123,ttftSteps:3,decodeMs:400,decodeTokens:40,inputTokens:90,cacheReadTokens:45}
  ]});
  assert.equal(ledger.next,7);assert.equal(ledger.items[0].wall,-1);assert.equal(ledger.items[1].wall,500);
  assert.equal(ledger.items[1].first,41);assert.equal(ledger.items[1].speed,100);assert.equal(ledger.items[1].hit,50);
});

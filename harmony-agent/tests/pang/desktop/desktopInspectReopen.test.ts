import assert from 'node:assert/strict';
import test from 'node:test';
import {linkedDesktopPreview} from '../../../entry/src/main/ets/core/pang/desktop/linkedPreview';
import {DeskPeer} from './deskPeer';

test('workspace search, context usage and ledger from the desktop inspector remain tied to their conversation',async()=>{
  const controller=linkedDesktopPreview();
  await controller.initialize();
  assert.ok(controller.openLinePage('DesktopSessions'));
  assert.ok(controller.openLinePage('DesktopChat','s2'));
  const client=controller.ports.desktop!;
  client.select('s2');
  const root=await client.files('');
  assert.deepEqual(root?.items.map(f=>[f.path,f.folder]),[['notes',true],['empty',true],['README.md',false]]);
  assert.deepEqual((await client.files('empty'))?.items,[]);
  assert.equal((await client.previewFile('README.md'))?.text,'');
  const file=(await client.files('notes'))!.items[0];
  assert.equal(file.path,'notes/Cache.md');
  assert.equal((await client.files('','cache'))?.items[0]?.path,file.path);
  assert.deepEqual((await client.files('','missing'))?.items,[]);
  const first=await client.previewFile(file.path);
  assert.equal(first?.next,2);
  const last=await client.previewFile(file.path,first?.next);
  assert.equal(last?.next,0);
  assert.equal(first?.text+'\n'+last?.text,'build cache\ncache ready');
  const usage=client.snapshot().usage,ledger=await client.ledger();
  assert.equal(usage.system+usage.tools+usage.messages,usage.used);
  assert.equal(usage.totalMs,3450);
  assert.equal(ledger?.items[0]?.model,2800);
  assert.equal(ledger?.items[0]?.tools,650);
  assert.equal(ledger?.items[0]?.first,150);
  assert.equal(ledger?.items[0]?.speed,40);
  client.select('s1');
  assert.deepEqual((await client.files(''))?.items,[]);
  assert.equal(client.snapshot().usage.used,0);
  assert.deepEqual((await client.ledger())?.items,[]);
  assert.equal(await client.previewFile(file.path),null);
  client.select('s2');
  assert.deepEqual(client.snapshot().usage,usage);
  assert.deepEqual(await client.ledger(),ledger);
});

test('desktop client reads older turn pages by sequence, reports rejected reads and keeps current usage',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  peer.snapshot.breakdown={system:10,tools:20,messages:30};
  peer.reply=request=>request.op==='stats.turns'?request.beforeSeq===undefined?
    {hasMore:true,nextBefore:9,turns:[{seq:10,turn:2,startedAt:10,endedAt:110}]}:
    {hasMore:false,turns:[{seq:7,turn:1,startedAt:0,endedAt:320}]}:undefined;
  const client=await peer.open(['ledger','context-breakdown']);
  const latest=await client.ledger();
  assert.equal(latest?.next,9);
  const older=await client.ledger(latest?.next);
  assert.deepEqual(older?.items.map(row=>[row.turn,row.wall]),[[1,320]]);
  assert.equal(older?.next,-1);
  assert.deepEqual(peer.all('stats.turns').map(req=>req.beforeSeq),[undefined,9]);
  const before=client.snapshot().usage;
  assert.equal(before.system,10);
  peer.reply=request=>request.op==='stats.turns'?null:undefined;
  assert.equal(await client.ledger(),null);
  assert.deepEqual(client.snapshot().usage,before);
});

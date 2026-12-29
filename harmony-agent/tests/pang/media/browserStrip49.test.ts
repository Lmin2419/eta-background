import test from 'node:test';
import assert from 'node:assert/strict';
import { BrowserReceiptHistory,recordedBrowserReceipts } from '../../../entry/src/main/ets/core/eta/browser/browserStrip';
import { RunControl,ToolResult } from '../../../entry/src/main/ets/core/types';
import { toolActivityMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';

const page='data:image/png;base64,YWJj';
const snapshot:ToolResult={ok:true,images:[{type:'image_url',image_url:{url:page}}]};
test('receipts reuse requested snapshots, keep actual click geometry and discard all images on input',()=>{
  const session=new BrowserReceiptHistory();
  session.record('browser_snapshot',snapshot);
  session.record('browser_click',{ok:true,data:{focusPoint:{x:0.25,y:0.8},url:'https://example.org/?q=private'}});
  const point=session.read()[1];
  assert.deepEqual([point.preview,point.x,point.y],[page,.25,.8]);
  session.record('browser_input',{ok:true,data:{text:'sensitive-value'}});
  session.record('browser_snapshot',snapshot);
  assert.ok(session.read().every(item=>!item.preview));
  assert.deepEqual(session.read().map(item=>item.sensitive),[false,false,true,true]);
  assert.doesNotMatch(JSON.stringify(session.read()),/example|private|sensitive-value|base64/);
  session.clear();assert.deepEqual(session.read(),[]);
});
test('observe only approved results without changing definitions, tool errors, data or cancellation',async()=>{
  const session=new BrowserReceiptHistory();
  let calls=0,invalidates=0,current=false;
  const definitions=[{type:'function'}];
  const source=session.observe({definitions,device:{invalidate:()=>{invalidates++;},execute:async()=>{calls++;return snapshot;}}},()=>current);
  assert.equal(source.definitions,definitions);
  assert.equal(await source.device.execute('browser_snapshot',{},new RunControl()),snapshot);
  assert.deepEqual(session.read(),[]);
  current=true;
  await source.device.execute('browser_snapshot',{},new RunControl());
  assert.equal(session.read()[0].preview,page);
  source.device.invalidate();assert.equal(invalidates,1);assert.equal(calls,2);
});
test('Android last sixteen successful browser actions, batch order and withheld private frames',()=>{
  const session=new BrowserReceiptHistory();
  for(let i=0;i<19;i++)session.record('browser_read',{ok:true});
  session.record('browser_batch',{ok:false,data:{steps:[{action:'click',ok:true},{action:'fill',ok:true,text:'kept secret'},
    {action:'scroll',ok:false}]}});
  const rows=session.read();
  assert.equal(rows.length,16);assert.deepEqual(rows.slice(-2).map(row=>row.action),['click','input']);
  assert.ok(rows[15].sensitive);assert.doesNotMatch(JSON.stringify(rows),/kept secret/);
  session.record('browser_snapshot',{ok:true,images:[{type:'image_url',image_url:{url:'https://remote.example/frame'}}]});
  assert.ok(session.read().every(row=>!row.preview));
});
test('reopened conversations use only successful browser action identities, excluding arguments and stale tools',()=>{
  const items=[toolActivityMessage('a','browser_open','Success','https://example.org'),toolActivityMessage('b','browser_input','Success','private'),
    toolActivityMessage('c','browser_click','Failed'),toolActivityMessage('d','web_search','Success')];
  const rows=recordedBrowserReceipts(items,'b');
  assert.deepEqual(rows.map(row=>row.id),['a','b']);
  assert.equal(rows[1].sensitive,true);
  assert.doesNotMatch(JSON.stringify(rows),/example|private/);
  assert.deepEqual(recordedBrowserReceipts(items,'stale'),[]);
});

test('visible receipt strips release old previews synchronously on manual takeover or disposal',()=>{
  const session=new BrowserReceiptHistory();
  let frames:string[]=[];
  const release=session.watch(()=>{frames=session.read().map(row=>row.preview||'');});
  session.record('browser_snapshot',snapshot);
  assert.deepEqual(frames,[page]);
  session.protect();assert.deepEqual(frames,['']);
  session.clear();assert.deepEqual(frames,[]);
  session.record('browser_snapshot',snapshot);
  assert.deepEqual(frames,[]);
  release();
});

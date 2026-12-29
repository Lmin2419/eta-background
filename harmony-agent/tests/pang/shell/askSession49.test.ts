import test from 'node:test';
import assert from 'node:assert/strict';
import { AskRequest,AskSession49,askPrompt } from '../../../entry/src/main/ets/core/pang/shell/askSession49';
import { quotedText,questionText } from '../../../entry/src/main/ets/core/pang/shell/askActivity49';

test('AskActivity strips control and directional marks, respects the Android quote and question limits',()=>{
  assert.equal(quotedText('\u202eb\u2069 \u0000c\t1\n2 '),'b c\t1\n2');
  assert.equal(quotedText('x'.repeat(13001)).length,12000);
  assert.equal(questionText('why '),'why ');
  assert.equal(questionText('x'.repeat(2000)).length,1000);
  const text=askPrompt('next','q',Array.from({length:8},(_,i)=>({command:String(i),body:'a'.repeat(5010)})));
  const data=JSON.parse(text.slice(5));
  assert.equal(data.earlier.length,4);assert.equal(data.earlier[0].asked,'4');
  assert.equal(data.earlier[3].answered.length,4000);
});

test('closing while streaming cancels this run and its late reply cannot reach the queued card',async()=>{
  let finish:(s:string)=>void=()=>{},active:AskRequest|undefined;
  const session=new AskSession49({changed(){},open:async()=>true,replace:async()=>true,
    complete:request=>new Promise<string>(resolve=>{active=request;finish=resolve;})});
  session.present({selection:'one'});session.present({selection:'two'});
  const work=session.submit('why',false,'policy');
  active!.delta('start');assert.equal(session.snapshot()?.reply?.body,'start');
  assert.equal(await session.prepare('why'),false);
  assert.ok(session.close());assert.equal(active!.control.cancelled,true);
  active!.delta('late');finish('last');await work;
  assert.equal(session.snapshot()?.selection,'two');assert.equal(session.snapshot()?.reply,undefined);
});

test('a truncated rewrite never replaces the original selection; a failed stream is never archived',async()=>{
  let archived=-1,answer='a'.repeat(23999)+'😀';
  const s=new AskSession49({changed(){},open:async(_i,_q,ts)=>{archived=ts.length;return true;},replace:async()=>true,
    complete:async r=>{r.delta('partial');return answer;}});
  s.present({selection:'x',edit:{chat:'a',original:'x',start:0,end:1}});
  await s.submit('rewrite',true,'policy');
  assert.equal(s.snapshot()?.reply?.body.length,23999);
  assert.equal(await s.prepare('',true),false);
  answer='';await s.submit('summary',false,'policy');assert.equal(s.snapshot()?.reply?.failed,true);
  assert.ok(await s.prepare(''));assert.equal(archived,0);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import {AskRequest, Asked, AskSession49} from '../../../entry/src/main/ets/core/pang/shell/askSession49';
import {assistantTarget, openAssistantTarget} from '../../../entry/src/main/ets/core/pang/shell/assistantLinks53';
import {safeLinkUrl} from '../../../entry/src/main/ets/core/eta/markdown/markdownInline';
import {safeMarkdownWebUrl} from '../../../entry/src/main/ets/core/pang/chat/markdownWebLink';

test('assistant cancels the active stream once, keeps received text and rejects late receipts',async()=>{
  const requests:AskRequest[]=[];
  let stops=0,finish=(_result:string)=>{};
  const ask=new AskSession49({changed(){},replace:async()=>false,open:async()=>false,
    complete:request=>{
      requests.push(request);
      request.control.onStop(()=>{stops++;});
      if(requests.length>1)return Promise.resolve('answer');
      return new Promise<string>(resolve=>{finish=resolve;});
    }});
  ask.present({assistant:true,selection:'entry context'});
  const run=ask.submit('test',false,'policy');
  const partial='收到的内容'.repeat(6000);
  assert.match(requests[0].prompt,/entry context/);
  requests[0].delta(partial);
  assert.equal(ask.snapshot()?.reply?.body,partial);
  assert.equal(ask.stopAssistant(),true);
  assert.equal(ask.stopAssistant(),false);
  assert.equal(stops,1);
  const reply=ask.snapshot()?.reply;
  assert.equal(reply?.stopped,true);assert.equal(reply?.failed,false);assert.equal(reply?.busy,false);
  requests[0].delta('ignored');assert.equal(ask.snapshot()?.reply?.body,partial);
  await ask.submit('second',false,'policy');
  finish('too late');await run;
  assert.equal(requests[1].prompt,'second');assert.deepEqual(requests[1].history,[]);
  assert.equal(ask.snapshot()?.reply?.body,'answer');
  const prior=ask.assistantScope();assert.ok(prior);
  ask.close();assert.equal(ask.assistantScope(),'');
  ask.present({assistant:true,selection:'new entry'});
  assert.notEqual(ask.assistantScope(),prior);
  await ask.submit('again',false,'policy');
  assert.deepEqual(requests[2].history,[]);
  assert.match(requests[2].prompt,/new entry/);
  assert.doesNotMatch(requests[2].prompt,/entry context/);
});

test('assistant viewport is the last three rounds, model and handoff keep the entire successful transcript',async()=>{
  const requests:AskRequest[]=[],saved:Asked[][]=[];
  const long='完整回复'.repeat(8000);
  const ask=new AskSession49({changed(){},replace:async()=>false,
    open:async(_input,_question,turns)=>{saved.push(turns);return saved.length!==1;},
    complete:async request=>{
      requests.push(request);
      if(request.prompt==='fail')throw Error('network');
      return requests.length===1?long:'ok';
    }});
  ask.present({assistant:true,selection:'first only'});
  await ask.submit('one',false,'policy');
  assert.equal(ask.snapshot()?.reply?.body,long);
  assert.match(requests[0].prompt,/first only/);
  await ask.submit('fail',false,'policy');
  assert.equal(ask.snapshot()?.reply?.failed,true);
  const expected=[{command:'one',body:long}];
  for(const command of ['two','three','four','five','six','seven']){
    await ask.submit(command,false,'policy');
    assert.equal(requests.at(-1)?.prompt,command);
    assert.deepEqual(requests.at(-1)?.history,expected);
    assert.deepEqual(ask.snapshot()?.earlier,expected.slice(-2));
    expected.push({command,body:'ok'});
  }
  assert.equal(await ask.prepare(''),false);assert.equal(ask.snapshot()?.openError,true);
  assert.equal(await ask.prepare(''),true);assert.equal(ask.snapshot(),undefined);
  assert.deepEqual(saved,[expected,expected]);
});

test('assistant opens confirmed destinations after dismissing once, refuses invalid or stale links',async()=>{
  const events:string[]=[];
  const dismiss=()=>{events.push('close');return true;};
  const fail=()=>{events.push('failure');};
  const open=async(target:{action:string;uri:string})=>{events.push(target.action+' '+target.uri);};
  for(const url of ['javascript:do','file:///tmp/file','tel://12','tel:*123#','tel:()','mailto:a@example.org%0A',
    'mailto://a@example.org','https://a:b@example.org/','https://','https://a.example/\u202e','https://a.example/%0d']){
    assert.equal(assistantTarget(url),undefined);
    await openAssistantTarget(url,dismiss,open,fail);
  }
  await openAssistantTarget('https://example.org/',()=>false,open,fail);
  assert.deepEqual(events,[]);
  for(const url of ['https://example.org/guide?q=one%20two','mailto:a@example.org?subject=test','tel:+12025550123']){
    assert.equal(safeLinkUrl(url),url);
    await openAssistantTarget(url,dismiss,open,fail);
  }
  assert.deepEqual(events,['close','ohos.want.action.viewData https://example.org/guide?q=one%20two',
    'close','ohos.want.action.viewData mailto:a@example.org?subject=test','close','ohos.want.action.dial tel:+12025550123']);
  assert.equal(safeMarkdownWebUrl('tel:+12025550123'),null);
  assert.equal(safeMarkdownWebUrl('mailto:a@example.org'),null);
  await openAssistantTarget('https://example.org',dismiss,async()=>{throw Error('no handler');},fail);
  assert.deepEqual(events.slice(-2),['close','failure']);
});

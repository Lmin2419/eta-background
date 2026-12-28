// Android agent/browser/BrowserEngine20Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {BrowserPageConfirmation,BrowserPanels} from '../../../entry/src/main/ets/core/eta/browser/browserPanelState';

const page='https://example.test';
const text='确认提交？';

test('jsConfirmDialogSuspendsAndCanBeResolvedFromUser',()=>{
  const panel=new BrowserPageConfirmation(),answers:boolean[]=[];
  const request=panel.ask(page,text,()=>true,answer=>answers.push(answer));
  assert.ok(request);
  assert.deepEqual(panel.pending,{kind:'confirm',origin:page,message:text});
  assert.equal(panel.needsUserAttention,true);
  assert.deepEqual(answers,[]);
  assert.equal(panel.resolveFromUser(request,true),true);
  assert.equal(panel.pending,undefined);
  assert.equal(panel.needsUserAttention,false);
  assert.deepEqual(answers,[true]);
  assert.equal(panel.resolveFromUser(request,true),false);
  assert.deepEqual(answers,[true]);
});

test('the visible panel alone can present a page prompt and a late tap cannot answer its replacement',()=>{
  const a=new BrowserPageConfirmation(),b=new BrowserPageConfirmation();
  const panels=new BrowserPanels<BrowserPageConfirmation>();
  const answers:boolean[]=[];
  const visible=()=>panels.owns(a,'first');
  const receive=(answer:boolean)=>answers.push(answer);
  assert.equal(a.ask(page,text,visible,receive),undefined);
  panels.attach(a,'first',()=>a.dismiss());
  const first=a.ask(page+'/document?part=2',text,visible,receive);
  assert.ok(first);
  assert.equal(first.origin,page);
  assert.equal(a.ask(page,text,visible,receive),undefined);
  assert.deepEqual(answers,[false,false]);
  panels.attach(b,'second',()=>b.dismiss());
  assert.equal(a.pending,undefined);
  const second=b.ask(page,text,()=>panels.owns(b,'second'),receive);
  assert.ok(second);
  assert.equal(b.resolveFromUser(first,true),false);
  assert.equal(a.resolveFromUser(first,true),false);
  assert.equal(b.pending,second);
  assert.equal(b.resolveFromUser(second,false),true);
  assert.deepEqual(answers,[false,false,false,false]);
});

test('back, changed document, unavailable web view and dismissal settle once as cancellation',()=>{
  const confirm=new BrowserPageConfirmation();
  for(const action of ['back','change','unavailable','dismiss']){
    const answers:boolean[]=[];
    let changed=false;
    const request=confirm.ask(page,text,()=>{
      if(changed&&action==='unavailable')throw Error('view detached');
      return !changed;
    },answer=>answers.push(answer));
    assert.ok(request);
    changed=true;
    if(action==='back'||action==='dismiss')confirm.dismiss();
    else confirm.resolveFromUser(request,true);
    confirm.dismiss();
    assert.deepEqual(answers,[false]);
    assert.equal(confirm.needsUserAttention,false);
  }
});

test('a synchronous second confirmation has a distinct action and a failed callback is never replayed',()=>{
  const confirm=new BrowserPageConfirmation(),answers:boolean[]=[];
  const first=confirm.ask(page,text,()=>true,answer=>{
    answers.push(answer);
    confirm.ask(page,text,()=>true,value=>{answers.push(value);throw Error('view already closed');});
  });
  assert.ok(first);
  assert.equal(confirm.resolveFromUser(first,true),true);
  const second=confirm.pending;
  assert.ok(second);
  assert.notEqual(first,second);
  assert.equal(confirm.resolveFromUser(first,true),false);
  assert.throws(()=>confirm.dismiss(),/view already closed/);
  assert.equal(confirm.pending,undefined);
  confirm.dismiss();
  assert.deepEqual(answers,[true,false]);
});

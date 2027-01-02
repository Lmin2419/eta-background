// Ported from ui/ask/AskRecreationTest.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { AskSession49 } from '../../../entry/src/main/ets/core/pang/shell/askSession49';

import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';

test('recreating the question card keeps its draft without sending it or leaking it into the next window',()=>{
  let requests=0;
  const session=new AskSession49({
    changed(){},open:async()=>{requests++;return true;},replace:async()=>false,
    complete:async()=>{requests++;return 'unexpected';}
  });
  session.present({selection:'selected text'});
  const first=session.snapshot()!.serial;
  const draft='解释这段话的意思';
  assert.equal(session.question(first),'');
  session.retainQuestion(first,draft);
  const nextWindow=session.snapshot()!;
  assert.equal(session.question(nextWindow.serial),draft);
  assert.equal(nextWindow.reply,undefined);
  assert.equal(nextWindow.opening,false);
  session.present({selection:'another selection'});
  assert.equal(session.question(first),draft);
  assert.ok(session.close());
  const second=session.snapshot()!.serial;
  assert.notEqual(second,first);
  session.retainQuestion(first,'stale editor callback');
  assert.equal(session.question(first),'');
  assert.equal(session.question(second),'');
  session.retainQuestion(second,'new question');
  assert.equal(session.question(second),'new question');
  assert.ok(session.close());
  assert.equal(session.question(second),'');
  assert.equal(requests,0);
});

test('native picker failure waits for the returning window, reports once and tolerates a disappearing toast host',()=>{
  const source=readFileSync('entry/src/main/ets/ui/pang/shell/ScreenQuestionPill49.ets','utf8');
  const methods=source.slice(source.indexOf('  private active:boolean'),source.indexOf('  private captured='));
  const script=ts.transpileModule('class Pill{'+methods+'}\nnew Pill()',
    {compilerOptions:{target:ts.ScriptTarget.ES2022}}).outputText;
  const owner=runInNewContext(script,{window:{WindowEventType:{WINDOW_ACTIVE:1}}});
  const errors:string[]=[];
  let removed=false;
  owner.getUIContext=()=>({getPromptAction:()=>({
    showToast:(item:{message:string;duration:number})=>{
      if(removed)throw Error('window removed');
      errors.push(item.message+' '+item.duration);
    }
  })});
  owner.event(0);
  owner.notifyError('unreadable');
  assert.deepEqual(errors,[]);
  owner.event(1);
  owner.event(1);
  assert.deepEqual(errors,['unreadable 2000']);
  removed=true;
  assert.doesNotThrow(()=>owner.notifyError('unreadable'));
  assert.deepEqual(errors,['unreadable 2000']);
});

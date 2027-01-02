// HomeBackgroundTasks.kt, DesktopTaskCapsule.kt and DesktopChatInsetsTest @ 263f2bc56.
import test from 'node:test';
import assert from 'node:assert/strict';
import {desktopBackground,desktopPrompt} from '../../../entry/src/main/ets/core/pang/desktop/desktopBackground';
import {desktopReferenceRows} from '../../../entry/src/main/ets/core/pang/desktop/desktopReference';
import {emptyDesk} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {EtaShellNavigation} from '../../../entry/src/main/ets/core/eta/etaShellNavigation';
import {activeQuestion} from '../../../entry/src/main/ets/core/pang/desktop/desktopQuestions';

test('background sessions exclude self, cached, archived and child sessions and put opted-in requests first',()=>{
  const s=emptyDesk();s.rowsLoaded=true;s.online=true;
  s.rows=desktopReferenceRows().map(row=>({...row,busy:true,subagent:row.id==='s6'}));
  s.prefs.all=true;
  s.approvals=[{id:'review',sessionId:'s4',tool:'review',reason:'a'}];
  s.questions=[activeQuestion({id:'q1',sessionId:'s3',callId:'c1',questions:[
    {id:'plan',question:'Review',options:[{label:'OK'}],intent:{kind:'plan-review',approve:'OK'}}]})!];
  assert.deepEqual(desktopBackground(s,[],'s1').map(item=>item.target),['s4','s3','s2']);
  assert.equal(desktopPrompt(s,'s4'),'approval');
  assert.equal(desktopPrompt(s,'s3'),'plan');
  s.questions[0].items[0].review=false;
  assert.equal(desktopPrompt(s,'s3'),'question');
  s.prefs.muted=['s4'];
  assert.equal(desktopPrompt(s,'s4'),'');
  assert.equal(desktopBackground(s,[],'s1')[0].id,'desktop:s3');
  s.prefs.question=false;assert.equal(desktopPrompt(s,'s3'),'');
  s.cached=true;
  assert.deepEqual(desktopBackground(s,[],'s1'),[]);
  s.cached=false;s.online=false;
  assert.deepEqual(desktopBackground(s,[],'s1'),[]);
});
test('desktop chat can open all tasks and return to its own session without saving the route on disk',()=>{
  const nav=new EtaShellNavigation();
  assert.equal(nav.linePages.open('DesktopSessions'),true);
  assert.equal(nav.linePages.open('DesktopChat','source'),true);
  const before=nav.linePages.snapshot();
  nav.push('tasks');
  assert.equal(nav.screen,'tasks');
  assert.equal(nav.linePages.size,0);
  assert.equal(nav.back(),true);
  assert.deepEqual(nav.linePages.snapshot(),before);
  nav.push('tasks');nav.push('chat');
  assert.equal(nav.linePages.size,0);
});

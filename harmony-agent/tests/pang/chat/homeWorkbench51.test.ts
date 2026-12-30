// HomeEmptyState.kt and HomeBackgroundTasks.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { homeWorkbenchRows,homeDesktopRuns,combinedHomeRuns } from '../../../entry/src/main/ets/core/pang/chat/homeEmptyState';
import type { DesktopReferenceRow } from '../../../entry/src/main/ets/core/pang/desktop/desktopReference';

function pc(id:string):DesktopReferenceRow{
  return {id,title:id,updatedAt:Number(id),busy:true,subagent:false,archived:false,blank:false,
    pinned:false,attention:false,unread:false,workspaceId:null};
}
const local=(id:string)=>({id,title:'local-'+id,preview:'',updatedAtMillis:1,timeLabel:'',isActiveRun:true,runStatus:null,isPinned:false});
test('a new workspace shows a single live conversation and can return directly, then removes it on stop',async()=>{
  const c=previewController();await c.initialize();
  c.draft('running-strip-49');await c.send();
  const running=c.snapshot().chat.id;
  try{
    await c.newConversation();
    assert.notEqual(c.snapshot().chat.id,running);
    const current=homeWorkbenchRows(c.snapshot());
    assert.equal(current.runningCount,1);
    const list=combinedHomeRuns(current,[]);
    assert.deepEqual(list.items,[{id:running,title:'running-strip-49',desktop:false}]);assert.equal(list.more,false);
    await c.selectConversation(list.items[0].id);
    assert.equal(c.snapshot().chat.active,true);
  }finally{
    await c.selectConversation(running);c.stop();await c.runtime.idle();await c.flush();
  }
  await c.newConversation();
  const after=homeWorkbenchRows(c.snapshot());
  assert.deepEqual(combinedHomeRuns(after,[]),{items:[],more:false});
  assert.equal(after.recent[0]?.id,running);
});
test('local and desktop activity share the first three slots and only one link to all tasks',()=>{
  const remote=['1','2','3','4'].map(pc);
  for(let count=0;count<=5;count++)for(let computers=0;computers<=4;computers++){
    const localRows=Array.from({length:count},(_,i)=>local(String(i+1)));
    const list=combinedHomeRuns({running:localRows.slice(0,3),runningCount:count,recent:[]},remote.slice(0,computers));
    const all=[...localRows.map(r=>({id:r.id,title:r.title,desktop:false})),
      ...remote.slice(0,computers).map(r=>({id:r.id,title:r.title,desktop:true}))];
    assert.deepEqual(list,{items:all.slice(0,3),more:all.length>3});
  }
});
test('desktop running sessions retain plugin order and busy untitled rows but no idle, archived or child sessions',()=>{
  const source=[pc('1'),{...pc('2'),blank:true,title:''},{...pc('3'),busy:false},{...pc('4'),archived:true},
    {...pc('5'),subagent:true},pc('6')];
  assert.deepEqual(homeDesktopRuns(source,true).map(row=>row.id),['1','2','6']);
  assert.deepEqual(homeDesktopRuns(source,false),[]);
  assert.deepEqual(source.map(r=>r.id),['1','2','3','4','5','6']);
});

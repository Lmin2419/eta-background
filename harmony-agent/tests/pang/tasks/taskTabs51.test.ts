// TasksScreen.kt and HomeBackgroundTasks.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {emptyDesk} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {activeDesktopTasks,initialTaskTab,taskActionLayout} from '../../../entry/src/main/ets/core/pang/tasks/taskTabs';

test('home opens saved tasks only on idle, preserves requested saved targets, and surfaces unknown running activity',()=>{
  assert.equal(initialTaskTab(false,'idle',[]),'saved');
  assert.equal(initialTaskTab(false,'active',[]),'running');
  assert.equal(initialTaskTab(false,'unmapped',[]),'running');
  assert.equal(initialTaskTab(false,'unavailable',[]),'running');
  assert.equal(initialTaskTab(true,'active',[]),'saved');
});
test('only a connected, loaded main desktop session can select the running tab',()=>{
  const desk=emptyDesk();
  const running={id:'work',title:'修订',workspaceId:null,updatedAt:12,pinned:false,busy:true,
    attention:false,unread:false,archived:false,blank:false,subagent:false};
  desk.rows=[running];
  assert.deepEqual(activeDesktopTasks(desk),[]);
  desk.online=true;assert.deepEqual(activeDesktopTasks(desk),[]);
  desk.rowsLoaded=true;
  const live=activeDesktopTasks(desk);
  assert.deepEqual(live,[running]);
  assert.equal(initialTaskTab(false,'idle',live),'running');
  assert.equal(initialTaskTab(true,'idle',live),'saved');
  desk.rows=[{...running,archived:true},{...running,subagent:true},{...running,busy:false}];
  assert.deepEqual(activeDesktopTasks(desk),[]);
  assert.equal(initialTaskTab(false,'idle',activeDesktopTasks(desk)),'saved');
});

test('task schedule keeps its measured center and independent physical touch bounds after compact density',()=>{
 for(const [width,layout] of [[411,411],[320,320],[300,320],[250,320],[224,320]]){
  const ratio=layout/width;
  const action=taskActionLayout(layout<=320,ratio);
  assert.ok(action.side/ratio>=44-Number.EPSILON);
  assert.ok(action.side*2+action.right+8<=layout*0.45);
  const center=(layout-8-action.right-action.side/2)/ratio;
  if(width===250)assert.ok(Math.abs(center-217.5)<1);
  if(width===300)assert.ok(Math.abs(center-267.5)<2);
  if(width===411)assert.equal(center,375);
 }
 assert.equal(taskActionLayout(false,Number.NaN).side,48);
});

import {taskTabStacked,taskTabPosition} from '../../../entry/src/main/ets/core/pang/tasks/taskTabs';
test('263f2bc56 task segments keep the widest translated label intact and follow a horizontal drag',()=>{
  assert.equal(taskTabStacked(320,3,59),false);
  assert.equal(taskTabStacked(320,3,99),true);
  assert.equal(taskTabStacked(383,3,99),false);
  assert.equal(taskTabStacked(382,3,99),true);
  assert.equal(taskTabStacked(320,2,99),false);
  assert.equal(taskTabStacked(1500,3,239),true);
  assert.deepEqual([-13,50,100,150,250,312].map(x=>taskTabPosition(x,300,3)),[0,0,0.5,1,2,2]);
  assert.equal(taskTabPosition(22,0,3),-1);
  assert.equal(taskTabPosition(NaN,320,2),-1);
});

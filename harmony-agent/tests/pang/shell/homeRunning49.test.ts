import test from 'node:test';
import assert from 'node:assert/strict';
import {runningAtHome} from '../../../entry/src/main/ets/core/pang/shell/homeRunning';
import {FoundationController,emptyShellState} from '../../../entry/src/main/ets/core/foundation/controller';

test('only a mapped live run appears on a blank home and its secondary text never reads the private trace',()=>{
  const state=emptyShellState();state.ready=true;
  const active=new Map(['a','b'].map(id=>[id,{id:'run-'+id,conversationId:id,active:true,phase:'replying',
    reply:'Heading\n  Last public line  \n\n',reasoning:'Internal trace'}]));
  const controller={runtime:{active:()=>active.size>0,activity:(id:string)=>active.get(id)},
    ports:{chats:{selectedId:'new',list:()=>['a','b'].map(id=>({id,title:'task-'+id}))}}} as unknown as FoundationController;
  const show=()=>runningAtHome(controller,state,false);
  assert.equal(show()[0].extra,1);
  assert.equal(show()[0].detail,'Last public line');
  assert.equal(show()[0].task.title,'task-a');
  assert.deepEqual(runningAtHome(controller,state,true),[]);
  state.chat.active=true;assert.deepEqual(show(),[]);
  state.chat.active=false;
  active.delete('a');assert.equal(show()[0].extra,0);
  active.get('b')!.conversationId='expired';assert.deepEqual(show(),[]);
  active.clear();assert.deepEqual(show(),[]);
});

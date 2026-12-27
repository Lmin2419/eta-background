import test from 'node:test';
import assert from 'node:assert/strict';
import { failedNoticeRetryAllowed, failedNoticeRetryEligible, FailedNoticeRetryGate, FailedNoticeRetryRow, ordinaryFailedRetryHistory, ordinaryFailedRetryNoticeIds } from '../../../entry/src/main/ets/core/pang/chat/failedNoticeRetry';
import { noticeMessage, agentMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { foundationChatMessages } from '../../../entry/src/main/ets/core/eta/foundationChatMessages';
import type { ChatTurn, Conversation } from '../../../entry/src/main/ets/core/conversations';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { PresentedChatSelection } from '../../../entry/src/main/ets/core/pang/data/presentedChatSelection';

const gate:FailedNoticeRetryGate={ready:true,busy:false,active:false,editing:false,mutationPending:false,visible:true,actionsEnabled:true};
const row:FailedNoticeRetryRow={id:'turn1',resultStatus:'failed',active:false,reply:'',notice:'synthetic failure'};
const message=noticeMessage('turn1-notice','RuntimeFailed',row.notice);
const eligible=(r:FailedNoticeRetryRow|undefined=row,m=message)=>failedNoticeRetryEligible('chat1','chat1',failedNoticeRetryAllowed(gate),'turn1-notice',r,m);

test('only exact durable zero-reply failed notice gets a presentation affordance, without changing the projection',()=>{
  const rows=[{...row,request:'synthetic question',reasoning:'',model:'',status:'failed',resultStatus:'failed' as const}];
  const before=JSON.stringify(rows),messages=foundationChatMessages(rows);
  assert.deepEqual(messages.map(m=>m.kind),['user','notice']);
  assert.equal(failedNoticeRetryEligible('chat1','chat1',true,'turn1-notice',rows[0],messages[1]),true);
  assert.equal(JSON.stringify(rows),before);
  assert.deepEqual(foundationChatMessages(rows),messages);
  assert.equal(eligible(),true);
});
test('partial, whitespace, blank notice, live, stopped/interrupted/completed/unknown results never duplicate assistant actions',()=>{
  for(const patch of [{reply:'partial'},{reply:' '},{reply:'\n'},{notice:''},{notice:'   '},{active:true},
    {resultStatus:'stopped'},{resultStatus:'interrupted'},{resultStatus:'completed'},{resultStatus:'running'},{resultStatus:undefined},{id:''}]){
    assert.equal(eligible({...row,...patch}),false,JSON.stringify(patch));
  }
  assert.equal(failedNoticeRetryEligible('chat1','chat1',true,'turn1-notice',undefined,message),false);
  assert.equal(failedNoticeRetryEligible('chat1','chat1',true,'turn1-notice',row,undefined),false);
  assert.equal(failedNoticeRetryEligible('chat1','chat1',true,'turn1-notice',row,agentMessage('turn1-notice','partial',false)),false);
  assert.equal(eligible(row,noticeMessage('turn1-notice','EmptyResult')),false);
  assert.equal(eligible(row,noticeMessage('turn1-notice','Stopped')),false);
  assert.equal(eligible(row,{...message,running:true}),false);
  assert.equal(eligible(row,noticeMessage('other-notice','RuntimeFailed')),false);
});
test('not ready, busy, active, editing, pending mutation, hidden, disabled, stale chat and stale notice fail closed',()=>{
  for(const patch of [{ready:false},{busy:true},{active:true},{editing:true},{mutationPending:true},{visible:false},{actionsEnabled:false}]){
    const allowed=failedNoticeRetryAllowed({...gate,...patch});
    assert.equal(allowed,false,JSON.stringify(patch));
    assert.equal(failedNoticeRetryEligible('chat1','chat1',allowed,'turn1-notice',row,message),false);
  }
  for(const [expected,selected,notice] of [['','chat1','turn1-notice'],['chat1','chat2','turn1-notice'],['chat1','chat1','other-notice']]){
    assert.equal(failedNoticeRetryEligible(expected,selected,true,notice,row,message),false);
  }
});

test('fresh controller guard reads only the exact selected synthetic turn/projection and never dispatches',()=>{
  const turn:ChatTurn={id:'turn1',status:'failed',mode:'chat',steps:[],startedAt:1,request:'synthetic question',reply:'',reasoning:'',notice:'synthetic failure',modelLabel:''};
  let mode:unknown='chat';
  let turns=[turn],projected=[message],active=false,activityReply='',readCount=0,dispatchCount=0;
  const stub={
    ready:true,busy:false,mutation:null,paneMutation:null,edits:new Map(),localSelection:new PresentedChatSelection(),
    navigation:{screen:'chat',drawer:false,localPanel:null,linePages:{size:0},sheet:'none'},
    ports:{chats:{selectedId:'chat1',get:(id:string)=>{assert.equal(id,'chat1');readCount++;return{id,mode,turns};}}},
    runtime:{active:(id:string)=>{assert.equal(id,'chat1');return active;},
      activity:(id:string)=>{assert.equal(id,'chat1');return{id:'turn1',reply:activityReply};},
      projection:(id:string)=>{assert.equal(id,'chat1');return projected;}},
    snapshot:()=>{throw Error('must not read a broad snapshot');},
    requestMessageMutation:()=>{dispatchCount++;}
  };
  const fresh=(id='chat1',notice='turn1-notice')=>FoundationController.prototype.canRetryFailedNotice.call(stub as unknown as FoundationController,id,notice);
  assert.equal(fresh('other'),false);assert.equal(readCount,0);
  assert.equal(fresh(),true);assert.equal(readCount,1);
  activityReply=' ';assert.equal(fresh(),false);activityReply='';
  active=true;assert.equal(fresh(),false);active=false;
  projected=[noticeMessage('turn1-notice','Stopped')];assert.equal(fresh(),false);
  projected=[message,message];assert.equal(fresh(),false);
  projected=[];assert.equal(fresh(),true); // existing durable-only projection on cold load
  for(const value of ['device',undefined,'unknown']){mode=value;assert.equal(fresh(),false);}mode='chat';
  for(const patch of [{mode:'device'},{mode:undefined},{steps:[{id:'step',tool:'synthetic'}]},{steps:undefined},
    {attachments:['synthetic.txt']},{contextNote:'other trace'},{request:' '},{reply:'partial'},{reply:' '},{status:'stopped'},{status:'interrupted'}]){
    turns=[{...turn,...patch} as ChatTurn];assert.equal(fresh(),false,JSON.stringify(patch));
  }
  turns=[turn,{...turn,id:'mixed',mode:'device'}];assert.equal(fresh(),false);
  turns=[turn,turn];assert.equal(fresh(),false);
  turns=[];assert.equal(fresh(),false);
  assert.equal(dispatchCount,0);
});

test('selected history must be explicitly ordinary chat before any retry IDs may reach presentation',()=>{
  const turn:ChatTurn={id:'turn1',status:'failed',mode:'chat',steps:[],startedAt:1,request:'synthetic question',reply:'',notice:'synthetic failure',modelLabel:''};
  const conversation:Conversation={id:'chat1',mode:'chat',title:'synthetic',profileId:'',createdAt:1,updatedAt:1,turns:[turn]};
  const ids=(c:Conversation|undefined=conversation,selected='chat1')=>ordinaryFailedRetryNoticeIds(c,selected,[row],[message]);
  assert.deepEqual(ids(),['turn1-notice']);
  assert.equal(ordinaryFailedRetryHistory(undefined,'chat1'),false);
  assert.deepEqual(ids(conversation,'other'),[]);
  for(const mode of ['device',undefined,'unknown'])assert.deepEqual(ids({...conversation,mode} as Conversation),[]);
  for(const patch of [{mode:'device'},{mode:undefined},{mode:'unknown'},{steps:[{id:'step',tool:'synthetic'}]},
      {steps:undefined},{attachments:['synthetic.txt']},{attachments:null},{contextNote:'other trace'},{contextNote:null},
      {request:' '},{reply:'partial'},{reply:' '},{status:'stopped'},{status:'interrupted'}]){
    assert.deepEqual(ids({...conversation,turns:[{...turn,...patch} as ChatTurn]}),[],JSON.stringify(patch));
  }
  assert.deepEqual(ids({...conversation,turns:[turn,{...turn,id:'mixed',mode:'device'}]}),[]);
  assert.deepEqual(ids({...conversation,turns:[turn,{...turn,id:'mixed',steps:[{id:'step',tool:'synthetic',status:'completed',startedAt:1}]}]}),[]);
  assert.deepEqual(ordinaryFailedRetryNoticeIds(conversation,'chat1',[row,row],[message]),[]);
  assert.deepEqual(ordinaryFailedRetryNoticeIds(conversation,'chat1',[row],[message,message]),[]);
});

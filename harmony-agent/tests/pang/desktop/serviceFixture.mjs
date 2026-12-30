// Only the DSH host is simulated. Operations go through the unmodified bridge and its WebSocket server.
import assert from 'node:assert/strict';
import {scheduleDraft} from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules.ts';

export function serviceFixture(png){
  const agent={id:'s1',session:{id:'s1'}};
  const presetChanges=[],commands=[],runs=[],teams=[];
  const job={id:'fixture-job',status:'running',label:'Fixture job',output:{total:9,earliest:0}};
  let goal=null,task;
  let refuseNextReference=false;
  // An unmodified bridge accepts ScheduleTiming for create/edit, but reads
  // ScheduleCatalogEntry on list. The DSH host normalizes the nested fields.
  function catalogTiming(timing){
    const rule=timing[timing.kind];
    return {kind:timing.kind,scheduledAt:timing.at,everySeconds:timing.every_seconds,
      time:rule?.time,timeZone:rule?.time_zone,weekdays:rule?.weekdays,expression:rule?.expression};
  }
  function change(patch){
    goal={...goal,revision:goal.revision+1,...patch};
    return goal;
  }
  const services={
    actionCards:{async act(target,id,verb){
      assert.equal(target,agent);assert.equal(id,'suggestion');assert.equal(verb,'dismiss');
      return {status:'settled',decision:{cardId:id,action:'enable_official_plugin',phase:'dismissed'}};
    }},
    fileUploads:{async upload(target,file){
      assert.equal(target,agent);assert.equal(file.name,'notes.txt');assert.equal(file.data,'dGVzdA==');
      return {receiptId:'receipt-notes'};
    }},
    fileReferences:{async list(target,query,signal){
      assert.equal(target,agent);assert.equal(query,'doc');assert.ok(signal instanceof AbortSignal);
      if(refuseNextReference){
        refuseNextReference=false;
        throw Object.assign(new Error('sample request refused'),{code:'refused'});
      }
      return [{path:'docs/my notes.md',kind:'file',body:'hidden'},{path:'docs',kind:'directory'}];
    }},
    agentOf:id=>id===agent.id?agent:undefined,
    permissionPresets:{
      catalog:()=>({options:[{value:'read-only',name:'Read'},{value:'full-access',name:'Full'}]}),
      setPreset:request=>{presetChanges.push(request);return {currentValue:request.preset};}
    },
    commands:{list:target=>{assert.equal(target,agent);return [{name:'compact'}];},execute:async(target,line)=>{
      assert.equal(target,agent);
      commands.push(line);
      return {result:{kind:'success',text:'fixture '+line}};
    }},
    goals:{
      get:()=>goal,
      create:(_,request)=>{goal={id:'g1',revision:1,phase:'active',objective:request.objective};return goal;},
      pause:()=>change({phase:'paused'}),resume:()=>change({phase:'active'}),
      edit:(_,ref,request)=>{assert.equal(ref.revision,goal.revision);return change(request);},
      complete:()=>change({phase:'complete'}),clear:()=>{goal=null;}
    },
    jobs:{
      list:()=>[job],get:()=>job,
      readAt:(_,from)=>({chunks:[{text:'test line'.slice(from)}],next:9}),
      kill:(id,sessionId)=>{assert.deepEqual([id,sessionId],[job.id,agent.id]);job.status='stopped';return 'requested';}
    },
    agentTeams:{setEnabled:(target,value)=>{assert.equal(target,agent);teams.push(value);}},
    schedule:{
      catalog:async()=>task?[task]:[],
      remoteCreate:async({title,prompt,timing,target})=>{
        task={id:'schedule',title,prompt,...timing,target,status:'active',updatedAt:'2025-09-01T12:00:00Z'};
        Object.assign(task,catalogTiming(timing));
        return task;
      },
      remoteEdit:async({id,expectedUpdatedAt,action,patch})=>{
        if(expectedUpdatedAt!==task.updatedAt)return {id,code:'schedule_conflict'};
        if(action==='delete'){task=undefined;return {id,deleted:true};}
        if(patch.active!==undefined)task.status=patch.active?'active':'paused';
        if(patch.title)task.title=patch.title;
        if(patch.timing)Object.assign(task,catalogTiming(patch.timing));
        return task;
      },
      run:async({id})=>{runs.push(id);return task;},
      remoteHistory:async()=>({records:[{messageId:'d1',targetSessionId:'s1',prompt:task.prompt,deliveredAt:'2025-09-02T09:00:00Z'}]})
    },
    workspaceFiles:{
      scopeOf:async sessionId=>({sessionId}),
      list:async(scope,path)=>{
        assert.equal(scope.sessionId,'s1');
        assert.equal(path,'.');
        return {path,entries:[{name:'sample.txt',type:'file',size:5},{name:'src',type:'directory'}]};
      },
      search:async(_,request)=>({matches:request.query==='example'?[{path:'src/example.png',type:'file'}]:[]}),
      read:async(_,path,{offset})=>({text:path+' '+offset,offset,lines:1,eof:offset===2}),
      stat:async()=>({bytes:Buffer.from(png,'base64').length}),
      readBytes:async()=>({data:Buffer.from(png,'base64')})
    }
  };
  const values={
    actionCards:{proposals:{suggestion:{cardId:'suggestion',action:'enable_official_plugin',title:'Example',brief:'Example plugin',turn:1}},decisions:{}},
    contextBreakdown:{systemTokens:11,toolsTokens:21,messageTokens:99},
    contextPressure:{pressureTokens:131,contextWindow:4000},
    sessionStats:{llmMs:80,toolMs:35,turns:1,steps:1},
    agentTeam:{enabled:true,tasks:[{id:'one',subject:'First task',ownerName:'Tester',status:'in_progress'},
      {id:'two',subject:'Second task',blockedBy:['one'],status:'pending'}]}
  };
  const events=[
    ['turn/start',0,{turn:1}],
    ['user/message',5,{source:{kind:'user'},content:[{type:'text',text:'fixture question'}]}],
    ['step/start',10,{turn:1,step:1}],
    ['assistant/message',90,{turn:1,step:1,usage:{inputTokens:100,outputTokens:20,cacheReadTokens:40}}],
    ['tool/call',95,{callId:'tool'}],['tool/result',130,{message:{source:{callId:'tool'}}}],
    ['step/end',135,{turn:1,step:1}],['turn/end',140,{turn:1}]
  ].map(([type,time,data],seq)=>({type:'event',event:{type,time,data,seq}}));
  async function verify(client,until){
    const controls=()=>client.snapshot().controls;
    const suggestion=client.snapshot().cards.find(c=>c.id==='suggestion');
    assert.ok(suggestion);
    assert.equal(await client.actOnCard(suggestion,'enable'),null);
    assert.equal((await client.actOnCard(suggestion,'dismiss'))?.phase,'dismissed');
    assert.equal(await client.actOnCard(suggestion,'enable',true),null);
    assert.deepEqual(await client.completeFiles('s1',' doc '),[
      {path:'docs/my notes.md',directory:false},{path:'docs',directory:true}]);
    assert.equal(await client.completeFiles('other','doc'),null);
    const beforeLookup=client.snapshot(),lookupIssues=[];
    const reportIssue=code=>lookupIssues.push(code);
    refuseNextReference=true;
    assert.equal(await client.completeFiles('s1','doc',reportIssue),null);
    assert.deepEqual(lookupIssues,['refused']);
    assert.equal(client.snapshot().error,beforeLookup.error);
    assert.equal(client.snapshot().requestError,beforeLookup.requestError);
    assert.deepEqual(await client.completeFiles('s1','doc',reportIssue),[
      {path:'docs/my notes.md',directory:false},{path:'docs',directory:true}]);
    assert.deepEqual(lookupIssues,['refused']);
    await client.permissions();
    assert.equal(await client.permission('full-access'),false);
    assert.equal(await client.permission('read-only'),true);
    assert.deepEqual(presetChanges,[{sessionId:'s1',preset:'read-only'}]);
    assert.equal(controls().permission,'read-only');
    await client.plan(true);
    assert.equal(controls().plan,true);
    await client.plan(false);
    assert.deepEqual(commands,['/plan','/plan off']);
    await until(()=>client.snapshot().compact);
    assert.equal(await client.compactSession(),true);
    assert.deepEqual(commands,['/plan','/plan off','/compact']);
    assert.deepEqual(client.snapshot().commands.map(c=>c.name),['compact']);
    assert.equal(await client.send('/compact '),true);
    assert.deepEqual(commands,['/plan','/plan off','/compact','/compact']);
    assert.equal(controls().plan,false);
    assert.equal(await client.goal('create','First'),true);
    assert.equal(await client.goal('pause'),true);
    assert.equal(controls().goal.phase,'paused');
    assert.equal(await client.goal('resume'),true);
    assert.equal(await client.goal('edit','Second'),true);
    assert.equal(controls().goal.objective,'Second');
    assert.equal(await client.goal('complete'),true);
    assert.equal(await client.goal('clear'),true);
    assert.equal(controls().goal,null);
    await client.jobs();
    assert.equal(controls().jobs[0].label,'Fixture job');
    assert.deepEqual(await client.jobOutput(job.id,5),{text:'line',gap:false,next:9,running:true});
    await client.killJob(job.id);
    assert.equal(controls().jobs[0].status,'stopped');
    // The real bridge projects kind and startedAt. This is a read-only host fixture.
    job.kind='terminal';job.startedAt=123;
    await client.jobs();
    assert.equal(controls().jobs[0].kind,'terminal');
    assert.equal(controls().jobs[0].startedAt,123);
    assert.deepEqual(await client.jobOutput(job.id,9),{text:'',gap:false,next:9,running:false});

    await until(()=>client.snapshot().scheduleReady);
    const current=()=>client.snapshot().schedules[0];
    assert.equal(await client.saveSchedule({...scheduleDraft(),title:'Morning',prompt:'Sample prompt',target:'session',sessionId:'s1'}),'');
    assert.deepEqual([current().title,current().kind,current().sessionId],['Morning','daily','s1']);
    await client.scheduleAction(current(),'run');
    assert.deepEqual(runs,['schedule']);
    assert.equal((await client.historyPage('schedule')).items[0].prompt,'Sample prompt');
    await client.scheduleAction(current(),'pause');
    assert.equal(current().status,'paused');
    await client.scheduleAction(current(),'resume');
    assert.equal(current().status,'active');
    const edit={...scheduleDraft(current()),title:'New title'};
    assert.equal(await client.saveSchedule(edit,{...current(),updatedAt:'stale'}),'conflict');
    assert.equal(current().title,'Morning');
    assert.equal(await client.saveSchedule(edit,current()),'');
    assert.equal(current().title,'New title');
    await client.scheduleAction(current(),'delete');
    assert.deepEqual(client.snapshot().schedules,[]);

    assert.equal(controls().tasks[0].owner,'Tester');
    assert.deepEqual(controls().tasks[1].blockedBy,['one']);
    await client.team(false);await client.team(true);
    assert.deepEqual(teams,[false,true]);
    assert.equal(controls().team,true);
    assert.deepEqual((await client.files('')).items.map(row=>row.path),['src','sample.txt']);
    const image=(await client.files('','example')).items[0];
    assert.equal((await client.previewFile(image.path)).image,'data:image/png;base64,'+png);
    const first=await client.previewFile('sample.txt');
    assert.equal(first.next,2);
    assert.equal((await client.previewFile('sample.txt',first.next)).text,'sample.txt 2');
    const usage=client.snapshot().usage;
    assert.deepEqual([usage.system,usage.tools,usage.messages,usage.used,usage.window,usage.totalMs],[11,21,99,131,4000,115]);
    assert.deepEqual([usage.turns,usage.steps,usage.modelMs,usage.toolMs],[1,1,80,35]);
    const turn=(await client.ledger()).items[0];
    assert.deepEqual([turn.prompt,turn.wall,turn.model,turn.tools,turn.calls,turn.hit],['fixture question',140,80,35,1,40]);
  }
  return {services,values,events,verify};
}

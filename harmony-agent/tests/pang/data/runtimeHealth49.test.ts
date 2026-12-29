import test from 'node:test';
import assert from 'node:assert/strict';
import { previewHealth } from '../../../entry/src/main/ets/core/diagnostic/previewHealth';
import { engineReport,EngineStep,maxEngineReportBytes } from '../../../entry/src/main/ets/core/diagnostic/engineSmokeReport';
import { coldMedian,exitKind,RuntimeHistory,StartMarks,startupTiming } from '../../../entry/src/main/ets/core/diagnostic/runtimeHealth';

function mark():StartMarks{
  return {time:1700000400000,first:true,process:1000,initialized:1120,window:1280,frame:1840,
    steps:[{step:'root',elapsed:9},{step:'secret',elapsed:90},{step:'fonts',elapsed:4},{step:'prefs',elapsed:24}]};
}
test('Android startup trace cold, warm, first frame ordering and implausible times',()=>{
  assert.deepEqual(startupTiming(mark()),previewHealth().read().starts[0]);
  assert.deepEqual(startupTiming({...mark(),first:false}),
    {time:1700000400000,cold:false,process:0,activity:0,frame:560,total:560,slow:[]});
  assert.equal(startupTiming({...mark(),process:0})?.cold,false);
  assert.equal(startupTiming({...mark(),window:3120,frame:3130})?.cold,true);
  assert.equal(startupTiming({...mark(),window:3121,frame:3130})?.cold,false);
  assert.equal(startupTiming({...mark(),frame:1279}),undefined);
  assert.equal(startupTiming({...mark(),frame:31001}),undefined);
  assert.equal(startupTiming({...mark(),frame:31000})?.total,30000);
  const starts=previewHealth().read().starts;
  assert.equal(coldMedian(starts.slice(0,3)),undefined);
  assert.equal(coldMedian(starts),910);
  assert.equal(coldMedian([...starts,starts[2]]),1020);
});
test('privately round trips ten launches, thirty exits, duplicate fallback, late OS delivery and confirmed clear',()=>{
  let stored='';
  const reopen=()=>new RuntimeHistory({read:()=>stored,write:(x:string)=>{stored=x;}});
  const history=reopen();
  for(let i=1;i<=50;i++){
    history.addStartup({...startupTiming(mark())!,time:i});
    history.addIncident({time:i,kind:'js'});
  }
  const loaded=reopen().read();
  assert.equal(loaded.starts.length,10);
  assert.equal(loaded.starts.at(-1)?.time,41);
  assert.equal(loaded.incidents.length,30);
  assert.equal(loaded.incidents.at(-1)?.time,21);
  history.addIncident({kind:'resource',observed:true,time:81});
  history.addIncident({kind:'low_memory',time:64,code:3,uptimeMs:2000});
  const paired=history.read().incidents;
  assert.equal(paired.filter(item=>item.observed).length,0);
  assert.equal(paired[0].code,3);
  history.addIncident({kind:'low_memory',time:64});
  assert.deepEqual(paired,history.read().incidents);
  reopen().clear(100);
  history.addIncident({kind:'js',time:100});
  assert.deepEqual(reopen().read().incidents,[]);
  assert.deepEqual(reopen().read().starts,loaded.starts);
  history.addIncident({kind:'anr',time:101});
  assert.equal(reopen().read().incidents.length,1);
  assert.equal(exitKind('unknown'),undefined);
  assert.equal(exitKind('resourceControl'),'resource');
  assert.equal(exitKind('notResponding'),'anr');
});
test('a failed read, malformed record or failed clear does not erase a previous snapshot or export untrusted data',()=>{
  let failRead=true,failWrite=true;
  let text=JSON.stringify(previewHealth().read());
  const h=new RuntimeHistory({read:()=>{if(failRead)throw Error('offline');return text;},
    write:(value)=>{if(failWrite)throw Error('full');text=value;}});
  assert.throws(()=>h.read(),/offline/);
  failRead=false;
  assert.throws(()=>h.clear(Date.now()),/full/);
  assert.equal(h.read().incidents.length,1);
  failWrite=false;
  h.addIncident({kind:'js',time:5,secret:'never saved'} as any);
  assert.doesNotMatch(text,/secret|never saved/);
  h.clear(Date.now());
  assert.equal(h.read().incidents.length,0);
  text='{';
  assert.throws(()=>h.clear(300));
  assert.equal(text,'{');
});
test('report stage order, retries, incomplete, fail, cancellation and successful final marker',()=>{
  assert.equal(maxEngineReportBytes,262144);
  assert.equal(engineReport(''),undefined);
  assert.equal(engineReport('STEP 04-input'),undefined);
  assert.equal(engineReport('STEP 01-install\nSTEP 03-launch'),undefined);
  const first='STEP 01-install\r\nSTEP 02-display';
  assert.deepEqual(engineReport(first),[2,1,0,0,0,0]);
  assert.deepEqual(engineReport(first+'\nFAIL 02-display: private\nPASS 02-display: ignored'),[2,3,0,0,0,0]);
  assert.deepEqual(engineReport(first+'\nSTEP FAIL 02-display reason'),[2,3,0,0,0,0]);
  assert.deepEqual(engineReport(first+'\nSTEP 01-install'),[1,0,0,0,0,0]);
  const passed=first+'\nSTEP 03-launch\nSTEP 04-input\nSTEP 05-handoff\nSTEP 06-recents\nPASS all six stages';
  assert.deepEqual(engineReport(passed),Array(6).fill(EngineStep.Passed));
});

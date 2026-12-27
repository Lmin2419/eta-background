import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, ConversationDocument } from '../../entry/src/main/ets/core/conversations';
import { localUsageSummary, localUsageBarFraction, formatLocalUsageCount } from '../../entry/src/main/ets/core/eta/presentation/localUsage';
const date=(day:number,hour=12)=>new Date(2026,11,day,hour).getTime();

test('read actual persisted usage events across restart, unknown turns counted separately, no writes',async()=>{
 let raw='',writes=0,reads=0,seq=0,now=date(24);
 const storage={read:async()=>{reads++;return raw;},write:async(value:string)=>{writes++;raw=value;}};
 const repo=new ConversationRepository(storage,()=>String(++seq),()=>now);await repo.load();
 const id=await repo.create();
 const first=await repo.begin(id,'synthetic first','model A','','chat');
 await repo.annotate(id,first.turnId,{usage:{input:10,output:4,total:14}});
 await repo.annotate(id,first.turnId,{usage:{input:20,output:5,total:25}});
 await repo.finish(id,first.turnId,'completed','answer');
 now=date(25);
 const second=await repo.begin(id,'synthetic second','model B','','chat');
 await repo.finish(id,second.turnId,'completed','unknown usage');
 const third=await repo.begin(id,'synthetic third','model A','','chat');
 await repo.annotate(id,third.turnId,{usage:{input:0,output:0,total:0}});
 await repo.finish(id,third.turnId,'stopped','','stopped fixture');
 const fourth=await repo.begin(id,'synthetic fourth','','','chat');
 await repo.finish(id,fourth.turnId,'failed','','local fixture');
 const reopened=new ConversationRepository(storage,()=> 'unused');await reopened.load();
 const beforeWrites=writes,beforeReads=reads,before=raw;
 const report=localUsageSummary(reopened.snapshot(),now);
 assert.equal(report.days.length,7);
 assert.deepEqual(report.today,{input:0,output:0,total:0,knownTurns:1,unknownTurns:2});
 assert.deepEqual(report.days[5].totals,{input:30,output:9,total:39,knownTurns:1,unknownTurns:0});
 assert.equal(report.days[0].totals.total,null);
 assert.deepEqual(report.models.map(m=>[m.label,m.totals.total]),[['model A',39],[null,null],['model B',null]]);
 assert.equal(localUsageBarFraction(report.days[5].totals.total,report.days),1);
 assert.ok(!JSON.stringify(report).includes('synthetic'));
 assert.equal(writes,beforeWrites);assert.equal(reads,beforeReads);assert.equal(raw,before);
});

test('local seven-calendar-day window, end date not invented, overflow and invalid/missing usage are unknown',()=>{
 const doc:ConversationDocument={version:1,selectedId:'c',conversations:[{id:'c',title:'fixture',createdAt:1,updatedAt:2,profileId:'',mode:'chat',turns:[]}]};
 const turn=(id:string,startedAt:number,usage?:{input:number;output:number;total:number})=>({id,request:'fixture',reply:'',status:'completed' as const,mode:'chat' as const,modelLabel:'fixture',startedAt,endedAt:date(25),steps:[],notice:'',usage});
 doc.conversations[0].turns=[turn('old',date(18),{input:100,output:0,total:100}),
  turn('edge',date(19,0),{input:1,output:0,total:1}),turn('future',date(26),{input:100,output:0,total:100}),
  turn('one',date(25),{input:Number.MAX_SAFE_INTEGER,output:0,total:Number.MAX_SAFE_INTEGER}),
  turn('two',date(25),{input:1,output:1,total:2}),turn('invalid',date(25),{input:-1,output:0,total:0})];
 const r=localUsageSummary(doc,date(25,23));
 assert.equal(r.days[0].day,19);assert.equal(r.days[0].totals.total,1);
 assert.deepEqual(r.today,{input:null,output:1,total:null,knownTurns:2,unknownTurns:1});
 assert.equal(r.models[0].totals.total,null);assert.equal(r.models[0].totals.knownTurns,3);
});

test('known numeric labels preserve localized output with exact decimal fallback; unknown never becomes zero',()=>{
 const unavailable=(_value:number)=>'';
 for(const count of [0,6,24,30,Number.MAX_SAFE_INTEGER]){
  assert.equal(formatLocalUsageCount(count,unavailable),String(count));
 }
 assert.equal(formatLocalUsageCount(1234,n=>new Intl.NumberFormat('en-US').format(n)),'1,234');
 assert.equal(formatLocalUsageCount(30,()=> '  '),'30');
 assert.equal(formatLocalUsageCount(24,()=>{throw Error('platform formatter unavailable');}),'24');
 let calls=0;
 for(const value of [null,-1,Infinity,NaN,0.4,Number.MAX_SAFE_INTEGER+1]){
  assert.equal(formatLocalUsageCount(value,()=>{calls++;return '0';}),null);
 }
 assert.equal(calls,0);
});

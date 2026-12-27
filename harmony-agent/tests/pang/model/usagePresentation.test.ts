import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import type {ConversationDocument,ChatTurn} from '../../../entry/src/main/ets/core/conversations';
import {localUsageSummary} from '../../../entry/src/main/ets/core/eta/presentation/localUsage';
import {usageChartEntries,hasUsageHistory,selectedUsageEntries,selectedUsageEntryKey} from '../../../entry/src/main/ets/core/pang/model/usagePresentation';
const now=new Date(2026,11,25,16).getTime();
function turn(id:string,daysAgo:number,usage?:ChatTurn['usage']):ChatTurn {
 return {id,request:'fixture',reply:'fixture',status:'completed',mode:'chat',modelLabel:'Example Model',startedAt:new Date(2026,11,25-daysAgo,12).getTime(),steps:[],notice:'',usage};
}
function doc(turns:ChatTurn[]):ConversationDocument {
 return {version:1,selectedId:'c',conversations:[{id:'c',title:'Fixture',createdAt:now,updatedAt:now,profileId:'fixture',mode:'chat',turns}]};
}
test('seven local calendar dates; unknown separate from real zero; exact known totals, no invented cache',()=>{
 const summary=localUsageSummary(doc([turn('unknown',0),turn('real',0,{input:12,output:3,total:15}),turn('zero',1,{input:0,output:0,total:0}),turn('day3',3,{input:24,output:6,total:30})]),now);
 const entries=usageChartEntries(summary);
 assert.equal(entries.length,7);
 assert.deepEqual(entries.slice(-4).map(e=>[e.amount,e.fraction,e.unknown]),[[30,1,false],[null,null,true],[0,0,false],[15,0.5,false]]);
 assert.equal(summary.today.knownTurns,1);assert.equal(summary.today.unknownTurns,1);
 assert.equal(summary.today.input,12);assert.equal(summary.today.output,3);
 assert.equal(summary.models[0].totals.total,45);
 assert.equal(hasUsageHistory(summary),true);
 assert.equal(hasUsageHistory(localUsageSummary(doc([]),now)),false);
 assert.equal(hasUsageHistory(localUsageSummary(doc([turn('unknown-only',0)]),now)),true);
});
test('added Usage labels exactly match fixed Android locale manifest',()=>{
 const manifest=JSON.parse(readFileSync(new URL('./usage-resources.reference',import.meta.url),'utf8'));
 for(const locale of ['base','en_US','zh_Hant']){
  const r=JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+locale+'/element/pang_model_usage_reference_string.json',import.meta.url),'utf8'));
  assert.deepEqual(Object.fromEntries(r.string.map((e:{name:string;value:string})=>[e.name,e.value])),
    Object.fromEntries(Object.entries(manifest.locales[locale]).map(([k,v])=>[k,(v as {value:string}).value])));
 }
});

test('actual read-only ConversationRepository fixture re-reads retained exact numbers without writes',async()=>{
 const {usagePreviewFixture,USAGE_FIXTURE_DATE}=await import('../../../entry/src/main/ets/core/pang/model/usagePreviewFixture');
 const recorded=usagePreviewFixture('recorded'),empty=usagePreviewFixture('empty');
 assert.equal(recorded.readSnapshot(),null);
 await recorded.load();await empty.load();
 const first=recorded.readSnapshot()!,second=recorded.readSnapshot()!;
 assert.deepEqual(second,first);assert.equal(recorded.readCount(),2);assert.equal(recorded.writeCount(),0);assert.equal(recorded.unchanged(),true);
 const s=localUsageSummary(second,USAGE_FIXTURE_DATE);
 assert.deepEqual(s.today,{input:24,output:6,total:30,knownTurns:2,unknownTurns:0});
 assert.deepEqual(s.days.map(d=>d.totals.total),[null,null,null,60,null,0,30]);
 assert.equal(s.days[4].totals.unknownTurns,1);assert.equal(s.days[5].totals.knownTurns,1);
 assert.equal(s.models[0].label,'Example Model');assert.equal(s.models[0].totals.total,90);assert.equal(s.models[0].totals.knownTurns,4);
 assert.equal(s.models[1].label,null);assert.equal(s.models[1].totals.unknownTurns,1);
 assert.equal(hasUsageHistory(localUsageSummary(empty.readSnapshot()!,USAGE_FIXTURE_DATE)),false);
 assert.equal(empty.unchanged(),true);assert.equal(empty.writeCount(),0);
});

test('selected summary key binds exact calendar day, measured zero and known/unknown counts',()=>{
 const summary=localUsageSummary(doc([
   turn('today-a',0,{input:12,output:3,total:15}),turn('today-b',0,{input:12,output:3,total:15}),
   turn('zero',1,{input:0,output:0,total:0}),turn('unknown',2)
 ]),now);
 const [today]=selectedUsageEntries(summary,6),[zero]=selectedUsageEntries(summary,5),[unknown]=selectedUsageEntries(summary,4);
 assert.deepEqual([today.amount,today.day.totals.knownTurns],[30,2]);
 assert.deepEqual([zero.amount,zero.day.totals.knownTurns,zero.day.totals.unknownTurns],[0,1,0]);
 assert.deepEqual([unknown.amount,unknown.day.totals.knownTurns,unknown.day.totals.unknownTurns],[null,0,1]);
 assert.equal(new Set([today,zero,unknown].map(selectedUsageEntryKey)).size,3);
 assert.deepEqual(selectedUsageEntries(summary,-1),[]);assert.deepEqual(selectedUsageEntries(summary,7),[]);
 const [emptySameDay]=selectedUsageEntries(localUsageSummary(doc([]),now),5);
 assert.deepEqual([emptySameDay.amount,emptySameDay.day.totals.knownTurns],[null,0]);
 assert.notEqual(selectedUsageEntryKey(emptySameDay),selectedUsageEntryKey(zero));
 const [twoZero]=selectedUsageEntries(localUsageSummary(doc([turn('zero-a',1,{input:0,output:0,total:0}),turn('zero-b',1,{input:0,output:0,total:0})]),now),5);
 assert.equal(twoZero.amount,0);assert.equal(twoZero.day.totals.knownTurns,2);
 assert.notEqual(selectedUsageEntryKey(twoZero),selectedUsageEntryKey(zero));
});

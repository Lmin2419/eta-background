import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, conversationContext } from '../../../entry/src/main/ets/core/conversations';
import { ConversationDrawerGroup, ConversationSummaryUi, groupForDrawer, PaneDateContext } from '../../../entry/src/main/ets/core/eta/conversationDrawer';
import { projectPangConversationPane, projectPangSidebar } from '../../../entry/src/main/ets/core/pang/chat/conversationPane';

const row=(id:string,updatedAtMillis:number,isPinned=false,isArchived=false):ConversationSummaryUi=>({id,title:id,preview:'',updatedAtMillis,timeLabel:'',isActiveRun:false,runStatus:null,isPinned,isArchived});
const group=(id:string,section:ConversationDrawerGroup['section'],items:ConversationSummaryUi[]):ConversationDrawerGroup=>({id,section,label:'',items});
const ids=(rows:ConversationSummaryUi[])=>rows.map(r=>r.id);
const sectionIds=(value:ReturnType<typeof projectPangConversationPane>)=>ids(value.sections.flatMap(s=>s.items));

test('Android Stage9 available semantics: search and archive are flat, archive never leaks into active, no duplicates or mutation',()=>{
  const groups=[group('pin','Pinned',[row('pin',5,true)]),group('today','Today',[row('today',8),row('tie-b',4)]),
    group('older','Dated',[row('tie-a',4),row('old',3)]),group('archived','Archived',[row('archive-new',9,true,true),row('archive-old',1,false,true)])];
  const before=JSON.stringify(groups);
  const active=projectPangConversationPane(groups,'',false);
  assert.deepEqual(sectionIds(active),['pin','today','tie-b','tie-a','old']);
  assert.equal(active.archiveCount,2);assert.equal(active.showArchiveEntry,true);
  assert.deepEqual(active.sections.map(s=>s.header?.section),['Pinned','Today','Dated']);
  assert.equal(new Set(sectionIds(active)).size,sectionIds(active).length);
  const archive=projectPangConversationPane(groups,'',true);
  assert.deepEqual(sectionIds(archive),['archive-new','archive-old']);assert.equal(archive.sections[0].header,null);
  assert.equal(archive.showArchiveEntry,false);
  for(const showingArchive of [true,false]){
    const search=projectPangConversationPane(groups,'query',showingArchive);
    assert.equal(search.sections.length,1);assert.equal(search.sections[0].header,null);
    assert.deepEqual(sectionIds(search),['archive-new','today','pin','tie-a','tie-b','old','archive-old']);
    assert.equal(search.showArchiveEntry,false);
  }
  assert.equal(JSON.stringify(groups),before);
  assert.deepEqual(projectPangConversationPane([], '', false),{sections:[],archiveCount:0,showArchiveEntry:false});
});

test('PangDrawer quick history uses all unarchived pins and at most eight unarchived recent rows by actual updated time',()=>{
  const groups=[group('pin','Pinned',[row('pin-old',1,true),row('pin-new',100,true)]),
    group('recent','Today',Array.from({length:10},(_,i)=>row('recent'+i,i))),
    group('archive','Archived',[row('archive-pin',999,true,true),row('archive-recent',900,false,true)])];
  const p=projectPangSidebar(groups);
  assert.deepEqual(ids(p.pinned),['pin-new','pin-old']);
  assert.deepEqual(ids(p.recent),['recent9','recent8','recent7','recent6','recent5','recent4','recent3','recent2']);
  assert.equal(p.archiveCount,2);
});

test('real repository archive/restore persists through reopen, full context and selected ID stay intact, search can recover both scopes',async()=>{
  let raw='',seq=0,now=1000;
  const storage={async read(){return raw;},async write(value:string){raw=value;}};
  const repo=new ConversationRepository(storage,()=> 'id-'+ ++seq,()=>now);
  await repo.load();
  const a=await repo.create();const first=await repo.begin(a,'first fixture','model','profile','chat');await repo.finish(a,first.turnId,'completed','shared fixture alpha');
  now=2000;const b=await repo.create();const second=await repo.begin(b,'second fixture','model','profile','chat');await repo.finish(b,second.turnId,'completed','shared fixture beta');
  const selected=repo.selectedId,context=conversationContext(repo.get(a)!);
  await repo.setListFlag(a,'pinned',true);await repo.setListFlag(a,'archived',true);
  const reopened=new ConversationRepository(storage,()=> 'unused',()=>now);
  await reopened.load();
  const date:PaneDateContext={now,locale:'en',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'Yesterday',recentLabel:'Recent',
    formatter:{calendarDate:time=>{const d=new Date(time);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},format:()=>'',mediumDate:()=>''}};
  const groups=(query='')=>groupForDrawer(reopened.list(query).map(c=>row(c.id,c.updatedAt,Boolean(c.pinned),Boolean(c.archived))),date);
  assert.equal(reopened.selectedId,selected);
  assert.deepEqual(sectionIds(projectPangConversationPane(groups(),'',false)),[b]);
  assert.deepEqual(sectionIds(projectPangConversationPane(groups(),'',true)),[a]);
  assert.deepEqual(sectionIds(projectPangConversationPane(groups('shared fixture'),'shared fixture',false)),[b,a]);
  assert.deepEqual(conversationContext(reopened.get(a)!),context);
  await reopened.setListFlag(a,'archived',false);
  const restored=projectPangConversationPane(groups(),'',false);
  assert.equal(restored.archiveCount,0);assert.equal(restored.showArchiveEntry,false);
  assert.deepEqual(sectionIds(restored),[a,b]);
  assert.equal(reopened.get(a)?.pinned,true);
  assert.deepEqual(conversationContext(reopened.get(a)!),context);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import {ConversationRepository, parseConversationDocument, type ConversationDocument} from '../../../entry/src/main/ets/core/conversations';
import {projectHubCards,projectHubChats,projectHubManagementChats,projectHubVisibleRows} from '../../../entry/src/main/ets/core/pang/library/projectHub';
async function fixture(){let raw='',seq=0,now=1,fail=false;const storage={read:async()=>raw,write:async(v:string)=>{if(fail)throw Error('synthetic failure');raw=v;}};const repo=new ConversationRepository(storage,()=>`local-${++seq}`,()=>++now);repo.useEtaEmptyConversationPolicy();await repo.load();async function chat(title:string){const id=await repo.create(),turn=await repo.begin(id,title,'fixture','','chat');await repo.finish(id,turn.turnId,'completed','local reply');return id;}return {repo,chat,storage,fail:(v:boolean)=>{fail=v;}};}
test('real local repository project cards track counts, explicit move, open identity, rename and reload without editing chat content',async()=>{
 const f=await fixture(),p=await f.repo.createLocalProject('Work'),q=await f.repo.createLocalProject('Reading');const a=await f.chat('first synthetic'),b=await f.chat('second synthetic');const before=f.repo.get(a)!;const beforePersisted=parseConversationDocument(await f.storage.read()).conversations.find(c=>c.id===a)!;
 await f.repo.moveLocalConversation(a,p);await f.repo.moveLocalConversation(b,p);
 let cards=projectHubCards(f.repo.snapshot());assert.deepEqual(cards.map(x=>[x.id,x.count]),[[p,2],[q,0]]);assert.deepEqual(cards[0].rows.map(x=>x.id),[b,a]);
 await f.repo.renameLocalProject(p,'work revised');await f.repo.moveLocalConversation(b,q);cards=projectHubCards(f.repo.snapshot());assert.deepEqual(cards.map(x=>[x.name,x.count]),[['work revised',1],['Reading',1]]);
 await f.repo.moveLocalConversation(a,null);
 const reopened=new ConversationRepository(f.storage,()=> 'restart');reopened.useEtaEmptyConversationPolicy();await reopened.load();assert.deepEqual(f.repo.get(a),before);assert.equal(JSON.stringify(reopened.get(a)),JSON.stringify(beforePersisted));assert.equal(projectHubCards(reopened.snapshot())[0].count,0);assert.equal(projectHubCards(reopened.snapshot())[1].rows[0].id,b);
});
test('counts include archived nonempty members but active cards filter archived and empty rows; three newest first and expansion stable',async()=>{
 const f=await fixture(),p=await f.repo.createLocalProject('Local fixture');for(let i=0;i<5;i++){const id=await f.chat('chat '+i);await f.repo.moveLocalConversation(id,p);}
 const document=f.repo.snapshot() as ConversationDocument;document.conversations[0].archived=true;document.conversations.push({...document.conversations[1],id:'empty',turns:[],projectId:p});
 const before=JSON.stringify(document),card=projectHubCards(document)[0];assert.equal(card.count,5);assert.equal(card.rows.length,4);assert.equal(card.rows.some(row=>row.id===document.conversations[0].id),false);assert.equal(projectHubVisibleRows(card,false).length,3);assert.equal(projectHubVisibleRows(card,true).length,4);assert.ok(card.rows[0].updatedAt>=card.rows[1].updatedAt);assert.equal(JSON.stringify(document),before);assert.equal(projectHubChats(document).some(c=>c.id==='empty'),false);
});
test('failed local save does not publish speculative card, nor delete or rewrite old history',async()=>{
 const f=await fixture(),p=await f.repo.createLocalProject('Original');const id=await f.chat('synthetic');await f.repo.moveLocalConversation(id,p);const before=JSON.stringify(f.repo.snapshot());f.fail(true);await assert.rejects(f.repo.renameLocalProject(p,'Changed'));await assert.rejects(f.repo.createLocalProject('New'));assert.equal(JSON.stringify(f.repo.snapshot()),before);assert.equal(projectHubCards(f.repo.snapshot())[0].name,'Original');
});

test('dedicated synthetic Previewer fixture exercises real local storage, same Android sample and move, no fake selection',async()=>{
 const {ProjectHubPreviewFixture}=await import('../../../entry/src/main/ets/core/pang/library/projectHubPreviewFixture');const f=new ProjectHubPreviewFixture();await f.initialize();const first=projectHubCards(f.snapshot()!)[0];assert.equal(first.id,'project-preview-1');assert.equal(first.name,'工作');assert.equal(first.rows[0].id,'project-preview-2');assert.equal(first.rows[0].title,'季度复盘提纲');
 assert.equal(await f.create('fixture project'),true);const newCard=projectHubCards(f.snapshot()!)[1];assert.equal(newCard.id,'project-preview-4');assert.equal(await f.move(first.rows[0].id,newCard.id),true);assert.equal(projectHubCards(f.snapshot()!)[0].count,0);assert.equal(projectHubCards(f.snapshot()!)[1].rows[0].title,'季度复盘提纲');assert.equal(await f.select(first.rows[0].id),true);assert.equal(f.snapshot()!.selectedId,first.rows[0].id);
});

test('blank native plural fallback is exact pinned Android quantity in every app locale',async()=>{
 const {readFileSync}=await import('node:fs');
 for(const lang of ['base','en_US','zh_Hant']){
  const prefix=new URL(`../../../entry/src/main/resources/${lang}/element/`,import.meta.url);
  const plural=JSON.parse(readFileSync(new URL('pang_projects_hub_plural.json',prefix),'utf8')).plural[0].value as {quantity:string;value:string}[];
  const fallback=JSON.parse(readFileSync(new URL('pang_projects_hub_string.json',prefix),'utf8')).string as {name:string;value:string}[];
  const other=plural.find(x=>x.quantity==='other')!.value,one=plural.find(x=>x.quantity==='one')?.value??other;
  assert.equal(fallback.find(x=>x.name==='project_conversation_count_fallback_one')?.value,one);
  assert.equal(fallback.find(x=>x.name==='project_conversation_count_fallback_other')?.value,other);
 }
});

test('archived project member remains counted, explicit local move preserves archive identity and history across durable reopen',async()=>{
 const f=await fixture(),p=await f.repo.createLocalProject('Work'),q=await f.repo.createLocalProject('Reading');
 const a=await f.chat('active synthetic'),b=await f.chat('archived synthetic');
 await f.repo.moveLocalConversation(a,p);await f.repo.moveLocalConversation(b,p);await f.repo.setListFlag(b,'archived',true);
 const before=f.repo.get(b)!;const durableBefore=parseConversationDocument(await f.storage.read()).conversations.find(c=>c.id===b)!;const selected=f.repo.selectedId;assert.equal(before.archived,true);assert.equal(durableBefore.archived,true);
 let cards=projectHubCards(f.repo.snapshot());assert.deepEqual(cards.map(c=>[c.id,c.count,c.rows.map(row=>row.id)]),[[p,2,[a]],[q,0,[]]]);
 f.fail(true);const beforeFailure=JSON.stringify(f.repo.snapshot()),rawBeforeFailure=await f.storage.read();
 await assert.rejects(f.repo.moveLocalConversation(b,q));assert.equal(JSON.stringify(f.repo.snapshot()),beforeFailure);assert.equal(await f.storage.read(),rawBeforeFailure);
 f.fail(false);await f.repo.moveLocalConversation(b,q);
 cards=projectHubCards(f.repo.snapshot());assert.deepEqual(cards.map(c=>[c.id,c.count,c.rows.map(row=>row.id)]),[[p,1,[a]],[q,1,[]]]);
 const after=f.repo.get(b)!;assert.deepEqual(after,{...before,projectId:q});assert.equal(after.archived,true);assert.equal(f.repo.selectedId,selected);
 const durableAfter=parseConversationDocument(await f.storage.read()).conversations.find(c=>c.id===b)!;assert.deepEqual(durableAfter,{...durableBefore,projectId:q});
 assert.equal(projectHubChats(f.repo.snapshot()).some(row=>row.id===b),false);
 const reopened=new ConversationRepository(f.storage,()=> 'restart');reopened.useEtaEmptyConversationPolicy();await reopened.load();
 // Repository.get() returns a JSON clone; the parser includes undefined optional
 // usage fields. Compare the complete durable JSON value, not undefined keys.
 assert.deepEqual(reopened.get(b),JSON.parse(JSON.stringify(durableAfter)));assert.equal(reopened.selectedId,selected);
 assert.deepEqual(projectHubCards(reopened.snapshot()).map(c=>[c.id,c.count,c.rows.map(r=>r.id)]),[[p,1,[a]],[q,1,[]]]);
 // Remove from project is a membership update, not conversation deletion.
 const beforeRemove=reopened.get(b)!;const {projectId:assigned,...remaining}=beforeRemove;assert.equal(assigned,q);assert.equal(remaining.archived,true);
 const otherBefore=reopened.snapshot().conversations.filter(c=>c.id!==b);
 await reopened.moveLocalConversation(b,null);
 assert.deepEqual(reopened.get(b),remaining);assert.equal(reopened.selectedId,selected);
 assert.deepEqual(reopened.snapshot().conversations.filter(c=>c.id!==b),otherBefore);
 const removedDurable=parseConversationDocument(await f.storage.read()).conversations.find(c=>c.id===b)!;
 const {projectId:durableAssigned,...durableRemaining}=durableAfter;assert.equal(durableAssigned,q);assert.deepEqual(removedDurable,durableRemaining);
 const reopenedAgain=new ConversationRepository(f.storage,()=> 'restart-again');reopenedAgain.useEtaEmptyConversationPolicy();await reopenedAgain.load();
 assert.deepEqual(reopenedAgain.get(b),JSON.parse(JSON.stringify(removedDurable)));assert.equal(reopenedAgain.selectedId,selected);
 assert.deepEqual(projectHubCards(reopenedAgain.snapshot()).map(c=>[c.id,c.count,c.rows.map(r=>r.id)]),[[p,1,[a]],[q,0,[]]]);
 assert.equal(projectHubChats(reopenedAgain.snapshot()).some(r=>r.id===b),false);
 assert.deepEqual(projectHubManagementChats(reopenedAgain.snapshot()).find(r=>r.id===b),{id:b,title:beforeRemove.title,projectId:null,updatedAt:beforeRemove.updatedAt,running:false,archived:true});
});
test('running project member cannot move; active card and durable old record stay unchanged',async()=>{
 const f=await fixture(),p=await f.repo.createLocalProject('Work'),q=await f.repo.createLocalProject('Reading');
 const id=await f.chat('running synthetic');await f.repo.moveLocalConversation(id,p);
 await f.repo.begin(id,'ongoing synthetic','fixture','','chat');
 const before=JSON.stringify(f.repo.snapshot()),raw=await f.storage.read();
 await assert.rejects(f.repo.moveLocalConversation(id,q));
 assert.equal(JSON.stringify(f.repo.snapshot()),before);assert.equal(await f.storage.read(),raw);
 const cards=projectHubCards(f.repo.snapshot());assert.deepEqual(cards.map(c=>[c.id,c.count]),[[p,1],[q,0]]);assert.equal(cards[0].rows[0].running,true);
});

test('separate actual preview fixture exposes archived management and real A to B selection, not navigation',async()=>{
 const {ProjectHubArchivePreviewFixture}=await import('../../../entry/src/main/ets/core/pang/library/projectHubArchivePreviewFixture');
 const f=new ProjectHubArchivePreviewFixture();await f.initialize();
 const p='archive-preview-1',q='archive-preview-2',a='archive-preview-3',b='archive-preview-5';
 const initial=f.snapshot()!;assert.equal(initial.selectedId,a);
 assert.deepEqual(projectHubCards(initial).map(c=>[c.id,c.count,c.rows.map(r=>r.id)]),[[p,2,[a]],[q,0,[]]]);
 const initialB=initial.conversations.find(c=>c.id===b)!;assert.equal(initialB.archived,true);
 let management=projectHubManagementChats(initial);assert.equal(management.length,2);
 assert.deepEqual(management.find(r=>r.id===b),{id:b,title:'archived synthetic',projectId:p,updatedAt:initialB.updatedAt,running:false,archived:true});
 assert.equal(await f.move(b,q),true);const moved=f.snapshot()!;assert.equal(moved.selectedId,a);
 assert.deepEqual(moved.conversations.find(c=>c.id===b),{...initialB,projectId:q});
 assert.deepEqual(projectHubCards(moved).map(c=>[c.id,c.count,c.rows.map(r=>r.id)]),[[p,1,[a]],[q,1,[]]]);
 management=projectHubManagementChats(moved);assert.equal(management.find(r=>r.id===b)?.archived,true);assert.equal(management.find(r=>r.id===b)?.projectId,q);
 assert.equal(await f.select(b),true);const selected=f.snapshot()!;assert.equal(selected.selectedId,b);assert.deepEqual(selected.conversations,moved.conversations);
 assert.equal(projectHubChats(selected).some(r=>r.id===b),false);
 const selectedB=selected.conversations.find(c=>c.id===b)!;
 const {projectId:assigned,...remaining}=selectedB;assert.equal(assigned,q);assert.equal(remaining.archived,true);
 assert.equal(await f.move(b,null),true);const removed=f.snapshot()!;assert.equal(removed.selectedId,b);
 assert.deepEqual(removed.conversations.find(c=>c.id===b),remaining);
 assert.deepEqual(removed.conversations.filter(c=>c.id!==b),selected.conversations.filter(c=>c.id!==b));
 assert.deepEqual(projectHubCards(removed).map(c=>[c.id,c.count,c.rows.map(r=>r.id)]),[[p,1,[a]],[q,0,[]]]);
 assert.equal(projectHubChats(removed).some(r=>r.id===b),false);
 assert.deepEqual(projectHubManagementChats(removed).find(r=>r.id===b),{id:b,title:selectedB.title,projectId:null,updatedAt:selectedB.updatedAt,running:false,archived:true});
});

test('confirmed project-only deletion preserves active, archived, selected draft and all other conversation fields across reopen',async()=>{
 const {localProjectDeletionTarget}=await import('../../../entry/src/main/ets/core/eta/presentation/localProjects');
 const f=await fixture(),p=await f.repo.createLocalProject('Work'),q=await f.repo.createLocalProject('Reading');
 const a=await f.chat('active original'),b=await f.chat('archived original'),other=await f.chat('other original');
 await f.repo.moveLocalConversation(a,p);await f.repo.moveLocalConversation(b,p);await f.repo.setListFlag(b,'archived',true);await f.repo.moveLocalConversation(other,q);
 const draft=await f.repo.createInLocalProject(p);
 const before=f.repo.snapshot(),raw=await f.storage.read(),target=localProjectDeletionTarget(before,p)!;
 assert.deepEqual(target.memberIds,[a,b,draft].sort());assert.equal(target.count,2);
 await assert.rejects(f.repo.deleteLocalProject(target,false));assert.equal(await f.storage.read(),raw);
 const expected=before.conversations.map(c=>{
   if(c.projectId!==p)return c;
   const {projectId,...rest}=c;assert.equal(projectId,p);return rest;
 });
 await f.repo.deleteLocalProject(target,true);
 assert.deepEqual(f.repo.snapshot().conversations,expected);
 assert.equal(f.repo.selectedId,draft);assert.equal(f.repo.get(b)?.archived,true);
 assert.deepEqual(f.repo.snapshot().projects,before.projects?.filter(project=>project.id!==p));
 const reopened=new ConversationRepository(f.storage,()=> 'restart');reopened.useEtaEmptyConversationPolicy();await reopened.load();
 const expectedDurable=parseConversationDocument(raw).conversations.map(c=>{
   if(c.projectId!==p)return c;
   const {projectId,...rest}=c;assert.equal(projectId,p);return rest;
 });
 assert.deepEqual(parseConversationDocument(await f.storage.read()).conversations,expectedDurable);
 assert.deepEqual(reopened.snapshot().conversations,JSON.parse(JSON.stringify(expectedDurable)));
 assert.equal(reopened.get(other)?.projectId,q);assert.equal(reopened.get(b)?.archived,true);
 assert.deepEqual(reopened.snapshot().projects,before.projects?.filter(project=>project.id!==p));
});

test('a project deletion confirmation cannot be reused after name/member change, while running or on failed persistence',async()=>{
 const {localProjectDeletionTarget}=await import('../../../entry/src/main/ets/core/eta/presentation/localProjects');
 const f=await fixture(),p=await f.repo.createLocalProject('Work'),a=await f.chat('first original'),b=await f.chat('second original');
 await f.repo.moveLocalConversation(a,p);
 const named=localProjectDeletionTarget(f.repo.snapshot(),p)!;
 await f.repo.renameLocalProject(p,'Revised');
 const renamed=localProjectDeletionTarget(f.repo.snapshot(),p)!;
 await f.repo.moveLocalConversation(a,null);await f.repo.moveLocalConversation(b,p);
 // Same number, different identity: must require a fresh explicit confirmation.
 const replaced=localProjectDeletionTarget(f.repo.snapshot(),p)!;
 assert.equal(renamed.count,replaced.count);assert.notDeepEqual(renamed.memberIds,replaced.memberIds);
 const raw=await f.storage.read(),before=f.repo.snapshot();
 await assert.rejects(f.repo.deleteLocalProject(named,true));
 await assert.rejects(f.repo.deleteLocalProject(renamed,true));
 f.fail(true);await assert.rejects(f.repo.deleteLocalProject(replaced,true));
 assert.deepEqual(f.repo.snapshot(),before);assert.equal(await f.storage.read(),raw);
 f.fail(false);await f.repo.begin(b,'ongoing','fixture','','chat');
 const running=localProjectDeletionTarget(f.repo.snapshot(),p)!;
 const rawRunning=await f.storage.read();
 await assert.rejects(f.repo.deleteLocalProject(running,true));
 assert.equal(await f.storage.read(),rawRunning);
});

test('confirmed project deletion keeps even previously persisted empty members and their selected identity',async()=>{
 const {localProjectDeletionTarget}=await import('../../../entry/src/main/ets/core/eta/presentation/localProjects');
 const f=await fixture(),p=await f.repo.createLocalProject('Work'),a=await f.chat('original');
 await f.repo.moveLocalConversation(a,p);
 const doc=parseConversationDocument(await f.storage.read()),old=doc.conversations[0];
 doc.conversations.push({...old,id:'retained-empty',title:'Retained empty',turns:[],projectId:p});doc.selectedId='retained-empty';
 await f.storage.write(JSON.stringify(doc));
 const reopened=new ConversationRepository(f.storage,()=> 'unused');reopened.useEtaEmptyConversationPolicy();await reopened.load();
 const target=localProjectDeletionTarget(reopened.snapshot(),p)!;assert.equal(target.count,1);assert.equal(target.memberIds.length,2);
 await reopened.deleteLocalProject(target,true);
 const after=parseConversationDocument(await f.storage.read());
 assert.equal(after.selectedId,'retained-empty');assert.deepEqual(after.conversations.map(c=>c.id),doc.conversations.map(c=>c.id));
 for(const oldConversation of doc.conversations){
   const {projectId,...expected}=oldConversation;assert.equal(projectId,p);
   assert.deepEqual(after.conversations.find(c=>c.id===expected.id),expected);
 }
});

test('explicit project up/down swaps adjacent persisted array order only and keeps complete local documents',async()=>{
 const {localProjectOrderTarget,projectOrderAfterMove}=await import('../../../entry/src/main/ets/core/eta/presentation/localProjects');
 const f=await fixture(),p=await f.repo.createLocalProject('First'),q=await f.repo.createLocalProject('Second'),r=await f.repo.createLocalProject('Third');
 const a=await f.chat('first project chat'),b=await f.chat('archived project chat');
 await f.repo.moveLocalConversation(a,p);await f.repo.moveLocalConversation(b,q);await f.repo.setListFlag(b,'archived',true);
 const draft=await f.repo.createInLocalProject(r);
 const before=f.repo.snapshot(),rawBefore=parseConversationDocument(await f.storage.read());
 const first=localProjectOrderTarget(before,p)!;
 assert.equal(projectOrderAfterMove(first,-1),null);
 assert.deepEqual(projectOrderAfterMove(first,1),[q,p,r]);
 await f.repo.reorderLocalProject(first,1);
 const after=f.repo.snapshot();
 assert.deepEqual(projectHubCards(after).map(card=>card.id),[q,p,r]);
 assert.deepEqual(after.conversations,before.conversations);
 assert.deepEqual(after.projects,[before.projects![1],before.projects![0],before.projects![2]]);
 assert.equal(f.repo.selectedId,draft);
 const middle=localProjectOrderTarget(after,p)!;assert.deepEqual(projectOrderAfterMove(middle,-1),[p,q,r]);
 await f.repo.reorderLocalProject(middle,-1);
 assert.deepEqual(f.repo.snapshot(),before);
 const next=localProjectOrderTarget(f.repo.snapshot(),p)!;
 await f.repo.reorderLocalProject(next,1);
 const reopened=new ConversationRepository(f.storage,()=> 'unused');reopened.useEtaEmptyConversationPolicy();await reopened.load();
 assert.deepEqual(projectHubCards(reopened.snapshot()).map(card=>card.id),[q,p,r]);
 const durable=parseConversationDocument(await f.storage.read());
 assert.deepEqual(durable.conversations,rawBefore.conversations);
 assert.equal(durable.selectedId,rawBefore.selectedId);
 assert.deepEqual(durable.projects,[rawBefore.projects![1],rawBefore.projects![0],rawBefore.projects![2]]);
});

test('project order rejects stale identity or neighbour order, invalid boundaries and write failure without changing old project fields',async()=>{
 const {localProjectOrderTarget}=await import('../../../entry/src/main/ets/core/eta/presentation/localProjects');
 const f=await fixture(),p=await f.repo.createLocalProject('First'),q=await f.repo.createLocalProject('Second'),r=await f.repo.createLocalProject('Third');
 const first=localProjectOrderTarget(f.repo.snapshot(),p)!;
 await f.repo.reorderLocalProject(localProjectOrderTarget(f.repo.snapshot(),q)!,1); // q and r change positions while p stays first.
 const changed=f.repo.snapshot(),raw=await f.storage.read();
 await assert.rejects(f.repo.reorderLocalProject(first,1)); // stale neighbour, same count and p index
 const next=localProjectOrderTarget(changed,p)!;
 await assert.rejects(f.repo.reorderLocalProject(next,-1));
 await assert.rejects(f.repo.reorderLocalProject(next,2 as 1));
 await assert.rejects(f.repo.reorderLocalProject(localProjectOrderTarget(changed,q)!,1));
 f.fail(true);await assert.rejects(f.repo.reorderLocalProject(next,1));f.fail(false);
 assert.deepEqual(f.repo.snapshot(),changed);assert.equal(await f.storage.read(),raw);
 await f.repo.renameLocalProject(p,'First renamed');
 const renamed=f.repo.snapshot(),renamedRaw=await f.storage.read();
 await assert.rejects(f.repo.reorderLocalProject(next,1));
 assert.deepEqual(f.repo.snapshot(),renamed);assert.equal(await f.storage.read(),renamedRaw);
 assert.deepEqual(projectHubCards(renamed).map(card=>card.id),[p,r,q]);
});

test('project reorder preserves a previously durable empty import and selected ID as well as archived members',async()=>{
 const {localProjectOrderTarget}=await import('../../../entry/src/main/ets/core/eta/presentation/localProjects');
 const f=await fixture(),p=await f.repo.createLocalProject('First'),q=await f.repo.createLocalProject('Second'),a=await f.chat('Retained chat');
 await f.repo.moveLocalConversation(a,p);await f.repo.setListFlag(a,'archived',true);
 const doc=parseConversationDocument(await f.storage.read()),source=doc.conversations[0];
 doc.conversations.push({...source,id:'retained-empty',title:'Retained empty',turns:[],projectId:q});doc.selectedId='retained-empty';
 await f.storage.write(JSON.stringify(doc));
 const reopened=new ConversationRepository(f.storage,()=> 'unused');reopened.useEtaEmptyConversationPolicy();await reopened.load();
 await reopened.reorderLocalProject(localProjectOrderTarget(reopened.snapshot(),q)!,-1);
 const durable=parseConversationDocument(await f.storage.read());
 assert.deepEqual(durable.conversations,doc.conversations);assert.equal(durable.selectedId,'retained-empty');
 assert.deepEqual(durable.projects,[doc.projects![1],doc.projects![0]]);
});
test('project header follows the saved directory, preserves count and does not expose guide text',async()=>{
 const f=await fixture(),garden='file://docs/Projects/Garden';
 const project=await f.repo.createLocalProject('Garden','private',garden);
 const chat=await f.chat('question');
 await f.repo.moveLocalConversation(chat,project);
 const saved=new ConversationRepository(f.storage,()=> 'restart');
 saved.useEtaEmptyConversationPolicy();await saved.load();
 const card=projectHubCards(saved.snapshot())[0];
 assert.equal(card.directory,garden);assert.equal(card.count,1);
 assert.equal(card.rows[0].updatedAt,saved.get(chat)?.updatedAt);
 assert.equal(JSON.stringify(card).includes('private'),false);
 await saved.renameLocalProject(project,'Garden','private','');
 const unlinked=projectHubCards(saved.snapshot())[0];
 assert.equal(unlinked.directory,undefined);assert.equal(unlinked.count,1);
});

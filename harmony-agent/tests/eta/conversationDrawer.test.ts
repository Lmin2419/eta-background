// Ported behavior boundaries from ConversationPanePanel.kt / AgentConversationStoreTest.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Store cases below translate the 0.9 adapter seam, not Android Room execution.
import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository, conversationContext } from '../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../entry/src/main/ets/core/profiles';
import { groupForDrawer, conversationCaseFold, messageMatchesQuery, messagePage, boundedConversationPreview, PaneDateContext, ConversationSummaryUi } from '../../entry/src/main/ets/core/eta/conversationDrawer';
import { queuedMessage, emptyChatState, agentMessage, userMessage, noticeMessage } from '../../entry/src/main/ets/core/eta/model/conversation';
import { ExportLabels } from '../../entry/src/main/ets/core/eta/conversationMarkdownExporter';
class Storage {raw='';fail=false;async read(){return this.raw;}async write(raw:string){if(this.fail)throw Error('disk full');this.raw=raw;}}
const labels:ExportLabels={user:'User',assistant:'Assistant',thinking:'Thinking',toolLineFormat:'%s %s',toolsLineFormat:'%s',argumentsFormat:'%s',resultFormat:'%s',imagesFormat:'%d',toolStatusRunning:'Running',toolStatusSuccess:'Success',toolStatusFailed:'Failed',toolStatusUnknown:'Unknown',noticeStopped:'Stopped',noticeEmptyResult:'Empty',noticeModelRetry:'Retry',noticeRuntimeFailed:'Failed',noticeInterrupted:'Interrupted'};
function dateContext():PaneDateContext{return {now:Date.UTC(2026,9,31),locale:'en-US',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'Yesterday',recentLabel:'Recent',formatter:{calendarDate:t=>{const d=new Date(t);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},format:()=> 'label',mediumDate:()=> 'date'}};}
async function fixture(){const storage=new Storage(),drafts=new DraftRepository(new Storage()),profiles=new ProfileRepository(new Storage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},()=> 'profile');await profiles.load();let n=0;let c:FoundationController;
 const chats=new ConversationRepository(storage,()=>String(++n),Date.now,()=>c?.changed(),2);const exports:{name:string;text:string}[]=[];
 c=new FoundationController({chats,profiles,drafts,uuid:()=>String(++n),load:async()=>{await chats.load();await drafts.load();},transport:()=>({post:async()=>{throw Error('no network');},cancel:()=>{}}),paneDate:dateContext,exportLabels:()=>labels,exportMarkdown:async(name,text)=>{exports.push({name,text});return true;}});await c.initialize();return {c,chats,storage,exports};}
async function turn(chats:ConversationRepository,id:string,request:string,reply:string){const t=await chats.begin(id,request,'model','profile','chat');await chats.finish(id,t.turnId,'completed',reply);}
test('drawer groups adjacent dates in source order; active runs count as Today without merging nonadjacent groups',()=>{
 const make=(id:string,time:number,active=false,pinned=false):ConversationSummaryUi=>({id,title:id,preview:'',updatedAtMillis:time,timeLabel:'Yesterday',isActiveRun:active,runStatus:null,isPinned:pinned});
 const context=dateContext(),now=context.now;
 const result=groupForDrawer([make('pin',now-86400000,false,true),make('today',now),make('old',now-86400000),make('running',now-172800000,true),make('yesterday',now-86400000)],context);
 assert.deepEqual(result.map(g=>g.section),['Pinned','Today','Dated','Today','Dated']);assert.deepEqual(result.flatMap(g=>g.items.map(i=>i.id)),['pin','today','old','running','yesterday']);
});
test('logic: loadKeepsDatabaseEmptyUntilFirstMessageIsSent',async()=>{const f=await fixture();assert.deepEqual(JSON.parse(f.storage.raw).conversations,[]);assert.deepEqual(f.c.snapshot().conversations,[]);await f.c.flush();});
test('logic: creatingConversationKeepsEmptyStateOutOfHistoryAndDatabase',async()=>{const f=await fixture();f.c.draft('not submitted');await f.c.newConversation();assert.equal(f.c.snapshot().conversations.length,0);assert.equal(JSON.parse(f.storage.raw).conversations.length,0);await f.c.flush();});
test('logic: conversationModelBindingRoundTripsAndChangeAloneIsPersisted',async()=>{const f=await fixture(),id=f.c.snapshot().chat.id;await turn(f.chats,id,'hello','world');await f.chats.preferences(id,'p','chat','model-x');await f.chats.preferences(id,'p','chat','model-y');const restored=new ConversationRepository(f.storage,()=> 'new');await restored.load();assert.equal(restored.get(id)?.preferredModel,'model-y');await f.c.flush();});
test('logic: searchFindsUnloadedChunkBoundariesAndTreatsSqlWildcardsLiterally',()=>{
 const message=agentMessage('literal','x'.repeat(16381)+'跨越边界 100%_done');for(const query of ['跨越边界','%_','DONE'])assert.equal(messageMatchesQuery(message,query),true);for(const query of ['eta:chunks','[]'])assert.equal(messageMatchesQuery(message,query),false);
});
test('logic: searchRetainsUnicodeCaseFoldingAndQueriesSpanningManyChunks',()=>{
 assert.equal(messageMatchesQuery(agentMessage('unicode','äpfel'),'ÄPFEL'),true);const query='开始'+'a'.repeat(60000)+'结束';assert.equal(messageMatchesQuery(agentMessage('large','前缀'+query+' 后缀'),query),true);assert.equal(messageMatchesQuery(agentMessage('fold','İKſ'),'iks'),true);assert.notEqual(conversationCaseFold('ß'),conversationCaseFold('ss'));
});
test('logic: searchIncludesMatchingLocalizedNoticeCodesFromEarlierMessages',()=>{assert.equal(messageMatchesQuery(noticeMessage('old','Interrupted'),'已中断',['Interrupted']),true);assert.equal(messageMatchesQuery(agentMessage('new','新的回答'),'已中断',['Interrupted']),false);});
test('logic: initialLoadKeepsOnlyTheSelectedMessageWindowAndEarlierPagesRemainComplete',()=>{
 const messages=[userMessage('long','x'.repeat(20000)),...Array.from({length:130},(_,i)=>agentMessage(String(i),'assistant-'+i))];const recent=messagePage(messages);assert.equal(recent.messages.length,128);assert.equal(recent.startIndex,3);assert.equal(recent.hasEarlierMessages,true);const earlier=messagePage(messages,recent.startIndex);assert.equal(earlier.startIndex,0);assert.deepEqual([...earlier.messages,...recent.messages],messages);
});
test('logic: unopenedConversationOnlyReadsItsBoundedPreview',()=>{
 const state=emptyChatState();state.messages=[agentMessage('last','内容'.repeat(20000))];const preview=boundedConversationPreview(state);assert.equal(preview.isConversationLoaded,false);assert.equal(preview.history.length,0);assert.equal(preview.journal.length,0);assert.equal((preview.messages[0] as {content:string}).content.length,256);
});
test('logic: savingEmptySnapshotClearsPreviouslyPersistedConversations',async()=>{const f=await fixture(),id=f.c.snapshot().chat.id;await turn(f.chats,id,'hello','world');f.c.requestPaneMutation(id,'delete');await f.c.confirmPaneMutation();assert.equal(JSON.parse(f.storage.raw).conversations.length,0);assert.equal(f.c.snapshot().conversations.length,0);await f.c.flush();});
test('export includes all history independent of the 128-message visible window; no request is sent',async()=>{
 const f=await fixture(),id=f.c.snapshot().chat.id;for(let i=0;i<70;i++)await turn(f.chats,id,'question-'+i,'answer-'+i);await f.c.exportConversation(id);assert.equal(f.exports.length,1);assert.match(f.exports[0].text,/question-0/);assert.match(f.exports[0].text,/answer-69/);assert.match(f.exports[0].name,/\.md$/);await f.c.flush();
});
test('rename dialog owns its draft and a failed save retains original title',async()=>{
 const f=await fixture(),id=f.c.snapshot().chat.id;await turn(f.chats,id,'hello','world');f.c.requestPaneMutation(id,'rename');f.c.paneRenameInput('renamed');f.storage.fail=true;await f.c.confirmPaneMutation();assert.notEqual(f.chats.get(id)?.title,'renamed');assert.equal(f.c.snapshot().paneMutation?.input,'renamed');f.storage.fail=false;await f.c.confirmPaneMutation();assert.equal(f.chats.get(id)?.title,'renamed');assert.equal(f.c.snapshot().paneMutation,null);await f.c.flush();
});

test('explicit pin and archive group actual persisted local conversations without hiding recovery or changing context',async()=>{
 const f=await fixture(),a=f.c.snapshot().chat.id;
 await turn(f.chats,a,'first fixture','first answer');
 await f.chats.rename(a,'Fixture A');
 await f.c.newConversation();const b=f.c.snapshot().chat.id;
 await turn(f.chats,b,'second fixture','second answer');
 await f.chats.rename(b,'Fixture B');
 const initial=f.chats.get(a)!;const selected=f.chats.selectedId;
 const context=conversationContext(initial);
 assert.equal(await f.c.setConversationListFlag(a,'pinned',true),true);
 assert.equal(f.c.snapshot().paneGroups[0].section,'Pinned');
 assert.equal(f.c.snapshot().paneGroups[0].items[0].id,a);
 assert.equal(await f.c.setConversationListFlag(a,'archived',true),true);
 const groups=f.c.snapshot().paneGroups;
 assert.equal(groups[groups.length-1].section,'Archived');
 assert.equal(groups[groups.length-1].items[0].id,a);
 assert.deepEqual(f.chats.list('','archived').map(row=>row.id),[a]);
 assert.deepEqual(f.chats.list('','active').map(row=>row.id),[b]);
 f.c.searchConversations('Fixture A');
 assert.deepEqual(f.c.snapshot().paneGroups.map(group=>group.section),['Archived']);
 f.c.searchConversations('');
 assert.equal(f.chats.selectedId,selected);
 assert.deepEqual(conversationContext(f.chats.get(a)!),context);
 assert.deepEqual({...f.chats.get(a),pinned:undefined,archived:undefined},{...initial,pinned:undefined,archived:undefined});
 const restored=new ConversationRepository(f.storage,()=> 'unused');await restored.load();
 assert.equal(restored.get(a)?.archived,true);assert.equal(restored.get(a)?.pinned,true);
 assert.deepEqual(restored.list().map(row=>row.id),[b,a]);
 await restored.setListFlag(a,'archived',false);
 assert.deepEqual(restored.list().map(row=>row.id),[a,b]);
 await restored.setListFlag(a,'pinned',false);
 assert.equal(restored.get(a)?.pinned,undefined);assert.equal(restored.get(a)?.archived,undefined);
 assert.deepEqual(conversationContext(restored.get(a)!),context);
 await f.c.flush();
});

test('list metadata failed durable write rolls back, empty/running conversations cannot be archived',async()=>{
 const f=await fixture(),id=f.c.snapshot().chat.id;
 await assert.rejects(()=>f.chats.setListFlag(id,'archived',true));
 await turn(f.chats,id,'fixture','response');
 const before=f.chats.snapshot(),raw=f.storage.raw;
 f.storage.fail=true;
 assert.equal(await f.c.setConversationListFlag(id,'pinned',true),false);
 assert.deepEqual(f.chats.snapshot(),before);assert.equal(f.storage.raw,raw);
 assert.equal(f.c.snapshot().paneGroups.some(g=>g.section==='Pinned'),false);
 f.storage.fail=false;
 const next=await f.chats.begin(id,'again','model','profile','chat');
 await assert.rejects(()=>f.chats.setListFlag(id,'archived',true));
 await f.chats.finish(id,next.turnId,'completed','reply');
 assert.equal(await f.c.setConversationListFlag(id,'archived',true),true);
 const valid=f.storage.raw;
 const broken=JSON.parse(valid);broken.conversations[0].archived='yes';f.storage.raw=JSON.stringify(broken);
 const restored=new ConversationRepository(f.storage,()=> 'unused');
 await assert.rejects(()=>restored.load());
 assert.equal(f.storage.raw,JSON.stringify(broken));
 f.storage.raw=valid;await f.c.flush();
});

test('local Markdown export distinguishes unavailable, picker cancellation, failure and saved snapshot',async()=>{
 const f=await fixture(),id=f.c.snapshot().chat.id;await turn(f.chats,id,'fixture one','fixture answer');
 const before=f.chats.snapshot();
 const original=f.c.ports.exportMarkdown;
 f.c.ports.exportMarkdown=undefined;assert.equal(f.c.canExportConversation(),false);
 assert.equal(await f.c.exportConversation(id),'unavailable');
 f.c.ports.exportMarkdown=async()=>false;assert.equal(f.c.canExportConversation(),true);
 assert.equal(await f.c.exportConversation(id),'cancelled');
 f.c.ports.exportMarkdown=async()=>{throw Error('fixture export failed');};
 assert.equal(await f.c.exportConversation(id),'failed');
 f.c.ports.exportMarkdown=original;assert.equal(await f.c.exportConversation(id),'saved');
 assert.equal(f.exports.length,1);assert.match(f.exports[0].text,/fixture answer/);assert.deepEqual(f.chats.snapshot(),before);
 await f.c.flush();
});

test('failed conversation deletion keeps the confirmation, draft and queue until retry commits',async()=>{
 const f=await fixture(),id=f.c.snapshot().chat.id, drafts=f.c.ports.drafts;
 await turn(f.chats,id,'keep while pending','stored answer');
 const neighbor=await f.chats.create('profile','chat');
 await turn(f.chats,neighbor,'neighbor','untouched');
 drafts.setMessage(id,'keep my edit',23);
 drafts.setMessage(neighbor,'other draft');
 drafts.setQueue(id,[queuedMessage('queue-pending','queued text')]);
 await drafts.flush();
 f.c.requestPaneMutation(id,'delete');
 f.storage.fail=true;
 await f.c.confirmPaneMutation();
 assert.equal(f.c.snapshot().paneMutation?.id,id);
 assert.equal(f.chats.get(id)?.turns.length,1);
 assert.equal(drafts.message(id).text,'keep my edit');
 assert.equal(drafts.queue(id)[0].content,'queued text');
 f.storage.fail=false;
 await f.c.confirmPaneMutation();
 assert.equal(f.c.snapshot().paneMutation,null);
 assert.equal(f.chats.get(id),undefined);
 assert.equal(drafts.editors().some(x=>x.id===id),false);
 assert.deepEqual(drafts.queue(id),[]);
 assert.equal(drafts.message(neighbor).text,'other draft');
 assert.equal(f.chats.get(neighbor)?.turns.length,1);
});

test('deleting a draft removes its saved viewport, attachment references and queue only for the chosen conversation',async()=>{
 const storage=new Storage(),d=new DraftRepository(storage);
 await d.load();
 d.setMessage('first','temporary draft',88);
 d.setViewport('first',88,false);
 d.setAttachments('first',['file-1']);
 d.setMessage('other','retain this draft',33);
 d.setQueue('first',[queuedMessage('queue-first','unsent')]);
 d.setQueue('other',[queuedMessage('queue-next','another')]);
 await d.flush();
 assert.equal(d.forgetConversation('first'),true);
 assert.equal(d.forgetConversation('first'),false);
 await d.flush();
 const loaded=new DraftRepository(storage);
 await loaded.load();
 assert.equal(loaded.editors().some(x=>x.id==='first'),false);
 assert.deepEqual(loaded.queue('first'),[]);
 assert.equal(loaded.message('other').text,'retain this draft');
 assert.equal(loaded.queue('other')[0].content,'another');
});

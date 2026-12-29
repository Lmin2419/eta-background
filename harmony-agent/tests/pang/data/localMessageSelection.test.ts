import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository,Conversation,ChatTurn } from '../../../entry/src/main/ets/core/conversations';
import { foundationChatMessages } from '../../../entry/src/main/ets/core/eta/foundationChatMessages';
import { LocalMessageSelection,LocalMessageSelectionContext } from '../../../entry/src/main/ets/core/pang/data/localMessageSelection';
import { projectSelectedLongImageText } from '../../../entry/src/main/ets/core/pang/data/selectedLongImageText';
import { LONG_IMAGE_MAX_BLOCKS,LONG_IMAGE_MAX_CHARS } from '../../../entry/src/main/ets/core/pang/data/longImageMemoryLayout';
async function fixture(){let raw='';let writes=0,i=0,now=1000;const storage={read:async()=>raw,write:async(v:string)=>{raw=v;writes++;}};
 const repo=new ConversationRepository(storage,()=>String(++i),()=>++now);await repo.load();const id=await repo.create('synthetic-profile','chat');
 let t=await repo.begin(id,'First own question','synthetic-hidden-model','synthetic-profile','chat','first');await repo.finish(id,t.turnId,'completed','First own answer');
 t=await repo.begin(id,'Second own question','synthetic-hidden-model','synthetic-profile','chat','second');await repo.finish(id,t.turnId,'completed','Second own answer');
 const resumed=new ConversationRepository(storage,()=>String(++i),()=>++now);await resumed.load();
 return {conversation:resumed.get(id)!,writes:()=>writes};}
function rows(c:Conversation){return c.turns.map(t=>({id:t.id,request:t.request,reply:t.reply,reasoning:t.reasoning??'',model:t.modelLabel,status:t.status,notice:t.notice,active:t.status==='running',resultStatus:t.status}));}
function context(c:Conversation,patch:Partial<LocalMessageSelectionContext>={}):LocalMessageSelectionContext{
 return {conversation:c,selectedConversationId:c.id,visibleMessages:foundationChatMessages(rows(c)),ready:true,busy:false,active:false,editing:false,mutationPending:false,visible:true,actionsEnabled:true,...patch};}
function patchTurn(c:Conversation,patch:Partial<ChatTurn>):Conversation{return {...c,turns:c.turns.map((t,i)=>i===0?{...t,...patch}:t)};}
test('actual reopened own conversation: explicit first row or empty title entry; toggles exact IDs, projection durable order, back preview then selection',async()=>{
 const {conversation:c,writes}=await fixture(),ctx=context(c),original=JSON.stringify(c),writeCount=writes();const s=new LocalMessageSelection();
 assert.equal(s.start(ctx,c.id),true);assert.deepEqual(s.snapshot(),{conversationId:c.id,selectedIds:[],session:1,active:true,previewOpen:false});assert.equal(s.openPreview(ctx,c.id,s.snapshot().session),null);
 assert.equal(s.toggle(ctx,c.id,s.snapshot().session,'second-assistant'),true);assert.equal(s.toggle(ctx,c.id,s.snapshot().session,'first-user'),true);
 assert.equal(s.toggle(ctx,c.id,s.snapshot().session,'second-user'),true);assert.equal(s.toggle(ctx,c.id,s.snapshot().session,'second-user'),true);
 const intent=s.openPreview(ctx,c.id,s.snapshot().session)!;assert.deepEqual(projectSelectedLongImageText(c,intent),[{speaker:'user',text:'First own question'},{speaker:'assistant',text:'Second own answer'}]);
 assert.deepEqual(s.readPreviewSelection(ctx,c.id,s.snapshot().session),intent);assert.equal(s.toggle(ctx,c.id,s.snapshot().session,'first-assistant'),false);assert.equal(s.openPreview(ctx,c.id,s.snapshot().session),null);
 assert.equal(s.back(ctx),true);assert.deepEqual(s.snapshot().selectedIds,['second-assistant','first-user']);assert.equal(s.snapshot().previewOpen,false);assert.equal(s.readPreviewSelection(ctx,c.id,s.snapshot().session),null);
 assert.equal(s.back(ctx),true);assert.equal(s.back(ctx),false);assert.equal(s.start(ctx,c.id,'first-assistant'),true);assert.deepEqual(s.snapshot().selectedIds,['first-assistant']);assert.equal(s.cancel(ctx,c.id,s.snapshot().session),true);
 assert.equal(writes(),writeCount);assert.equal(JSON.stringify(c),original);assert.deepEqual(s.snapshot(),{conversationId:'',selectedIds:[],session:0,active:false,previewOpen:false});
});
test('never enters from hidden/unknown/duplicate/forged source or incomplete/attached/tool/device row; no metadata in public state',async()=>{
 const {conversation:b}=await fixture(),c=patchTurn(b,{reasoning:'DO NOT RENDER REASONING',notice:'DO NOT RENDER NOTICE'}),ctx=context(c),s=new LocalMessageSelection();
 for(const invalid of ['first-thinking','first-notice','first-tool','absent'])assert.equal(s.start(ctx,c.id,invalid),false);
 const u=ctx.visibleMessages.find(m=>m.id==='first-user')!;assert.ok(u.kind==='user');
 assert.equal(s.start(context(c,{visibleMessages:[u,u]}),c.id,'first-user'),false);
 assert.equal(s.start(context(c,{visibleMessages:[{...u,content:'forged'}]}),c.id,'first-user'),false);
 assert.equal(s.start(context(c,{visibleMessages:[{...u,images:['synthetic-image'] }]}),c.id,'first-user'),false);
 const a=ctx.visibleMessages.find(m=>m.id==='first-assistant')!;assert.ok(a.kind==='assistant');
 for(const altered of [{...a,isStreaming:true},{...a,characterEditable:true},{...a,candidateCount:2}])assert.equal(s.start(context(c,{visibleMessages:[altered]}),c.id,'first-assistant'),false);
 for(const patch of [{status:'running'},{status:'failed'},{status:'stopped'},{status:'interrupted'},{mode:'device'},{attachments:['synthetic-reference']},{reply:' '},{steps:[{id:'synthetic-step',tool:'synthetic-tool',status:'completed',startedAt:1}]}] as Partial<ChatTurn>[]){const x=patchTurn(c,patch);assert.equal(s.start(context(x),x.id,'first-assistant'),false);}
 assert.equal(s.start(context({...c,mode:'device'}),c.id,'first-user'),false);
 assert.equal(s.start(ctx,'other-chat','first-user'),false);assert.equal(s.start(ctx,c.id,'first-user'),true);
 assert.doesNotMatch(JSON.stringify(s.snapshot()),/DO NOT RENDER|synthetic-hidden-model|First own question/);
 assert.deepEqual(s.openPreview(ctx,c.id,s.snapshot().session),{conversationId:c.id,messageIds:['first-user']});
});
test('every owner gate invalidates ephemeral selection; switches/new reply while preview open clear even if callbacks are late',async()=>{
 const {conversation:c}=await fixture(),ctx=context(c);
 const variations:Partial<LocalMessageSelectionContext>[]=[{ready:false},{busy:true},{active:true},{editing:true},{mutationPending:true},{visible:false},{actionsEnabled:false},{selectedConversationId:'another'}];
 for(const gate of variations){const s=new LocalMessageSelection();assert.equal(s.start(ctx,c.id,'first-user'),true);assert.ok(s.openPreview(ctx,c.id,s.snapshot().session));const invalid=context(c,gate);assert.equal(s.sync(invalid),true);assert.equal(s.readPreviewSelection(invalid,c.id,s.snapshot().session),null);assert.equal(s.snapshot().active,false);}
 const s=new LocalMessageSelection();s.start(ctx,c.id,'first-user');s.openPreview(ctx,c.id,s.snapshot().session);
 const newer={...c,turns:[...c.turns,{...c.turns[1],id:'third',startedAt:3000,endedAt:4000}]};
 assert.equal(s.sync(context(newer)),true);
 const other={...c,id:'other-conversation'},otherCtx=context(other);assert.equal(s.start(otherCtx,other.id,'first-user'),true);
 assert.equal(s.toggle(otherCtx,c.id,s.snapshot().session,'second-user'),false);assert.equal(s.openPreview(otherCtx,c.id,s.snapshot().session),null);assert.equal(s.cancel(otherCtx,c.id,s.snapshot().session),false);
 assert.deepEqual(s.snapshot().selectedIds,['first-user']);
});
test('preview revalidates exact selected visible content, identity, revision and page membership; no smaller subset or stale rendering',async()=>{
 const {conversation:c}=await fixture(),ctx=context(c);
 const changed=patchTurn(c,{request:'edited original'}),removed={...c,turns:c.turns.slice(1)},revised={...c,updatedAt:c.updatedAt+1};
 const variations=[context(changed),context(removed),context(revised),context(c,{visibleMessages:ctx.visibleMessages.filter(m=>m.id!=='first-user')})];
 for(const invalid of variations){const s=new LocalMessageSelection();s.start(ctx,c.id,'first-user');s.toggle(ctx,c.id,s.snapshot().session,'second-assistant');assert.ok(s.openPreview(ctx,c.id,s.snapshot().session));assert.equal(s.readPreviewSelection(invalid,c.id,s.snapshot().session),null);assert.equal(s.snapshot().active,false);}
 const s=new LocalMessageSelection();s.start(ctx,c.id,'first-user');const snapshot=s.snapshot();(snapshot.selectedIds as string[]).push('forged');assert.deepEqual(s.snapshot().selectedIds,['first-user']);
 const intent=s.openPreview(ctx,c.id,s.snapshot().session)!;(intent.messageIds as string[]).push('forged');assert.deepEqual(s.readPreviewSelection(ctx,c.id,s.snapshot().session)?.messageIds,['first-user']);
});

test('stale same-conversation row and preview callbacks cannot mutate a new selection session',async()=>{
 const {conversation:c}=await fixture(),ctx=context(c),s=new LocalMessageSelection();
 assert.ok(s.start(ctx,c.id,'first-user'));const old=s.snapshot().session;assert.ok(s.openPreview(ctx,c.id,old));assert.ok(s.cancel(ctx,c.id,old));
 assert.ok(s.start(ctx,c.id,'second-user'));const current=s.snapshot().session;assert.notEqual(old,current);
 assert.equal(s.toggle(ctx,c.id,old,'first-assistant'),false);assert.equal(s.openPreview(ctx,c.id,old),null);assert.equal(s.cancel(ctx,c.id,old),false);
 assert.ok(s.openPreview(ctx,c.id,current));assert.equal(s.closePreview(ctx,c.id,old),false);assert.equal(s.readPreviewSelection(ctx,c.id,old),null);
 assert.ok(s.closePreview(ctx,c.id,current));assert.deepEqual(s.snapshot().selectedIds,['second-user']);
});

test('native block and text budgets are atomic, exact and never truncate prior selection',async()=>{
 const {conversation:base}=await fixture(),c={...base,turns:Array.from({length:LONG_IMAGE_MAX_BLOCKS+1},(_,i)=>({...base.turns[0],id:'bounded-'+i}))},ctx=context(c),s=new LocalMessageSelection();
 assert.ok(s.start(ctx,c.id));const session=s.snapshot().session;
 for(let i=0;i<LONG_IMAGE_MAX_BLOCKS;i++)assert.ok(s.toggle(ctx,c.id,session,'bounded-'+i+'-user'));
 const before=s.snapshot();assert.equal(s.toggle(ctx,c.id,session,'bounded-'+LONG_IMAGE_MAX_BLOCKS+'-user'),false);assert.deepEqual(s.snapshot(),before);
 assert.equal(s.openPreview(ctx,c.id,session)?.messageIds.length,LONG_IMAGE_MAX_BLOCKS);assert.ok(s.cancel(ctx,c.id,session));
 const half=LONG_IMAGE_MAX_CHARS/2,large={...base,turns:[{...base.turns[0],request:'a'.repeat(half),reply:'b'.repeat(half)},{...base.turns[1],request:'c',reply:'d'.repeat(LONG_IMAGE_MAX_CHARS+1)}]},largeCtx=context(large);
 assert.equal(s.start(largeCtx,large.id,'second-assistant'),false);assert.ok(s.start(largeCtx,large.id,'first-user'));const next=s.snapshot().session;
 assert.ok(s.toggle(largeCtx,large.id,next,'first-assistant'));const full=s.snapshot();assert.equal(s.toggle(largeCtx,large.id,next,'second-user'),false);assert.deepEqual(s.snapshot(),full);
 assert.equal(s.openPreview(largeCtx,large.id,next)?.messageIds.length,2);assert.ok(s.closePreview(largeCtx,large.id,next));
 assert.ok(s.toggle(largeCtx,large.id,next,'first-assistant'));assert.ok(s.toggle(largeCtx,large.id,next,'second-user'));
 assert.deepEqual(s.snapshot().selectedIds,['first-user','second-user']);
});
test('1200 presented message IDs with no eligible row are indexed linearly, not rescanned per candidate; duplicate remains invalid',async()=>{
 const {conversation:base}=await fixture();let sourceReads=0,visibleReads=0;
 const turns=Array.from({length:600},(_,i)=>({...base.turns[0],id:'no-eligible-'+i,status:'failed' as const}));
 const c={...base,turns},page=foundationChatMessages(rows(c));
 // Deterministic operation witness, not a machine timing threshold. Old per-row
 // filter would repeatedly read all 1200 visible IDs and all 600 turn IDs.
 for(const turn of turns){const id=turn.id;Object.defineProperty(turn,'id',{get:()=>{sourceReads++;return id;}});}
 for(const row of page){const id=row.id;Object.defineProperty(row,'id',{get:()=>{visibleReads++;return id;}});}
 const ctx=context(c,{visibleMessages:page}),s=new LocalMessageSelection();sourceReads=0;visibleReads=0;
 assert.equal(page.length,1200);assert.equal(s.start(ctx,c.id),false);assert.ok(sourceReads<=turns.length*3,`source ${sourceReads}`);assert.ok(visibleReads<=page.length*3,`visible ${visibleReads}`);
 const last={...base.turns[0],id:'last-valid'},other={...c,turns:[...c.turns,last,last,last]},dup=context(other);assert.equal(s.start(dup,other.id,'last-valid-user'),false);
 const single={...c,turns:[...c.turns,last]},one=context(single);assert.equal(s.start(one,single.id),true);
 const session=s.snapshot().session;assert.ok(s.toggle(one,single.id,session,'last-valid-assistant'));assert.deepEqual(s.openPreview(one,single.id,session)?.messageIds,['last-valid-assistant']);
});

test('attachment rows require presented keys, invalidate a selected row on same-count replacement',async()=>{
 const {conversation}=await fixture();
 const key='00000000-0000-0000-0000-000000000001.png~private.png';
 const c=patchTurn(conversation,{attachments:[key]});
 const visible=(source:Conversation)=>context(source,{visibleMessages:foundationChatMessages(rows(source).map((row,i)=>({...row,attachments:source.turns[i].attachments})))});
 const s=new LocalMessageSelection();
 assert.equal(s.start(context(c),c.id,'first-user'),false);
 assert.ok(s.start(visible(c),c.id,'first-user'));
 const changed=patchTurn(c,{attachments:[key.replace('1.png','2.png')]});
 assert.ok(s.sync(visible(changed)));
 assert.equal(s.snapshot().active,false);
});

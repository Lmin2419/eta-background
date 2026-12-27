import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository, SecretStorage } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { PresentedChatSelection } from '../../../entry/src/main/ets/core/pang/data/presentedChatSelection';
import { foundationChatMessages } from '../../../entry/src/main/ets/core/eta/foundationChatMessages';
import { projectSelectedLongImageText } from '../../../entry/src/main/ets/core/pang/data/selectedLongImageText';
class Memory {raw='';async read(){return this.raw;}async write(v:string){this.raw=v;}}
async function fixture(){
 let n=0, now=1000, requests=0;const id=()=>`own-${++n}`, secret:SecretStorage={put:async()=>{},get:async()=>'',remove:async()=>{}};
 const chats=new ConversationRepository(new Memory(),id,()=>++now),profiles=new ProfileRepository(new Memory(),secret,id),drafts=new DraftRepository(new Memory());
 const c=new FoundationController({chats,profiles,drafts,uuid:id,load:async()=>{await chats.load();await profiles.load();await drafts.load();},transport:()=>({post:async()=>{requests++;throw Error('must not call model');},cancel:()=>{}})});
 await c.initialize();const first=chats.selectedId;
 for(const word of ['alpha','beta']){const t=await chats.begin(first,word,'synthetic-model','synthetic-profile','chat',word);await chats.finish(first,t.turnId,'completed',word+' reply');}
 await c.selectConversation(first);const ids=c.snapshot().chat.messages.map(m=>m.id);
 return {c,chats,first,ids,requests:()=>requests};
}
test('mounted app history owns exact visible suffix, native preview receives only explicitly selected literal records; draft and confirmation stay intact',async()=>{
 const {c,chats,first,ids,requests}=await fixture();
 assert.equal(ids.length,4);assert.deepEqual(c.snapshot().chat.messageSelection.eligibleIds,[]);
 const owner=c.claimMessageSelectionPage();
 c.presentMessageSelectionPage(owner,first,2,ids.slice(1));
 assert.deepEqual(c.snapshot().chat.messageSelection.eligibleIds,[]);
 c.presentMessageSelectionPage(owner,first,2,ids.slice(2));
 const limited=c.snapshot().chat.messageSelection;assert.deepEqual(limited.eligibleIds,ids.slice(2));
 assert.equal(c.startMessageSelection(limited.pageToken,first,ids[0]),false);
 c.presentMessageSelectionPage(owner,first,0,ids);
 const v=c.snapshot().chat.messageSelection;assert.deepEqual(v.eligibleIds,ids);
 c.draft('retained draft');assert.ok(c.startMessageSelection(v.pageToken,first));
 let s=c.snapshot().chat.messageSelection;assert.deepEqual(s.selectedIds,[]);assert.equal(c.openSelectedLongImage(s.pageToken,first,s.session),false);
 assert.equal(c.toggleMessageSelection(v.pageToken,first,s.session,ids[0]),false);
 assert.ok(c.toggleMessageSelection(s.pageToken,first,s.session,ids[2]));assert.ok(c.toggleMessageSelection(s.pageToken,first,s.session,ids[0]));
 c.draft('should not replace');await c.send();c.editMessage(ids[0]);await c.requestMessageMutation(ids[0],'delete');
 assert.equal(c.snapshot().chat.input,'retained draft');assert.equal(c.snapshot().chat.messageEdit,null);assert.equal(c.snapshot().mutation,null);
 assert.ok(c.openSelectedLongImage(s.pageToken,first,s.session));const source=c.readSelectedLongImageConversation(first,s.session),intent=c.readSelectedLongImage(first,s.session);
 assert.ok(source&&intent);assert.deepEqual(projectSelectedLongImageText(source,intent),[{speaker:'user',text:'alpha'},{speaker:'user',text:'beta'}]);
 assert.equal(c.readSelectedLongImageConversation('another',s.session),null);
 assert.ok(c.back());assert.equal(c.snapshot().chat.messageSelection.previewOpen,false);assert.equal(c.readSelectedLongImage(first,s.session),null);
 assert.ok(c.back());assert.equal(c.snapshot().chat.messageSelection.active,false);assert.equal(c.snapshot().chat.input,'retained draft');
 assert.equal(requests(),0);assert.equal(chats.get(first)?.turns.length,2);
 await c.flush();
});
test('replacement owner, page drift, foreground and session reject stale callbacks',async()=>{
 const {c,first,ids}=await fixture();const oldOwner=c.claimMessageSelectionPage();c.presentMessageSelectionPage(oldOwner,first,0,ids);
 const old=c.snapshot().chat.messageSelection;assert.ok(c.startMessageSelection(old.pageToken,first,ids[0]));const oldSession=c.snapshot().chat.messageSelection.session;
 const newOwner=c.claimMessageSelectionPage();c.releaseMessageSelectionPage(oldOwner);c.presentMessageSelectionPage(newOwner,first,0,ids);
 let v=c.snapshot().chat.messageSelection;assert.equal(v.active,false);assert.deepEqual(v.eligibleIds,ids);assert.equal(c.startMessageSelection(old.pageToken,first,ids[1]),false);
 assert.ok(c.startMessageSelection(v.pageToken,first,ids[1]));v=c.snapshot().chat.messageSelection;
 assert.equal(c.toggleMessageSelection(v.pageToken,first,oldSession,ids[0]),false);
 assert.ok(c.openSelectedLongImage(v.pageToken,first,v.session));c.presentMessageSelectionPage(newOwner,first,2,ids.slice(2));
 assert.equal(c.readSelectedLongImage(first,v.session),null);assert.equal(c.snapshot().chat.messageSelection.active,false);
 v=c.snapshot().chat.messageSelection;assert.ok(c.startMessageSelection(v.pageToken,first,ids[2]));
 c.releaseMessageSelectionPage(newOwner);assert.equal(c.snapshot().chat.messageSelection.active,false);assert.deepEqual(c.snapshot().chat.messageSelection.eligibleIds,[]);
});

test('1200-row idle snapshots with unchanged committed revision never rescan durable turns or page IDs; revision and gates invalidate',async()=>{
 const {chats,first}=await fixture(),base=chats.get(first)!;
 const conversation={...base,turns:Array.from({length:600},(_,i)=>({...base.turns[0],id:'row-'+i}))};
 const visibleMessages=foundationChatMessages(conversation.turns.map(t=>({id:t.id,request:t.request,reply:t.reply,reasoning:'',model:t.modelLabel,status:t.status,notice:t.notice,active:false,resultStatus:t.status})));
 let turnReads=0,pageReads=0;
 for(const turn of conversation.turns){const id=turn.id;Object.defineProperty(turn,'id',{get(){turnReads++;return id;}});}
 for(const row of visibleMessages){const id=row.id;Object.defineProperty(row,'id',{get(){pageReads++;return id;}});}
 const context={conversation,selectedConversationId:first,visibleMessages,sourceRevision:1,ready:true,busy:false,active:false,editing:false,mutationPending:false,visible:true,actionsEnabled:true};
 const p=new PresentedChatSelection(),owner=p.claim();p.present(owner,first,0,visibleMessages.map(m=>m.id));
 const original=p.view(context);assert.equal(original.eligibleIds.length,1200);assert.ok(turnReads>0&&pageReads>0);
 turnReads=0;pageReads=0;
 for(let i=0;i<30;i++){const v=p.view({...context,conversation:{...conversation},visibleMessages:visibleMessages.slice()});assert.equal(v.eligibleIds.length,1200);assert.equal(v.pageToken,original.pageToken);}
 assert.equal(turnReads,0);assert.equal(pageReads,0);
 (original.eligibleIds as string[]).pop();assert.equal(p.view(context).eligibleIds.length,1200);
 const edited={...conversation,turns:conversation.turns.map((t,i)=>i===0?{...t,attachments:['synthetic-reference']}:t)};
 const newer=p.view({...context,conversation:edited,sourceRevision:2});assert.equal(newer.eligibleIds.length,1198);assert.notEqual(newer.pageToken,original.pageToken);
 assert.deepEqual(p.view({...context,busy:true}).eligibleIds,[]);
 assert.deepEqual(p.view({...context,selectedConversationId:'other'}).eligibleIds,[]);
});
test('same wall-clock durable annotation invalidates cached app eligibility and stale menu receipt',async()=>{
 const {c,chats,first,ids}=await fixture();const owner=c.claimMessageSelectionPage();c.presentMessageSelectionPage(owner,first,0,ids);
 const before=c.snapshot().chat.messageSelection,stored=chats.get(first)!,revision=chats.contentRevision;
 await chats.annotate(first,stored.turns[0].id,{attachments:['synthetic-attachment-reference']});
 assert.equal(chats.get(first)?.updatedAt,stored.updatedAt);assert.ok(chats.contentRevision>revision);
 const after=c.snapshot().chat.messageSelection;assert.deepEqual(after.eligibleIds,ids.slice(2));assert.notEqual(before.pageToken,after.pageToken);
 assert.equal(c.startMessageSelection(before.pageToken,first,ids[2]),false);assert.equal(c.startMessageSelection(after.pageToken,first,ids[0]),false);
 assert.ok(c.startMessageSelection(after.pageToken,first,ids[2]));const selected=c.snapshot().chat.messageSelection;
 assert.ok(selected.active);assert.ok(c.back());
});

test('H3 count uses exact fixed Android locale patterns in valid single-member ArkUI resource files',()=>{
 const root=new URL('../../../entry/src/main/resources/',import.meta.url);
 for(const [locale,expected] of [['base','已选 %1$s 条'],['en_US','%1$s selected'],['zh_Hant','已選 %1$s 則']]){
   const src=(name:string)=>JSON.parse(readFileSync(new URL(locale+'/element/'+name,root),'utf8'));
   const line=src('pang_line_data.json');assert.deepEqual(Object.keys(line),['string']);
   const count=src('pang_message_selection_count_string.json');assert.deepEqual(count,{string:[{name:'pang_message_selection_count_fallback',value:expected}]});
 }
});

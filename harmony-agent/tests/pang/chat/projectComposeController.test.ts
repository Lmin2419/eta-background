// Own app local navigation, explicit compose only; no actual model or external call.
import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
class Storage {raw='';async read(){return this.raw;}async write(value:string){this.raw=value;}}
async function fixture(){
 let seq=0,requests=0;const id=()=>`fixture-${++seq}`;
 const chats=new ConversationRepository(new Storage(),id);
 const profiles=new ProfileRepository(new Storage(),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
 const drafts=new DraftRepository(new Storage());
 const reject=async()=>{requests++;throw Error('unexpected request');};
 const controller=new FoundationController({chats,profiles,drafts,load:async()=>{await profiles.load();await chats.load();await drafts.load();},transport:()=>({get:reject,post:reject,cancel:()=>{}}),uuid:id});
 await controller.initialize();return {controller,chats,drafts,requests:()=>requests};
}
test('only explicit project-page compose opens a new local project draft, plain new chat does not reuse project membership',async()=>{
 const {controller:c,chats,requests}=await fixture(),prior=chats.selectedId;
 const project=await chats.createLocalProject('work fixture');
 assert.equal(await c.newConversationInLocalProject(project),false);assert.equal(chats.selectedId,prior);
 c.navigateHub('projects');assert.equal(await c.newConversationInLocalProject('missing'),false);assert.equal(chats.selectedId,prior);
 assert.equal(await c.newConversationInLocalProject(project),true);const draft=chats.selectedId;
 assert.notEqual(draft,prior);assert.equal(chats.get(draft)?.projectId,project);assert.equal(chats.get(draft)?.turns.length,0);assert.equal(c.navigation.screen,'chat');
 c.navigateHub('projects');assert.equal(await c.newConversationInLocalProject(project),true);assert.equal(chats.selectedId,draft);
 await c.newConversation();assert.notEqual(chats.selectedId,draft);assert.equal(chats.get(chats.selectedId)?.projectId,undefined);
 assert.equal(chats.get(draft)?.projectId,project);assert.equal(requests(),0);
});


test('project compose does not reuse an attachment-only project draft or change its existing local references',async()=>{
 const {controller:c,chats,drafts,requests}=await fixture();const project=await chats.createLocalProject('work fixture');
 c.navigateHub('projects');assert.equal(await c.newConversationInLocalProject(project),true);const attached=chats.selectedId;
 drafts.setAttachments(attached,['fixture.txt']);
 c.navigateHub('projects');assert.equal(await c.newConversationInLocalProject(project),true);
 assert.notEqual(chats.selectedId,attached);assert.deepEqual(drafts.message(attached).attachments,['fixture.txt']);
 assert.equal(chats.get(attached)?.projectId,project);assert.equal(chats.get(chats.selectedId)?.projectId,project);assert.equal(requests(),0);
});

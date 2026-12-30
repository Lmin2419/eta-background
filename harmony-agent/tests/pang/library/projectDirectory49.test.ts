// ProjectEditorSheet.kt / ProjectRunContext.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository,parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { localProjectDeletionTarget } from '../../../entry/src/main/ets/core/eta/presentation/localProjects';
import { writeAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { ProjectDirectory, editProjectDirectory, projectGuide, projectUri, projectDirectoryLabel, directoryGuide } from '../../../entry/src/main/ets/core/pang/library/projectDirectory';

const garden='file://docs/Projects/Garden',next='file://docs/Projects/Other';
function storage(){
  let raw='',id=0,full=false;
  const document={read:async()=>raw,write:async(text:string)=>{if(full)throw Error('disk');raw=text;}};
  const open=async()=>{const c=new ConversationRepository(document,()=>String(++id));c.useEtaEmptyConversationPolicy();await c.load();return c;};
  return {open,full(value:boolean){full=value;},raw:()=>raw};
}
function directories(){
  const grants=new Set<string>(),released:string[]=[];
  let fail=false,content='garden rules';
  const api:ProjectDirectory={async choose(){return garden;},async retain(uri){
    if(fail)throw Error('denied');
    const fresh=!grants.has(uri);grants.add(uri);return fresh;
  },async release(uri){released.push(uri);grants.delete(uri);},
  async load(uri){if(!grants.has(uri))throw Error('revoked');return projectGuide('AGENTS.md',content,false);}};
  return {api,grants,released,deny(value:boolean){fail=value;},change(text:string){content=text;}};
}
test('Folder selection validates file URIs and bounded Android guide names without truncating a surrogate pair',()=>{
  for(const uri of ['file:///storage/secret','file://docs/..','file://docs/a/%2e%2E/b','file://docs/a%2fb','https://docs/file','file://docs/a?x','file://docs/%00','file://docs/a\\b','file://docs/','file://docs/%'])assert.throws(()=>projectUri(uri));
  assert.equal(projectDirectoryLabel('file://docs/Projects/A%20B'),'/Projects/A B');
  assert.equal(projectGuide('CLAUDE.md','   ',false),null);
  assert.throws(()=>projectGuide('../notes.txt','private',false));
  const short=projectGuide('AGENTS.md','x'.repeat(15999)+'🚲',false)!;
  assert.equal(short.content.length,15999);assert.equal(short.truncated,true);
  assert.equal(projectGuide('CLAUDE.md',' complete ',true)?.truncated,true);
});
test('On-device project metadata persists with membership and no local 50-project cap',async()=>{
  const disk=storage(),c=await disk.open();
  const first=await c.createLocalProject('first','test',garden);
  for(let i=0;i<52;i++)await c.createLocalProject('item'+i);
  await c.renameLocalProject(first,'updated');
  const reopened=await disk.open();
  assert.equal(reopened.snapshot().projects?.length,53);
  assert.equal(reopened.projectFor(first)?.directory,garden);
  const raw=JSON.parse(disk.raw());raw.projects[0].directory='file://docs/../escape';
  assert.throws(()=>parseConversationDocument(JSON.stringify(raw)));
  await reopened.renameLocalProject(first,'kept','test','');
  assert.equal((await disk.open()).projectFor(first)?.directory,undefined);
});
test('Permission and disk errors rollback. A shared folder is revoked after the last project detaches',async()=>{
  const disk=storage(),chats=await disk.open(),folders=directories(),create=async(name:string)=>{
    let id='';
    await editProjectDirectory(chats,folders.api,'',garden,async()=>{id=await chats.createLocalProject(name,'',garden);});
    return id;
  };
  folders.deny(true);await assert.rejects(create('no project'));assert.equal(chats.snapshot().projects?.length||0,0);
  folders.deny(false);
  const a=await create('a'),b=await create('b');
  disk.full(true);
  await assert.rejects(editProjectDirectory(chats,folders.api,a,next,()=>chats.renameLocalProject(a,'a','',next)));
  assert.deepEqual(folders.released,[next]);assert.deepEqual([...folders.grants],[garden]);assert.equal(chats.projectFor(a)?.directory,garden);
  disk.full(false);
  await editProjectDirectory(chats,folders.api,a,'',()=>chats.renameLocalProject(a,'a','',''));
  assert.deepEqual([...folders.grants],[garden]);
  await editProjectDirectory(chats,folders.api,b,'',()=>chats.deleteLocalProject(localProjectDeletionTarget(chats.snapshot(),b)!,true));
  assert.deepEqual(folders.released,[next,garden]);assert.equal(folders.grants.size,0);
});
test('Home project chats reread the selected root. Revocation and unrelated chats never receive guide text. Android exports contain neither grants nor guide content',async()=>{
  const folders=directories(),bodies:string[]=[];
  const c=new FoundationController({...previewController(true).ports,projectDirectory:folders.api,
    transport:()=>({cancel(){},async post(_url,_headers,body){
      bodies.push(body);return JSON.stringify({choices:[{message:{role:'assistant',content:'ok'},finish_reason:'stop'}]});
    }})});
  await c.initialize();
  c.ports.profiles.document.profiles[0].streaming=false;
  const chats=c.ports.chats;
  await folders.api.retain(garden);
  const id=await chats.createLocalProject('orchard','care',garden);
  const member=await chats.createInLocalProject(id,'preview','示例模型');
  const send=async(chat:string)=>{c.runtime.start(chat,'question','preview','示例模型');await c.runtime.idle();};
  await send(member);folders.change('fresh rules');await send(member);
  folders.grants.clear();await send(member);
  await assert.rejects(directoryGuide(chats.projectFor(id),folders.api));
  await folders.api.retain(garden);
  await c.newConversation();await send(c.snapshot().chat.id);
  assert.match(bodies[0],/garden rules/);assert.match(bodies[1],/fresh rules/);
  assert.doesNotMatch(bodies[1],/garden rules/);assert.doesNotMatch(bodies[2],/rules|project_guide/);
  assert.match(bodies[2],/project_instructions/);assert.doesNotMatch(bodies[3],/project_guide|project_instructions/);
  assert.doesNotMatch(JSON.stringify(chats.get(member)),/garden rules|fresh rules/);
  const backup=await writeAndroidBackup(chats.snapshot(),c.ports.profiles.document,'',[],{get:async()=>'',put:async()=>{},remove:async()=>{}});
  assert.doesNotMatch(backup,/garden rules|fresh rules|file:\/\/docs/);
});
test('Only a member chat defaults the file picker to the approved directory',async()=>{
  const c=previewController(true);await c.initialize();
  const chats=c.ports.chats,id=await chats.createLocalProject('orchard','',garden);
  c.navigateHub('projects');assert.ok(await c.newConversationInLocalProject(id));
  const observed:Array<string|undefined>=[];
  c.ports.attachments={async select(_owner,_kind,uri){observed.push(uri);return [];},
    thumbnail(){return '';},async read(){throw Error('not picked');},async remove(){}};
  assert.ok(await c.pickAttachment('file'));
  assert.ok(await c.pickAttachment('image'));
  await c.newConversation();
  assert.ok(await c.pickAttachment('file'));
  assert.deepEqual(observed,[garden,undefined,undefined]);
});
test('Direct project editor routing requires an active member chat and consumes the request once',async()=>{
  const c=previewController(true);await c.initialize();
  const id=await c.ports.chats.createLocalProject('work','',garden);
  c.editChatProject(id);
  assert.equal(c.snapshot().screen,'chat');assert.equal(c.takeProjectEditor(),'');
  c.navigateHub('projects');assert.ok(await c.newConversationInLocalProject(id));
  assert.equal(c.snapshot().chat.projectId,id);assert.equal(c.snapshot().chat.projectName,'work');
  c.editChatProject('wrong');assert.equal(c.snapshot().screen,'chat');
  c.editChatProject(id);assert.equal(c.snapshot().screen,'projects');
  assert.equal(c.takeProjectEditor(),id);assert.equal(c.takeProjectEditor(),'');
  c.back();assert.equal(c.snapshot().screen,'chat');assert.equal(c.snapshot().chat.projectId,id);
});

test('saved and deleted projects retain their committed state after release failure and surface a warning',async()=>{
  for(const removing of [false,true]){
    const disk=storage(),chats=await disk.open(),folders=directories();
    const id=await chats.createLocalProject('旧名','',garden);
    let attempts=0;
    folders.api.release=()=>{attempts++;throw Error('permission');};
    const result=await editProjectDirectory(chats,folders.api,id,'',async()=>{
      if(removing)await chats.deleteLocalProject(localProjectDeletionTarget(chats.snapshot(),id)!,true);
      else await chats.renameLocalProject(id,'改名','', '');
    });
    assert.equal(result,'savedWithGrantWarning');assert.equal(attempts,1);
    const reopened=await disk.open();
    assert.equal(!!reopened.projectFor(id),!removing);
    if(!removing){
      assert.equal(reopened.projectFor(id)?.name,'改名');
      assert.ok(!reopened.projectFor(id)?.directory);
    }
  }
});

test('rollback failures preserve the original save error and leave the old directory attached',async()=>{
  const disk=storage(),chats=await disk.open(),folders=directories();
  const id=await chats.createLocalProject('旧名','',garden);
  folders.api.release=()=>{throw Error('permission');};
  await assert.rejects(editProjectDirectory(chats,folders.api,id,next,async()=>{throw Error('storage denied');}),/storage denied/);
  assert.equal((await disk.open()).projectFor(id)?.directory,garden);
});

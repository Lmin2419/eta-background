import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { RuntimePreferencesRepository } from '../../../entry/src/main/ets/core/eta/runtimePreferences';
import { auxiliaryModels,cleanGeneratedTitle,titleSnippet } from '../../../entry/src/main/ets/core/pang/chat/conversationTitle';
import { availableShellSettingRows } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

const storage=()=>{let data='';return {read:async()=>data,write:async(raw:string)=>{data=raw;}};};
const reply=(content:string,finish_reason='stop')=>JSON.stringify({choices:[{message:{role:'assistant',content},finish_reason}]});
async function fixture(){
  const history=storage(),preferences=storage(),requests:string[]=[];
  let serial=0,started=()=>{},release=(_value:string)=>{},cancelled=false;
  const uuid=()=>String(++serial);
  const running=new Promise<void>(resolve=>{started=resolve;}),wait=new Promise<string>(resolve=>{release=resolve;});
  const profiles=new ProfileRepository(storage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},uuid);
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Example',baseUrl:'https://model.example/v1',model:'sample',models:['sample','tiny'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  async function open(){
    const chats=new ConversationRepository(history,uuid),drafts=new DraftRepository(storage());
    const runtimePreferences=new RuntimePreferencesRepository(preferences);
    const c=new FoundationController({chats,drafts,profiles,uuid,runtimePreferences,
      load:async()=>{await chats.load();await drafts.load();await runtimePreferences.load();},
      titleTransport:()=>({cancel(){cancelled=true;},post:async(_url,_headers,body)=>{requests.push(body);started();return wait;}}),
      transport:()=>({cancel(){},post:async()=>reply('four')})});
    await c.initialize();return c;
  }
  return {open,release,requests,running,profile,cancelled:()=>cancelled};
}
test('model titles sanitize first line and bound text without splitting surrogate pairs',()=>{
  assert.equal(cleanGeneratedTitle('\n  ### **标题：「整理方案。」**\nignored'),'整理方案');
  assert.equal(cleanGeneratedTitle('Title: “NULL”'),'');
  assert.equal(cleanGeneratedTitle('a'.repeat(39)+'🍵'),'a'.repeat(39));
  assert.equal(titleSnippet('x'.repeat(601),'y'.repeat(801)),'<conversation_turn>\nUser: '+'x'.repeat(600)+'\nAssistant: '+'y'.repeat(800)+'\n</conversation_turn>');
});
test('home route and persisted custom model generate a title after the first answer, without blocking another turn',async()=>{
  const f=await fixture();let c=await f.open();
  assert.ok(availableShellSettingRows({memory:false,appearance:false,language:false,linePages:true,runtimePreferences:true}).includes('conversation_title_settings_title'));
  c.navigate('settings');c.openSettingsCategory('Conversation');
  assert.equal(c.openLinePage('ConversationTitleSettings'),true);
  await c.updateRuntimePreferences({titleModel:f.profile.id+':tiny',titleEffort:null});c=await f.open();
  c.draft('two plus two');await c.send();await c.runtime.idle();await f.running;
  assert.equal(c.snapshot().chat.title,'two plus two');
  assert.equal(JSON.parse(f.requests[0]).model,'tiny');
  assert.match(f.requests[0],/two plus two/);assert.match(f.requests[0],/four/);
  assert.equal(JSON.parse(f.requests[0]).tools?.length||0,0);
  c.draft('next');await c.send();await c.runtime.idle();assert.equal(f.requests.length,1);
  f.release(reply('**Title: “Addition”**'));
  await new Promise(resolve=>setImmediate(resolve));
  const restored=(await f.open()).snapshot();
  assert.equal(restored.chat.title,'Addition');assert.equal(restored.chat.rows.length,2);
});
test('manual rename always wins, disabled model is not selectable',async()=>{
  const f=await fixture(),c=await f.open();
  assert.deepEqual(auxiliaryModels([{...f.profile,isEnabled:false}]),[]);
  c.draft('hello');await c.send();await c.runtime.idle();await f.running;
  await c.ports.chats.rename(c.snapshot().chat.id,'Manual');
  f.release(reply('Late'));await new Promise(resolve=>setImmediate(resolve));
  assert.equal((await f.open()).snapshot().chat.title,'Manual');
});
test('disabled titles survive reopening, leaving foreground cancels background generation',async()=>{
  const f=await fixture();let c=await f.open();
  await c.updateRuntimePreferences({titleEnabled:false});c=await f.open();
  c.draft('first');await c.send();await c.runtime.idle();assert.equal(f.requests.length,0);
  const g=await fixture();c=await g.open();c.draft('first');await c.send();await c.runtime.idle();await g.running;
  c.foreground(false);assert.ok(g.cancelled());
  g.release(reply('Late'));await new Promise(resolve=>setImmediate(resolve));
  assert.equal((await g.open()).snapshot().chat.title,'first');
});

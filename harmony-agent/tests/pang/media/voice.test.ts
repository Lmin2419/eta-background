import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { VoiceDevice,VoiceStatus } from '../../../entry/src/main/ets/core/speech/voiceSession';

class FakeDevice implements VoiceDevice {
  available=true;
  starts=0;
  cancelled=0;
  visible=true;
  finishes=0;
  permission:()=>Promise<void>=async()=>{};
  result:(text:string)=>void=()=>{};
  status:VoiceStatus=()=>{};
  foreground(active:boolean):void{this.visible=active;}
  async start(result:(text:string)=>void,status:VoiceStatus):Promise<void>{
    this.starts++;
    this.result=result;this.status=status;
    await this.permission();
  }
  async finish():Promise<void>{this.finishes++;}
  cancel():void{this.cancelled++;}
}
const spin=()=>new Promise<void>(resolve=>setImmediate(resolve));
const memory=()=>{let value='';return {read:async()=>value,write:async(v:string)=>{value=v;}};};
async function fixture(){
  let serial=0;
  const uuid=()=>'id-'+(++serial);
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=>'example-key',remove:async()=>{}},uuid);
  await profiles.load();
  await profiles.save({id:'',protocol:'chat_completions',name:'Example',baseUrl:'https://model.example/v1',model:'example',models:['example'],streaming:false,screenshots:false,allowInsecureHttp:false},'example-key',true);
  const store=memory(),draft=memory(),bodies:string[]=[],voice=new FakeDevice();
  async function open(){
    const chats=new ConversationRepository(store,uuid),drafts=new DraftRepository(draft);
    const c=new FoundationController({chats,drafts,profiles,uuid,voice,
      load:async()=>{await chats.load();await drafts.load();},
      transport:()=>({post:async(_url,_headers,body)=>{bodies.push(body);return JSON.stringify({choices:[{message:{role:'assistant',content:'answer'},finish_reason:'stop'}]});},cancel(){}})});
    await c.initialize();return c;
  }
  return {open,store,draft,bodies,voice};
}
test('tap dictation keeps partial speech transient, inserts at the selection once and reopens as an editable draft',async()=>{
  const {voice,open,bodies,draft}=await fixture();
  const c=await open();assert.equal(voice.starts,0);
  c.draft('Hello XXXX.');c.dictate(false,6,10);await spin();
  assert.equal(c.snapshot().voice.phase,'listening');
  voice.result('partial');await c.flush();assert.doesNotMatch(await draft.read(),/partial/);
  assert.equal(c.snapshot().voice.text,'partial');
  await c.voice.finish();assert.equal(voice.finishes,1);
  voice.result('PANG');voice.status('','completed');voice.status('','completed');
  assert.equal(c.snapshot().chat.input,'Hello PANG.');
  assert.equal(bodies.length,0);
  await c.flush();assert.equal((await open()).snapshot().chat.input,'Hello PANG.');
});
test('hold sends only on release, recording may terminate before the finger lifts',async()=>{
  const {voice,open,bodies}=await fixture();
  const c=await open();c.dictate(true);await spin();voice.result('Tell me');voice.status('','completed');
  assert.equal(bodies.length,0);
  await c.voice.finish();await spin();await c.runtime.idle();
  assert.equal(bodies.length,1);assert.match(bodies[0],/Tell me/);
  assert.equal((await open()).snapshot().chat.rows[0]?.reply,'answer');
  c.dictate(true);await spin();voice.result('Second');await c.voice.finish();voice.status('','completed');
  await spin();await c.runtime.idle();assert.equal(bodies.length,2);
});
test('permission denial, release before permission, empty recognition and unsupported targets never submit',async()=>{
  const {voice,open,bodies}=await fixture();
  const c=await open();voice.permission=async()=>{throw Error('denied');};
  c.dictate();await spin();assert.equal(c.snapshot().voice.phase,'error');
  let grant=()=>{};
  voice.permission=()=>new Promise<void>(resolve=>{grant=resolve;});
  c.dictate(true);await c.voice.finish();grant();await spin();
  voice.result('stale');voice.status('','completed');
  voice.permission=async()=>{};c.dictate();await spin();voice.status('','completed');
  assert.equal(c.snapshot().voice.phase,'error');
  voice.available=false;const previous=voice.starts;c.dictate();await spin();
  assert.equal(voice.starts,previous);assert.equal(bodies.length,0);assert.equal(c.snapshot().chat.input,'');
});
test('background, navigating, manual cancellation, and typing invalidate all previous capture callbacks',async()=>{
  const {voice,open,bodies}=await fixture();
  const c=await open();
  for(const stop of [()=>c.foreground(false),()=>c.navigateHub('settings'),()=>c.voice.stop(),()=>c.draft('typed')]){
    c.dictate(true);await spin();const result=voice.result,status=voice.status;
    stop();assert.equal(c.snapshot().voice.phase,'idle');
    c.foreground(true);c.navigateHub('chat');c.dictate();await spin();
    result('stale');status('','completed');status('late failure','failed');
    assert.equal(c.snapshot().voice.phase,'listening');
    assert.equal(c.snapshot().voice.text,'');
    c.voice.stop();
  }
  assert.equal(c.snapshot().chat.input,'typed');assert.equal(bodies.length,0);
});
test('the device target requests microphone in use only after a gesture and rejects stale grants',()=>{
  const read=(name:string)=>readFileSync(new URL('../../../entry/src/'+name,import.meta.url),'utf8');
  const permission=JSON.parse(read('main/module.json5')).module.requestPermissions.find((p:{name:string})=>p.name==='ohos.permission.MICROPHONE');
  assert.deepEqual(permission.usedScene,{abilities:['EntryAbility'],when:'inuse'});
  assert.equal(permission.reason,'$string:microphone_reason');
  assert.match(read('default/ets/platform/SpeechService.ets'),/async start\([\s\S]*requestPermissionsFromUser[\s\S]*request!==this.generation[\s\S]*authResults\[0\]!==0[\s\S]*createAudioCapturer/);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { VoiceDevice,VoiceStatus } from '../../../entry/src/main/ets/core/speech/voiceSession';

import { readableAnswer } from '../../../entry/src/main/ets/core/speech/readableAnswer';
import { VoicePreferencesRepository,voiceDefaults,speechSpeedChoices,speechSpeedLabel } from '../../../entry/src/main/ets/core/speech/voicePreferences';
import { speechChunks } from '../../../entry/src/main/ets/core/audio';

class FakeDevice implements VoiceDevice {
  speed:number=0;
  played:string[]=[];
  playback:VoiceStatus=()=>{};
  pauses=0;
  resumes=0;
  stopped=0;
  async speak(text:string,status:VoiceStatus,speed:number):Promise<void>{
    this.speed=speed;
    this.played.push(text);this.playback=status;status('','started');
  }
  pause():void{this.pauses++;}
  resume():void{this.resumes++;this.playback('','started');}
  stopSpeaking():void{this.stopped++;}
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
  const prefs=memory(),store=memory(),draft=memory(),bodies:string[]=[],voice=new FakeDevice();
  async function open(settings=false){
    const chats=new ConversationRepository(store,uuid),drafts=new DraftRepository(draft);
    const c=new FoundationController({chats,drafts,profiles,uuid,voice,voicePreferences:settings?new VoicePreferencesRepository(prefs):undefined,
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

test('manual reading revalidates the revealed answer and handles pause, resume, supersession and leaving',async()=>{
  const {open,voice}=await fixture();
  let c=await open();c.draft('question');await c.send();await c.runtime.idle();c=await open();
  const chat=c.snapshot().chat,assistant=chat.messages.find(m=>m.kind==='assistant')!;
  c.readReply('other',assistant.id,'answer');
  c.readReply(chat.id,chat.messages[0].id,'question');
  c.readReply(chat.id,assistant.id,'stale text');
  assert.deepEqual(voice.played,[]);
  const read=()=>c.readReply(chat.id,assistant.id,'answer');
  read();assert.deepEqual(voice.played,['answer']);
  c.voice.togglePlayback();assert.equal(voice.pauses,1);
  const late=voice.playback;late('','completed');
  assert.equal(c.snapshot().voice.phase,'paused');
  c.voice.togglePlayback();assert.equal(voice.resumes,1);assert.equal(c.snapshot().voice.phase,'playing');
  c.dictate();await spin();assert.equal(c.snapshot().voice.phase,'listening');
  late('','completed');assert.equal(c.snapshot().voice.phase,'listening');
  read();const stopCount=voice.stopped;c.navigateHub('settings');assert.ok(voice.stopped>stopCount);
  voice.playback('late error','failed');assert.equal(c.snapshot().voice.phase,'idle');
});
test('speech follows visible Markdown labels while skipping destinations, code, tables and images',()=>{
  const source=['# Title','**hello** [name](https://example.org/destination)','![hidden](https://example.org/img)','',
    '```ts','secret','```','','| header | other |','|---|---|','| private | cell |','','> visible','',
    '- [x] done','- [ ] open','','https://example.org/private，正文','<script>ignored</script>'].join('\n');
  const answer=readableAnswer(source);
  assert.match(answer,/Title/);assert.match(answer,/hello name/);assert.match(answer,/visible/);assert.match(answer,/已完成：done/);
  assert.match(answer,/未完成：open/);assert.match(answer,/正文/);
  assert.doesNotMatch(answer,/hidden|destination|example|secret|header|private|ignored|https/);
});
test('a long answer survives chunk boundaries intact, including supplementary characters',()=>{
  const text='a'.repeat(299)+'😀'+'世界'.repeat(13000);
  const parts=speechChunks(text);
  assert.equal(parts.join(''),text);
  assert.ok(parts.every(p=>p.length<=300&&!/[\ud800-\udbff]$/.test(p)));
});

test('from settings, test the unsaved service without sending, save and reopen with speech and speed settings',async()=>{
  const {open,voice,bodies}=await fixture();
  let c=await open(true);
  assert.equal(c.canReadReply(),false);
  c.navigateHub('settings');assert.ok(c.openSettingsCategory('Assistant'));assert.ok(c.openLinePage('SpeechSettings'));
  assert.ok(c.openLinePage('SpeechRecognition'));
  let result='';c.previewRecognition(text=>{result=text;});await spin();voice.result('check');voice.status('','completed');
  assert.equal(result,'check');assert.equal(c.snapshot().chat.input,'');
  await c.saveVoiceSettings({recognition:false});c.back();
  assert.ok(c.openLinePage('SpeechSynthesis'));c.previewSpeech('preview',1.7);
  assert.equal(voice.speed,1.7);assert.deepEqual(voice.played,['preview']);
  assert.equal(c.snapshot().voice.preferences.speed,1);
  c.back();assert.equal(c.snapshot().voice.phase,'idle');
  c.previewSpeech('late',1);assert.deepEqual(voice.played,['preview']);
  assert.ok(c.openLinePage('SpeechSynthesis'));
  await c.saveVoiceSettings({synthesis:true,speed:1.3});
  c=await open(true);assert.equal(c.canReadReply(),true);assert.equal(c.snapshot().voice.preferences.speed,1.3);
  c.dictate();assert.equal(voice.starts,1);assert.equal(bodies.length,0);
});
test('preference writes serialize, fail closed, and never replace corrupt data',async()=>{
  let raw='broken',writes=0;
  const repo=new VoicePreferencesRepository({read:async()=>raw,write:async value=>{writes++;raw=value;}});
  await assert.rejects(repo.load());await assert.rejects(repo.save({recognition:false}));
  assert.equal(raw,'broken');assert.equal(writes,0);
  raw='';await repo.load();assert.deepEqual(repo.snapshot(),voiceDefaults());
  await assert.rejects(repo.save({speed:10}));await assert.rejects(repo.save({speed:NaN}));assert.equal(writes,0);
  await Promise.all([repo.save({synthesis:true}),repo.save({speed:0.7})]);
  assert.deepEqual(repo.snapshot(),{...voiceDefaults(),synthesis:true,speed:0.7});
  assert.equal(writes,2);
});

test('continuous dialogue reads a single matching completed answer, reopens after playback, and never treats a confirmation as a command',async()=>{
  const {open,voice,bodies}=await fixture();
  let c=await open(true);
  await c.saveVoiceSettings({synthesis:true,speed:1.5,autoSpeak:true,continuous:true});
  c=await open(true);assert.equal(voice.starts,0);c.startVoiceConversation();await spin();
  assert.equal(c.snapshot().voice.continuous,true);
  voice.result('tell me');voice.status('','completed');await spin();await c.runtime.idle();
  assert.equal(voice.speed,1.5);assert.equal(voice.starts,1);
  assert.deepEqual(voice.played,['answer']);assert.equal(c.snapshot().voice.phase,'playing');
  const stale=voice.playback;voice.playback('','completed');await spin();
  assert.equal(voice.starts,2);assert.equal(c.snapshot().voice.phase,'listening');
  stale('','completed');assert.equal(voice.starts,2);
  voice.result('one more');voice.status('','completed');await spin();await c.runtime.idle();
  assert.equal(bodies.length,2);assert.deepEqual(voice.played,['answer','answer']);
  voice.playback('','completed');await spin();
  voice.result('确认。');voice.status('','completed');await spin();
  assert.equal(c.snapshot().voice.phase,'idle');assert.equal(bodies.length,2);
  assert.equal(c.snapshot().chat.input,'确认。');await c.flush();
  c=await open(true);assert.equal(c.snapshot().chat.rows.length,2);
  assert.equal(c.snapshot().chat.input,'确认。');assert.equal(c.snapshot().voice.phase,'idle');
  c.startVoiceConversation();assert.equal(voice.starts,3);
});
test('continuous listening closes on silence, stop phrase and background, and no callback restarts it',async t=>{
  t.mock.timers.enable({apis:['setTimeout']});
  const {open,voice,bodies}=await fixture();const c=await open(true);
  await c.saveVoiceSettings({synthesis:true,autoSpeak:true});
  c.startVoiceConversation();await spin();
  t.mock.timers.tick(7999);assert.equal(c.snapshot().voice.phase,'listening');
  t.mock.timers.tick(1);assert.equal(c.snapshot().voice.phase,'idle');
  voice.result('ignored');voice.status('','completed');
  c.startVoiceConversation();await spin();voice.result("That's all!");voice.status('','completed');
  assert.equal(c.snapshot().voice.phase,'idle');assert.equal(bodies.length,0);
  c.startVoiceConversation();await spin();voice.result('continue');voice.status('','completed');
  await spin();await c.runtime.idle();
  assert.equal(c.snapshot().voice.phase,'playing');
  c.foreground(false);c.foreground(true);voice.playback('','completed');
  assert.equal(c.snapshot().voice.phase,'idle');assert.equal(voice.starts,3);
});
test('automatic reading is only for a spoken question and an ordinary hold does not silently open another microphone',async()=>{
  const {open,voice}=await fixture();const c=await open(true);
  await c.saveVoiceSettings({synthesis:true,autoSpeak:true});
  c.draft('typed');await c.send();await c.runtime.idle();
  assert.deepEqual(voice.played,[]);
  c.dictate(true);await spin();voice.result('held');await c.voice.finish();voice.status('','completed');
  await spin();await c.runtime.idle();assert.deepEqual(voice.played,['answer']);
  voice.playback('','completed');await spin();assert.equal(voice.starts,1);
  await c.saveVoiceSettings({continuous:false});c.startVoiceConversation();assert.equal(voice.starts,1);
});

test('the desktop voice action waits for a visible user tap even on warm launch and recent-chat routes never send',async()=>{
  const {open,voice,bodies}=await fixture();const c=await open(true);
  c.draft('first');await c.send();await c.runtime.idle();const first=c.snapshot().chat.id;
  c.foreground(false);assert.ok(await c.launchFromDesktop('voice',''));assert.equal(voice.starts,0);
  c.foreground(true);assert.equal(c.snapshot().voice.phase,'prompt');assert.equal(voice.starts,0);
  c.dictate();await spin();assert.equal(voice.starts,1);assert.equal(c.snapshot().voice.phase,'listening');
  assert.ok(await c.launchFromDesktop('recent',first));assert.equal(c.snapshot().voice.phase,'idle');
  assert.equal(c.snapshot().chat.rows[0].reply,'answer');assert.equal(bodies.length,1);
});

test('Android speed choices are ordered, preserve legacy settings and never round quarter speeds',()=>{
  const defaults=[0.5,0.75,1,1.25,1.5,2];
  for(const speed of defaults)assert.deepEqual(speechSpeedChoices(speed),defaults);
  assert.deepEqual(speechSpeedChoices(1.3),[0.5,0.75,1,1.25,1.3,1.5,2]);
  assert.deepEqual(defaults.map(speechSpeedLabel),['0.5×','0.75×','1.0×','1.25×','1.5×','2.0×']);
  for(const speed of [NaN,0.25,Infinity,3])assert.deepEqual(speechSpeedChoices(speed),defaults);
});

test('assistant dictation belongs to a single visible panel and never sends or changes the chat draft',async()=>{
  const {voice,open,bodies}=await fixture(),c=await open(true);
  c.draft('my draft');
  const results:string[]=[],accept=(value:string)=>{results.push(value);};
  c.dictateAssistant(accept);assert.equal(voice.starts,0);
  assert.ok(c.openAssistant49());assert.equal(voice.starts,0);
  c.dictateAssistant(accept);await spin();
  assert.equal(c.snapshot().voice.phase,'listening');
  const staleResult=voice.result,staleStatus=voice.status;
  staleResult('temporary');assert.deepEqual(results,[]);
  c.back();assert.equal(c.snapshot().voice.phase,'idle');
  assert.ok(c.openAssistant49());
  c.dictateAssistant(accept);await spin();
  staleResult('ignored');staleStatus('','completed');staleStatus('not current','failed');
  assert.equal(c.snapshot().voice.phase,'listening');
  voice.result('panel input');await c.voice.finish();voice.status('','completed');voice.status('','completed');
  assert.deepEqual(results,['panel input']);
  assert.equal(c.snapshot().chat.input,'my draft');
  assert.equal(bodies.length,0);
  c.dictateAssistant(accept);await spin();voice.status('denied','failed');
  assert.equal(c.snapshot().voice.phase,'error');
  c.back();assert.equal(c.snapshot().voice.phase,'idle');
  assert.equal(c.snapshot().chat.input,'my draft');
});

test('assistant followups use actual role history, hand off and reopen both turns in normal chat',async()=>{
  const {open,bodies}=await fixture(),c=await open();
  assert.ok(c.openAssistant49());
  await c.ask.submit('one',false,'policy');
  await c.ask.submit('two',false,'policy');
  assert.equal(bodies.length,2);
  const sent=JSON.parse(bodies[1]);
  assert.deepEqual(sent.messages.slice(-3).map((message:{role:string;content:string})=>[message.role,message.content]),
    [['user','one'],['assistant','answer'],['user','two']]);
  assert.ok(!sent.tools?.length);
  assert.equal(await c.ask.prepare(''),true);
  assert.equal(c.snapshot().ask,undefined);
  await c.flush();
  const restored=await open();
  const rows=restored.snapshot().chat.messages.filter(message=>message.kind==='user'||message.kind==='assistant');
  assert.deepEqual(rows.map(row=>row.content),['one','answer','two','answer']);
});

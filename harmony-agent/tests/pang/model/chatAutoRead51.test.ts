// StreamSpeech38Test.kt, SpeechControls.kt and HomeConversationTopBar.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { ChatSentenceReader, type SpokenSentence, SpokenSentences } from '../../../entry/src/main/ets/core/speech/spokenSentences';
import { VoicePreferencesRepository,voiceDefaults } from '../../../entry/src/main/ets/core/speech/voicePreferences';
import type { VoiceDevice,VoiceStatus } from '../../../entry/src/main/ets/core/speech/voiceSession';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';

const notices={code:'写好了一段代码。',table:'给你列了张表。',link:'附上了链接。'};
test('every prefix of Markdown omits destinations, code and table cells, with non-overlapping source offsets',()=>{
  const splitter=new SpokenSentences(notices);
  const input='出发。\n```txt\nhidden。\n```\n\n| 时间 | 地点 |\n| --- | --- |\n| hidden | hidden |\n\n'+
    '参看[hidden](https://example.invalid/hidden)。还有 `hidden`。https://example.invalid/test?hidden\n结束';
  const result:SpokenSentence[]=[];
  for(let i=1;i<=input.length;i++)result.push(...splitter.feed(input.slice(0,i),false));
  result.push(...splitter.feed(input,true));
  const read=result.map(r=>r.text).join('');
  for(const label of ['出发','代码','链接','表','结束'])assert.ok(read.includes(label),read);
  for(const secret of ['hidden','example','invalid','时间','地点'])assert.ok(!read.includes(secret),read);
  assert.ok(result.every((r,i)=>!i||result[i-1].end<=r.start));
  assert.deepEqual(splitter.feed(input,true),[]);
});
test('wait for complete sentences, do not split decimals or replay text after a rewrite',()=>{
  const splitter=new SpokenSentences(notices);
  assert.deepEqual(splitter.feed('Wait 2.5',false),[]);
  assert.deepEqual(splitter.feed('Wait 2.5 minutes. Next',false).map(r=>r.text),['Wait 2.5 minutes.']);
  assert.deepEqual(splitter.feed('Wait 2.5 minutes. Next',false),[]);
  assert.deepEqual(splitter.feed('Changed.',true),[]);
  assert.deepEqual(new SpokenSentences(notices).feed('x'.repeat(30001),true),[]);
});
test('queued speech advances in order, ignores duplicate completion, and stops consuming updates after user stop',()=>{
  for(let i=0;i<10;i++){
    const spoken:string[]=[],done:(()=>void)[]=[];
    const reader=new ChatSentenceReader('chat','turn',notices,(text,next)=>{spoken.push(text);done.push(next);});
    reader.observe('chat','idle','turn','第一句。第二');
    assert.deepEqual(spoken,['第一句。']);
    reader.observe('chat','playing','turn','第一句。第二句！还没');
    reader.finish('第一句。第二句！还没说完');
    assert.deepEqual(spoken,['第一句。']);
    done[0]();done[0]();assert.deepEqual(spoken,['第一句。','第二句！']);
    if(i%2===0){
      reader.observe('chat','idle','turn');done[1]();
      assert.deepEqual(spoken,['第一句。','第二句！']);
    }else{
      done[1]();done[2]();assert.deepEqual(spoken,['第一句。','第二句！','还没说完']);
    }
    assert.equal(reader.active,false);
    reader.finish('reply after the end.');assert.equal(spoken.length,i%2===0?2:3);
  }
});
class Store{
  raw='';writes=0;deny=false;
  async read(){return this.raw;}
  async write(value:string){if(this.deny)throw Error('permission denied');this.raw=value;this.writes++;}
}
class Speaker implements VoiceDevice{
  available=true;played:string[]=[];speed=0;
  playback:VoiceStatus=()=>{};
  foreground(_active:boolean):void{}
  async start(){throw Error('automatic chat reading must not listen');}
  async finish(){}
  cancel():void{}
  async speak(text:string,status:VoiceStatus,speed:number){
    this.speed=speed;this.played.push(text);this.playback=status;status('','started');
  }
  pause():void{}
  resume():void{}
  stopSpeaking():void{}
}
async function fixture(streaming=false){
  let serial=0;
  const uuid=()=>String(++serial),prefs=new Store(),db=new Store(),draft=new Store(),speaker=new Speaker();
  const profiles=new ProfileRepository(new Store(),{put:async()=>{},get:async()=>'',remove:async()=>{}},uuid);
  await profiles.load();
  await profiles.save({id:'',protocol:'chat_completions',name:'service',baseUrl:'https://example.invalid/v1',
    model:'m',models:['m'],streaming,screenshots:false,allowInsecureHttp:false},'',false);
  let respond=async()=> 'First. Last';
  async function open(){
    const chats=new ConversationRepository(db,uuid),drafts=new DraftRepository(draft);
    const c=new FoundationController({chats,drafts,profiles,uuid,voice:speaker,voicePreferences:new VoicePreferencesRepository(prefs),
      load:async()=>{await chats.load();await drafts.load();},
      transport:()=>({post:async()=>JSON.stringify({choices:[{message:{role:'assistant',content:await respond()},finish_reason:'stop'}]}),
        cancel(){}})});
    await c.initialize();return c;
  }
  return {prefs,speaker,open,reply:(handler:()=>Promise<string>)=>{respond=handler;}};
}
interface Picker{
  controller:FoundationController;presetGeneration:number;saving:boolean;autoReadFailed:boolean;toggleAutoRead():Promise<void>;
}
function picker(c:FoundationController):Picker{
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/model/AgentModelPicker.ets',import.meta.url),'utf8');
  const logic=source.slice(source.indexOf('  private async toggleAutoRead()'),source.indexOf('  aboutToAppear()',source.indexOf('  private async toggleAutoRead()')));
  const js=transpileModule('export class Picker{'+logic+'}',{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
  const result={} as {Picker:new()=>Picker};
  new Function('exports',js)(result);
  return Object.assign(new result.Picker(),{controller:c,presetGeneration:1,saving:false,autoReadFailed:false});
}
async function question(c:FoundationController,text:string){
  c.draft(text);await c.send();await c.runtime.idle();await c.flush();
}
test('picker error preserves old values, retry toggles only chat speech, reopening is silent until a new typed answer',async()=>{
  const {prefs,speaker,open}=await fixture();
  prefs.raw=JSON.stringify({...voiceDefaults(),autoSpeak:true,synthesis:true,speed:1.5});
  let c=await open();
  await question(c,'old settings');assert.deepEqual(speaker.played,[]);
  c.chooseModel();assert.equal(c.snapshot().sheet,'models');
  const component=picker(c);
  prefs.deny=true;const before=prefs.raw;
  await component.toggleAutoRead();assert.equal(component.autoReadFailed,true);
  assert.equal(prefs.raw,before);assert.equal(component.saving,false);
  prefs.deny=false;await Promise.all([component.toggleAutoRead(),component.toggleAutoRead()]);
  assert.equal(component.autoReadFailed,false);assert.equal(prefs.writes,1);
  assert.equal(c.snapshot().voice.preferences.chatAutoSpeak,true);
  assert.equal(c.snapshot().voice.preferences.autoSpeak,true);
  c.back();await c.saveVoiceSettings({autoSpeak:false});c=await open();
  assert.equal(c.snapshot().voice.preferences.autoSpeak,false);
  assert.equal(c.snapshot().voice.preferences.chatAutoSpeak,true);
  assert.deepEqual(speaker.played,[]);
  await question(c,'new question');assert.deepEqual(speaker.played,['First.']);
  assert.equal(speaker.speed,1.5);assert.equal(c.snapshot().voice.continuous,false);
  speaker.playback('','completed');assert.deepEqual(speaker.played,['First.','Last']);
  speaker.playback('','completed');assert.equal(c.snapshot().voice.phase,'idle');
  c.chooseModel();await picker(c).toggleAutoRead();c.back();
  c=await open();assert.equal(!!c.snapshot().voice.preferences.chatAutoSpeak,false);
  await question(c,'silent again');assert.deepEqual(speaker.played,['First.','Last']);
});
test('background, answer failure and a manual playback stop never trigger deferred speech',async()=>{
  const {open,reply,speaker}=await fixture();const c=await open();
  await c.saveVoiceSettings({synthesis:true,chatAutoSpeak:true});
  let finish=()=>{};
  reply(async()=>{await new Promise<void>(resolve=>{finish=resolve;});return 'background answer';});
  c.draft('background');await c.send();await new Promise<void>(resolve=>setImmediate(resolve));
  c.foreground(false);c.foreground(true);finish();await c.runtime.idle();
  assert.deepEqual(speaker.played,[]);
  reply(async()=>{throw Error('unavailable');});await question(c,'failure');assert.deepEqual(speaker.played,[]);
  reply(async()=> 'First. Never after stop');await question(c,'try again');assert.deepEqual(speaker.played,['First.']);
  const late=speaker.playback;c.voice.stop();late('','completed');
  assert.deepEqual(speaker.played,['First.']);
});
test('an invalid stored speech option does not silently become a preference or overwrite its document',async()=>{
  const store=new Store();
  store.raw=JSON.stringify({...voiceDefaults(),chatAutoSpeak:'yes'});
  const prefs=new VoicePreferencesRepository(store);
  await assert.rejects(prefs.load(),/speech preferences/);
  assert.equal(prefs.ready,false);assert.equal(store.writes,0);
});
test('a typed streaming turn speaks its complete sentence before the last chunk and skips the unseen suffix on leaving chat',async()=>{
  for(const leave of [false,true]){
    const {open,speaker}=await fixture(true);
    const c=await open();await c.saveVoiceSettings({synthesis:true,chatAutoSpeak:true});
    c.ports.continueCurrentTextInBackground=true;
    let finish=()=>{};
    const arrived=new Promise<void>(resolve=>{
      const off=c.subscribe(()=>{
        if(c.snapshot().chat.rows.at(-1)?.reply==='第一句。末'){off();resolve();}
      });
    });
    const gate=new Promise<void>(resolve=>{finish=resolve;});
    c.ports.transport=()=>({
      post:async()=>{throw Error('expected a stream');},
      stream:async(_url,_headers,_body,chunk)=>{
        const text=(content:string)=>'data: '+JSON.stringify({choices:[{delta:{content},finish_reason:null}]})+'\n\n';
        chunk(text('第一句。末'));await gate;
        chunk(text('尾'));
        chunk('data: {"choices":[{"delta":{},"finish_reason":"stop"}]}\n\ndata: [DONE]\n\n');
      },
      cancel(){}
    });
    c.draft('new answer');await c.send();await arrived;
    assert.deepEqual(speaker.played,['第一句。']);assert.equal(c.runtime.active(),true);
    const done=speaker.playback;
    if(leave){c.foreground(false);c.foreground(true);}
    finish();await c.runtime.idle();done('','completed');
    assert.deepEqual(speaker.played,leave?['第一句。']:['第一句。','末尾']);
    assert.equal(c.snapshot().chat.rows.at(-1)?.reply,'第一句。末尾');
  }
});

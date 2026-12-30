// Qwen short audio + OSS file transcription wire compatibility with agent/voice/FileSpeechRecognition.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { createHash,createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { CloudSpeech,CloudSpeechStore,SpeechCrypto,SpeechEngine,SpeechHttp,CloudAccount,asWav,cloudReady,emptyCloud } from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import { VoiceDevice,VoiceStatus } from '../../../entry/src/main/ets/core/speech/voiceSession';
import { VoicePreferencesRepository,voiceDefaults } from '../../../entry/src/main/ets/core/speech/voicePreferences';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

const crypto:SpeechCrypto={
  encode:text=>new TextEncoder().encode(text),
  base64:bytes=>Buffer.from(bytes).toString('base64'),
  sha256:async text=>createHash('sha256').update(text).digest('hex'),
  hmac:async(key,text)=>createHmac('sha256',key).update(text).digest()
};
const document=(raw='')=>({read:async()=>raw,write:async(value:string)=>{raw=value;}});
const account:CloudAccount={international:false,key:'fixture-api',oss:{...emptyCloud().oss,
  bucket:'synthetic-bucket',accessId:'fixture-access',accessSecret:'fake-signing-only'}};
const id=()=> '11111111-2222-4333-8444-555555555555';
const now=()=>Date.UTC(2026,1,12,14,23,56);
const pcm=new Uint8Array(3200);
function credentials(){
  const pointer=document(),assets=new Map<string,string>();
  let serial=0;
  const open=()=>new CloudSpeechStore(pointer,{
    async get(alias){return assets.get(alias)||'';},
    async put(alias,text){assets.set(alias,text);},
    async remove(alias){assets.delete(alias);}
  },()=>String(++serial));
  return {pointer,assets,open};
}

test('credential rotation stores no API key or OSS config in documents, failure keeps previous settings, legacy voice preferences stay on system',async()=>{
  const {open,pointer,assets}=credentials(),store=open();
  assert.deepEqual(await store.read(),emptyCloud());
  await Promise.all([store.save({key:account.key}),store.save({oss:account.oss})]);
  assert.deepEqual(await open().read(),account);assert.equal(assets.size,1);
  assert.equal(await pointer.read(),'speech-2');
  pointer.write=async()=>{throw Error('no space');};
  await assert.rejects(store.save({key:'new-key'}));
  assert.deepEqual(await open().read(),account);assert.equal(assets.size,1);
  const legacy=new VoicePreferencesRepository(document(JSON.stringify({...voiceDefaults(),engine:undefined})));
  await legacy.load();assert.equal(legacy.snapshot().engine,'system');
  await assert.rejects(legacy.save({engine:'invented' as SpeechEngine}));
  assert.equal(legacy.snapshot().engine,'system');
});

test('Qwen HTTP and OSS file task complete against a local service using a private, time-limited WAV and no auth on the download',async t=>{
  const journal=document(),service=new CloudSpeech(crypto,journal,id,now);
  const hits:{method:string;url:string;auth:string;body:Buffer;acl?:string;async?:string;pending:string}[]=[];
  let polls=0;
  const server=createServer(async(req,res)=>{
    const parts:Buffer[]=[];
    for await(const chunk of req)parts.push(Buffer.from(chunk));
    const url=String(req.headers['x-fixture-url']);
    hits.push({method:req.method!,url,auth:req.headers.authorization||'',body:Buffer.concat(parts),
      acl:req.headers['x-oss-object-acl'] as string,async:req.headers['x-dashscope-async'] as string,pending:await journal.read()});
    let response:object={};
    if(url.endsWith('/chat/completions'))response={choices:[{message:{content:' short result '}}]};
    if(url.endsWith('/asr/transcription'))response={output:{task_id:'fake-45'}};
    if(url.endsWith('/tasks/fake-45'))response={output:++polls===1?{task_status:'PENDING'}:
      {task_status:'SUCCEEDED',result:{transcription_url:'https://results.oss-cn-beijing.aliyuncs.com/synthetic.json'}}};
    if(url.endsWith('synthetic.json'))response={transcripts:[{text:'row 1'},{text:'row 2'}]};
    res.end(JSON.stringify(response));
  });
  await new Promise<void>(resolve=>server.listen(0,'127.0.0.1',()=>resolve()));
  t.after(()=>{server.closeAllConnections();server.close();});
  const address=server.address();assert.ok(address&&typeof address==='object');
  const http:SpeechHttp={pause:async()=>{},async send(method,url,headers,body){
    const response=await fetch('http://127.0.0.1:'+address.port,{method,headers:{...headers,'x-fixture-url':url},
      body:typeof body==='string'?body:body?new Uint8Array(body).buffer:undefined,redirect:'error'});
    return response.text();
  }};
  assert.equal(await service.transcribe('flash',{...account,international:true},pcm,http,()=>true),'short result');
  assert.equal(await service.transcribe('file',account,pcm,http,()=>true),'row 1\nrow 2');
  assert.deepEqual(hits.map(h=>h.method),['POST','PUT','POST','GET','GET','GET','DELETE']);
  assert.equal(hits[0].url,'https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions');
  const flash=JSON.parse(hits[0].body.toString());
  assert.equal(flash.model,'qwen3-asr-flash');
  assert.equal(flash.messages[0].content[0].input_audio.data,'data:audio/wav;base64,'+hits[1].body.toString('base64'));
  const wav=hits[1].body;
  assert.equal(wav.toString('ascii',0,4),'RIFF');assert.equal(wav.readUInt32LE(24),16000);
  assert.equal(wav.readUInt16LE(34),16);assert.equal(wav.readUInt16LE(22),1);
  assert.equal(wav.readUInt32LE(40),pcm.length);assert.deepEqual(wav.subarray(44),Buffer.from(pcm));
  assert.equal(hits[1].url,'https://synthetic-bucket.oss-cn-beijing.aliyuncs.com/eta-speech/'+id()+'.wav');
  assert.equal(hits[1].acl,'private');assert.match(hits[1].pending,/11111111-2222/);
  assert.doesNotMatch(hits[1].pending,/synthetic-bucket|fixture-api|fixture-access|fake-signing-only/);
  assert.equal(hits[2].async,'enable');
  const job=JSON.parse(hits[2].body.toString()),source=new URL(job.input.file_url);
  assert.equal(job.model,'qwen3-asr-flash-filetrans');assert.equal(source.origin+source.pathname,hits[1].url);
  assert.equal(source.searchParams.get('x-oss-expires'),'900');
  assert.equal(source.searchParams.get('x-oss-credential'),'fixture-access/20260212/cn-beijing/oss/aliyun_v4_request');
  assert.match(source.searchParams.get('x-oss-signature')!,/^[a-f0-9]{64}$/);
  assert.equal(hits[1].url,hits[6].url);
  for(const index of [0,2,3,4])assert.equal(hits[index].auth,'Bearer fixture-api');
  for(const index of [1,6])assert.match(hits[index].auth,/^OSS4-HMAC-SHA256 Credential=fixture-access\/20260212\/cn-beijing\/oss\/aliyun_v4_request, Signature=[a-f0-9]{64}$/);
  assert.equal(hits[5].auth,'');assert.equal(await journal.read(),'[]');
});

test('cancellation while uploading suppresses submission, failed cleanup survives restart and only retries for the same bucket and account',async()=>{
  const journal=document(),events:string[]=[];let alive=true;
  const http:SpeechHttp={pause:async()=>{},async send(method){
    events.push(method);
    if(method==='PUT')alive=false;
    if(method==='DELETE')throw Error('offline');
    return '{}';
  }};
  await assert.rejects(new CloudSpeech(crypto,journal,id,now).transcribe('file',account,pcm,http,()=>alive),/cancelled/);
  assert.deepEqual(events,['PUT','DELETE']);assert.match(await journal.read(),/\.wav/);
  const reopened=new CloudSpeech(crypto,journal,id,now);
  await reopened.retry(http,{...account.oss,bucket:'another'});assert.equal(events.length,2);
  await reopened.retry({...http,async send(method){events.push(method);return '';}},account.oss);
  assert.deepEqual(events,['PUT','DELETE','DELETE']);assert.equal(await journal.read(),'[]');
});

test('untrusted links, malformed config, empty audio and missing cleanup storage fail closed without fallback or token disclosure',async()=>{
  for(const bad of [{bucket:'bad/path'},{prefix:'../'},{endpoint:'https://other.example'},{accessSecret:'x\ny'}])
    assert.equal(cloudReady('file',{...account,oss:{...account.oss,...bad}}),false);
  assert.equal(cloudReady('flash',{...account,key:'x\ny'}),false);
  for(const size of [0,3,1920002])assert.throws(()=>asWav(new Uint8Array(size)));
  const events:string[]=[];
  const http:SpeechHttp={pause:async()=>{},async send(method,url){
    events.push(method);assert.ok(!url.includes('example.test'));
    if(method==='POST')return JSON.stringify({output:{task_id:'abc'}});
    if(method==='GET')return JSON.stringify({output:{task_status:'SUCCEEDED',result:{transcription_url:'https://example.test/wrong'}}});
    return '{}';
  }};
  const service=new CloudSpeech(crypto,document(),id);
  await assert.rejects(service.transcribe('system',account,pcm,http,()=>true));
  await assert.rejects(service.transcribe('flash',account,pcm,http,()=>false));
  await assert.rejects(new CloudSpeech(crypto,{read:async()=>'',write:async()=>{throw Error('disk');}},id).transcribe('file',account,pcm,http,()=>true));
  assert.equal(events.length,0);
  await assert.rejects(service.transcribe('file',account,pcm,http,()=>true),/speech result/);
  assert.deepEqual(events,['PUT','POST','GET','DELETE']);
});

test('home → cloud recognition → unsaved test → save → restart → one tap only, cancellation discards results without switching providers',async()=>{
  const {open}=credentials(),prefs=document();
  const starts:SpeechEngine[]=[];
  let finishCount=0,result:(text:string)=>void=()=>{},status:VoiceStatus=()=>{};
  const device:VoiceDevice={
    available:true,cloudAvailable:true,foreground(){},cancel(){},stopSpeaking(){},pause(){},resume(){},speak:async()=>{},
    async start(accept,update,engine='system'){starts.push(engine);result=accept;status=update;},
    async finish(){finishCount++;status('','processing');}
  };
  async function reopen(){
    const c=new FoundationController({...previewController().ports,voice:device,cloudSpeech:open(),voicePreferences:new VoicePreferencesRepository(prefs)});
    await c.initialize();assert.equal(c.snapshot().ready,true,c.snapshot().error);return c;
  }
  let c=await reopen();
  assert.equal(c.snapshot().voice.preferences.engine,'system');
  c.navigateHub('settings');assert.ok(c.openSettingsCategory('Assistant'));
  assert.ok(c.openLinePage('SpeechSettings'));assert.ok(c.openLinePage('SpeechRecognition'));
  assert.ok(c.openLinePage('SpeechOss'));c.back();
  await assert.rejects(c.saveVoiceSettings({engine:'file'}));
  assert.equal(starts.length,0);
  let testResult='';
  c.previewRecognition(t=>{testResult=t;},'flash',account);
  await new Promise(resolve=>setImmediate(resolve));
  await c.voice.finish();result('trial');status('','completed');
  assert.equal(testResult,'trial');assert.equal(c.snapshot().chat.input,'');
  assert.equal(c.snapshot().voice.preferences.engine,'system');
  await c.ports.cloudSpeech!.save(account);
  await c.saveVoiceSettings({engine:'file',recognition:true,synthesis:true,autoSpeak:true,continuous:true});
  c=await reopen();assert.equal(c.snapshot().voice.preferences.engine,'file');
  assert.doesNotMatch(JSON.stringify(c.snapshot())+await prefs.read(),/fixture-api|fixture-access|fake-signing-only/);
  c.startVoiceConversation();assert.deepEqual(starts,['flash']);
  c.dictate();await new Promise(resolve=>setImmediate(resolve));assert.deepEqual(starts,['flash','file']);
  c.foreground(false);result('ignored');status('','completed');
  assert.equal(c.snapshot().chat.input,'');assert.equal(finishCount,1);
  c.foreground(true);c.dictate();await new Promise(resolve=>setImmediate(resolve));
  await c.voice.finish();status('network unavailable','failed');assert.equal(c.snapshot().voice.phase,'error');
  assert.deepEqual(starts,['flash','file','file']);
  c.dictate();await new Promise(resolve=>setImmediate(resolve));
  await c.voice.finish();result('draft text');status('','completed');
  assert.equal(c.snapshot().chat.input,'draft text');assert.equal(c.snapshot().chat.rows.length,0);
  await c.saveVoiceSettings({engine:'system'});c.dictate();
  assert.deepEqual(starts,['flash','file','file','file','system']);
});
test('native integration keeps ASSET credentials masked, limits recording to explicit foreground gestures and never follows redirects',()=>{
  const src=new URL('../../../entry/src/main/ets/',import.meta.url);
  const read=(file:string)=>readFileSync(new URL(file,src),'utf8');
  const cloud=read('platform/CloudVoiceDevice.ets');
  assert.match(cloud,/async start\([\s\S]*requestPermissionsFromUser[\s\S]*token!==this\.generation\|\|!this\.visible[\s\S]*createAudioCapturer/);
  assert.match(cloud,/maxRedirects:0/);assert.match(cloud,/sdkApiVersion<23/);
  assert.match(cloud,/async finish\([\s\S]*this\.service\.transcribe/);
  assert.doesNotMatch(cloud,/console\.|hilog|fileIo|this\.finish\(\)/);
  assert.match(read('platform/FoundationHost.ets'),/new CloudSpeechStore\(.*new AssetSecretStorage/);
  const settings=read('ui/pang/media/SpeechSettingsScreen.ets');
  for(const key of ['speech_asr_note_flash','speech_asr_note_file','speech_oss_note','speech_test_note','microphone_reason'])
    assert.ok(settings.includes('app.string.'+key));
  assert.match(read('ui/pang/media/SpeechOssScreen.ets'),/InputType.Password[\s\S]*enableAutoFill\(false\)/);
});

test('speech preferences keep long input without changing Android bucket and header checks',async()=>{
  const {open}=credentials();
  const full={...account,key:'k'.repeat(401),oss:{...account.oss,prefix:'p'.repeat(410)+'/',accessId:'i'.repeat(129),accessSecret:'s'.repeat(410)}};
  await open().save(full);
  assert.deepEqual(await open().read(),full);
  assert.equal(cloudReady('file',full),true);
  for(const change of [{bucket:'a'.repeat(64)},{prefix:'../'},{accessId:'new\nline'},{accessSecret:'space here'}]){
    await assert.rejects(open().save({oss:{...full.oss,...change}}));
    assert.deepEqual(await open().read(),full);
  }
});

test('file transcription accepts Android task identifiers and keeps polling beyond 80 requests within five minutes',async()=>{
  for(const task of ['normal','abc-_'+ 'a'.repeat(192)]){
    let elapsed=0,polls=0;
    const journal=document(),service=new CloudSpeech(crypto,journal,id,()=>now()+elapsed);
    const http:SpeechHttp={pause:async()=>{elapsed+=1500;},async send(method,url){
      if(method==='POST')return JSON.stringify({output:{task_id:task}});
      if(method==='GET'&&url.endsWith('/'+task)){
        polls++;
        return JSON.stringify({output:polls<=80?{task_status:'RUNNING'}:
          {task_status:'SUCCEEDED',result:{transcription_url:'https://fixture.aliyuncs.com/result.json'}}});
      }
      if(method==='GET'){
        assert.equal(url,'https://fixture.aliyuncs.com/result.json');
        return JSON.stringify({transcripts:[{text:'后续文字'}]});
      }
      return '';
    }};
    assert.equal(await service.transcribe('file',account,pcm,http,()=>true),'后续文字');
    assert.equal(polls,81);assert.equal(await journal.read(),'[]');
  }
});

test('the five-minute Android time budget includes upload and polling delays, and timeout still removes the recording',async()=>{
  let elapsed=0;
  const events:string[]=[],journal=document(),service=new CloudSpeech(crypto,journal,id,()=>now()+elapsed);
  const http:SpeechHttp={pause:async()=>{elapsed+=1500;},async send(method){
    events.push(method);
    if(method==='PUT')elapsed+=22000;
    if(method==='POST'){elapsed+=276000;return JSON.stringify({output:{task_id:'job'}});}
    if(method==='GET')return JSON.stringify({output:{task_status:'RUNNING'}});
    return '';
  }};
  await assert.rejects(service.transcribe('file',account,pcm,http,()=>true),/speech timeout/);
  assert.deepEqual(events,['PUT','POST','GET','DELETE']);
  assert.equal(await journal.read(),'[]');
});

test('a failed object cleanup survives reopen and does not block the next deletion or next recording',async()=>{
  const journal=document();
  const next='22222222-2222-4333-8444-555555555555';
  const previous=[id(),next];
  const failed:SpeechHttp={pause:async()=>{},async send(){throw Error('network');}};
  for(const key of previous){
    await assert.rejects(new CloudSpeech(crypto,journal,()=>key).transcribe('file',account,pcm,failed,()=>true),/network/);
  }
  const calls:string[]=[],reopened=new CloudSpeech(crypto,journal,id);
  const retry:SpeechHttp={pause:async()=>{},async send(method,url){
    assert.equal(method,'DELETE');
    calls.push(url.split('/').at(-1)!);
    if(url.includes(id()))throw Error('denied');
    return '';
  }};
  await reopened.retry(retry,account.oss);
  assert.deepEqual(calls,previous.map(value=>value+'.wav'));
  assert.deepEqual(JSON.parse(await journal.read()).map((row:{name:string})=>row.name),[id()+'.wav']);
  const available:SpeechHttp={pause:async()=>{},async send(method){
    if(method==='POST')return JSON.stringify({choices:[{message:{content:'试音'}}]});
    assert.equal(method,'DELETE');return '';
  }};
  assert.equal(await reopened.transcribe('flash',account,pcm,available,()=>true),'试音');
  await reopened.retry(available,account.oss);assert.equal(await journal.read(),'[]');
});

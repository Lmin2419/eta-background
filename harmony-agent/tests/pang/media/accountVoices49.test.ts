// SpeechAccountVoices.kt / SpeechAccountVoiceSheet.kt @ bc970716.
import assert from 'node:assert/strict';
import test from 'node:test';
import { AccountVoiceQuery, VoiceRequest, filterVoices, voiceCategories, VoiceResponse } from '../../../entry/src/main/ets/core/speech/accountVoices';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { ttsDefaults,ttsRequest } from '../../../entry/src/main/ets/core/speech/providerTts';
function ok(value:object):VoiceResponse{return {status:200,body:JSON.stringify(value)};}
test('Gemini resolves both casing variants, collects pages once and searches all four attributes',async()=>{
  const requests:VoiceRequest[]=[];
  const data=await new AccountVoiceQuery().request('gemini','https://service.example/',' demo ',async input=>{
    requests.push(input);
    if(requests.length===1)return ok({next_page_token:'a/b +c',voices:[{name:'voices/Kore',type:'prebuilt',display_name:'First',language_code:'fr-FR'},
      {id:'voice_made',languageCode:'en-US',description:['Soft','High']}]});
    return ok({nextPageToken:'a/b +c',voices:[{voiceId:'other',gender:'male',accent:'Southern'},{id:'Kore',displayName:'Last'},
      {voice_id:'speaker',displayName:'Cass',type:'REPLICATED'},null,{name:'voices/'}]});
  });
  assert.deepEqual(requests.map(r=>r.url),['https://service.example/v1beta/voices','https://service.example/v1beta/voices?pageToken=a%2Fb%20%2Bc']);
  assert.equal(requests[0].post,undefined);
  assert.deepEqual(requests[1].headers,{'x-goog-api-key':'demo'});
  assert.deepEqual(data.map(v=>v.id),['speaker','voice_made','Kore','other']);
  assert.deepEqual(voiceCategories(data),['cloned','designed','system','other']);
  assert.equal(data[1].description,'Soft；High');assert.equal(data[2].name,'First');assert.equal(data[3].description,'male · Southern');
  for(const [query,id] of [['CAS','speaker'],['aDe','voice_made'],[' SOFT ','voice_made'],['fr','Kore'],['southern','other']])
    assert.deepEqual(filterVoices(data,query,'').map(v=>v.id),[id]);
  assert.deepEqual(filterVoices(data,'soft','system'),[]);
  assert.deepEqual(filterVoices(data,'','cloned'),data.slice(0,1));
  assert.deepEqual(filterVoices(data,'','no longer available'),data);
});
test('MiniMax prioritizes cloned voices over design and system duplicates, respecting the Android catalog limits',async()=>{
  const data=await new AccountVoiceQuery().request('minimax','https://service.example','demo',async input=>{
    assert.deepEqual(input,{url:'https://service.example/v1/get_voice',headers:{Authorization:'Bearer demo','Content-Type':'application/json'},post:'{"voice_type":"all"}'});
    return ok({voice_cloning:[{voice_id:' a ',voice_name:'Custom',description:'x'.repeat(162)}],
      voice_generation:[{voice_id:'a'},{voice_id:'b',description:['Light','',' Slow ']}],
      system_voice:Array.from({length:600},(_,i)=>({voice_id:String(i)}))});
  });
  assert.equal(data.length,500);assert.equal(data[0].description.length,160);
  assert.equal(data[0].name,'Custom');assert.equal(data[1].description,'Light；Slow');assert.equal(data[1].name,'b');
  assert.equal(data.at(-1)?.id,'497');
  let pages=0;
  const gemini=await new AccountVoiceQuery().request('gemini','https://service.example','demo',async()=>{
    pages++;return ok({voices:[{id:String(pages)}],nextPageToken:String(pages)});
  });
  assert.equal(pages,5);assert.equal(gemini.length,5);
});
test('Dismiss and provider changes cancel transport and stale pages cannot reach the new list',async()=>{
  const catalog=new AccountVoiceQuery();
  let aborted=0;
  const hanging=()=>catalog.request('gemini','https://service.example','demo',async(_request,onCancel)=>{
    onCancel(()=>aborted++);return new Promise<VoiceResponse>(()=>{});
  });
  const first=hanging();const second=hanging();catalog.cancel();
  await Promise.all([assert.rejects(first,/cancelled/),assert.rejects(second,/cancelled/)]);
  assert.equal(aborted,2);
  assert.deepEqual(await catalog.request('minimax','https://service.example','demo',async()=>ok({})),[]);
});
test('Connection and provider errors expose only error codes and never submit keys to malformed endpoints',async()=>{
  const query=new AccountVoiceQuery();
  for(const [url,key] of [['http://service.example','demo'],['https://s@example.com','demo'],['https://service.example?x=1','demo'],
    ['https://service.example','bad\nkey'],['https://service.example',' ']]){
    await assert.rejects(query.request('gemini',url,key,async()=>assert.fail('unexpected request')), /url|auth|missing/);
  }
  await assert.rejects(query.request('openai','https://s.example','demo',async()=>ok({})),/unsupported/);
  for(const [status,reason] of [[401,'auth'],[403,'auth'],[429,'rate'],[504,'timeout'],[503,'http 503']] as const){
    await assert.rejects(query.request('gemini','https://s.example','demo',async()=>({status,body:'PRIVATE'})),new RegExp('^Error: '+reason+'$'));
  }
  await assert.rejects(query.request('gemini','https://s.example','demo',async()=>ok({error:{code:401,other:'PRIVATE'}})),/^Error: auth$/);
  await assert.rejects(query.request('minimax','https://s.example','demo',async()=>ok({base_resp:{status_code:1004}})),/^Error: auth$/);
  await assert.rejects(query.request('gemini','https://s.example','demo',async()=>({status:200,body:'bad'})),/unreadable/);
});
test('Preview catalog voice persists through the same cloud store and becomes the outbound voice',async()=>{
  const c=previewController(true);await c.initialize();
  const store=c.ports.cloudSpeech!,connections=ttsDefaults();
  const records=await new AccountVoiceQuery().request('gemini',connections.gemini.baseUrl,'demo',store.voiceLoader);
  assert.equal(records[1].name,'Mist');
  connections.gemini.voice=records[1].id;connections.gemini.key='demo';
  await store.save({tts:connections});
  const recovered=(await store.read()).tts!;
  assert.equal(recovered.gemini.voice,'voice-mist');
  assert.match(ttsRequest('gemini',recovered.gemini,'hello').body,/voice-mist/);
  assert.equal(recovered.minimax.voice,'female-chengshu');
});

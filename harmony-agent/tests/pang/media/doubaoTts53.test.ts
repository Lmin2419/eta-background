// Ported from DoubaoV3SpeechSynthesisTest.kt and SpeechModelCatalogTest.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { allowTtsFallback,DOUBAO_TTS_3,doubaoHttpFailure,doubaoModel,doubaoRoot,doubaoV3Audio,
  doubaoV3Socket,isDoubaoV3,normalizeDoubao } from '../../../entry/src/main/ets/core/speech/doubaoTts';
import { ttsDefaults,ttsRequest,validTts } from '../../../entry/src/main/ets/core/speech/providerTts';
import { needsDoubaoVoiceSelection,voicePresets } from '../../../entry/src/main/ets/core/speech/voiceCatalog';
const conf={...ttsDefaults().doubao,model:'seed-tts-3.0',voice:'sample /a',key:'fictional',legacyAuth:true,appId:'old',subModel:'old'};
const host='https://voice.cn-beijing.volces.com',old='https://openspeech.bytedance.com';
const decode=(value:string)=>Uint8Array.from(Buffer.from(value,'base64'));
const final='{"event":"final","is_final":true,"reason":"TTS_STREAM_FINAL_REASON_CLOSED"}';

test('3.0 model names, previous official domains, user proxy, 2.0 and cloned speech stay distinct',()=>{
  assert.equal(doubaoModel(' SEED-TTS-3.0 '),DOUBAO_TTS_3);
  for(const id of ['seed-tts-3.0','doubao-seed-tts-3.0','dola-seed-tts-3.1']){
    assert.equal(isDoubaoV3(id),true);assert.equal(doubaoRoot(old+'/',id),host);
    assert.equal(doubaoRoot('https://example.invalid/proxy/',id),'https://example.invalid/proxy');
  }
  for(const id of ['seed-tts-2.0','seed-icl-2.0','custom-3.0','']){
    assert.equal(isDoubaoV3(id),false);assert.equal(doubaoRoot(host,id),old);
  }
  assert.equal(doubaoRoot('http://bad.invalid',conf.model),'');
});
test('3.0 requests encode a single voice path segment and only the current credentials and fields',()=>{
  const http=ttsRequest('doubao',conf,'Hello','one','two');
  assert.equal(http.url,host+'/api/v3/text-to-speech/sample%20%2Fa/streaming');
  assert.deepEqual(JSON.parse(http.body),{text:'Hello',model_id:DOUBAO_TTS_3,output_format:{format:'pcm',sample_rate:24000},enable_subtitle:false});
  const headers={'X-Api-Key':'fictional','X-Request-Id':'one'};
  assert.deepEqual(http.headers,{...headers,'Content-Type':'application/json; charset=utf-8'});
  assert.equal(http.doubaoV3,true);
  assert.deepEqual(doubaoV3Socket(conf,'one'),{url:http.url.replace('https:', 'wss:')+'-input',headers});
  for(const voice of ['.','..','', 'bad\rheader'])assert.throws(()=>ttsRequest('doubao',{...conf,voice},'Hello','one','two'));
});
test('old voice vault remains readable, retired IDs need a deliberate new choice',()=>{
  const presets=voicePresets('doubaoV3');
  assert.equal(presets.length,13);for(const id of presets)assert.equal(needsDoubaoVoiceSelection(id),false);
  const voice='multi_female_xiaohe_v3_uranus_bigtts';
  const next=normalizeDoubao({...conf,voice});
  assert.equal(next.voice,'multi_female_xiaohe_taiwan_v3_uranus_bigtts');
  assert.equal(next.model,DOUBAO_TTS_3);assert.equal(next.subModel,'');assert.equal(next.baseUrl,host);
  for(const id of ['multi_female_vv_v3_uranus_bigtts','multi_male_alex_v3_uranus_bigtts',ttsDefaults().doubao.voice]){
    const old={...conf,voice:id};
    assert.equal(validTts('doubao',old,false),true);assert.equal(validTts('doubao',old),false);
    assert.equal(needsDoubaoVoiceSelection(id),true);
    assert.throws(()=>ttsRequest('doubao',old,'Hello','one','two'));
  }
  assert.equal(needsDoubaoVoiceSelection('custom-speaker'),false);
});
test('HTTP JSONL only delivers nonempty whole PCM after final close, even if a frame splits one sample',()=>{
  const body=['{"event":"ready"}','{"event":"alignment"}','{"event":"audio","audio":"AQ=="}',
    '{"event":"audio","audio":"AgME"}','{"event":"final","is_final":true,"reason":"UNKNOWN"}'].join('\r\n')+'\n';
  assert.deepEqual([...doubaoV3Audio(body+final+'\nignored',decode)],[1,2,3,4]);
  for(const input of [body,final,'{"event":"audio","audio":"AQ=="}\n'+final,body+final.replace('true','false')])
    assert.throws(()=>doubaoV3Audio(input,decode),/tts incomplete/);
  assert.throws(()=>doubaoV3Audio(body+'{"event":"error","error":{"code":"voice_access_denied","message":"private"}}',decode),{message:'tts doubao voice_access_denied'});
  assert.throws(()=>doubaoV3Audio('{"event":"audio","audio":"AQ=="}',()=>new Uint8Array(24000*2*180+1)),/tts audio/);
});
test('structured errors never expose bodies or replay a heard prefix, account and setup failures never fall back',()=>{
  for(const code of ['invalid_api_key','voice_access_denied','model_access_denied','insufficient_credits','voice_not_found',
    'model_not_found','rate_limit_exceeded','invalid_parameters','unsupported_model','forbidden']){
    const actual=doubaoHttpFailure(400,JSON.stringify({error:{code,message:'private'}}),true);
    assert.equal(allowTtsFallback(false,actual),false);
    assert.doesNotMatch(actual,/private/);
  }
  for(const status of [401,402,403,429]){
    const message=doubaoHttpFailure(status,'no body',true);
    assert.equal(allowTtsFallback(false,message),false);
    assert.equal(allowTtsFallback(false,'tts http '+status),false);
  }
  for(const v3 of [false,true]){
    assert.equal(doubaoHttpFailure(400,'{"header":{"code":45000030},"message":"secret"}',v3),'tts doubao resource_not_granted');
    assert.equal(doubaoHttpFailure(400,'{"code":45000000}',v3),'tts doubao voice_permission_denied');
    assert.equal(doubaoHttpFailure(400,'{"code":55000000}',v3),'tts doubao speaker_mismatch');
  }
  assert.equal(doubaoHttpFailure(500,JSON.stringify({error:{code:'private-secret'}}),true),'tts doubao server');
  assert.equal(allowTtsFallback(true,'tts connection'),false);
  assert.equal(allowTtsFallback(false,'tts connection'),true);
});

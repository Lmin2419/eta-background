import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ttsDefaults } from '../../../entry/src/main/ets/core/speech/providerTts';
import { qwenStreamModel,qwenTtsSocket,QwenSynthesis,SpeechBuffers } from '../../../entry/src/main/ets/core/speech/realtimeTts';

const config={...ttsDefaults().qwen,key:'voice-key'};
const build=()=>new QwenSynthesis(()=> 'uuid',raw=>new Uint8Array(Buffer.from(raw,'base64')));

test('Qwen TTS chooses explicit, matching preset or custom stream IDs without falling back to an unrelated model',()=>{
  assert.equal(qwenStreamModel(config),'qwen3-tts-flash-realtime');
  assert.equal(qwenStreamModel({...config,model:'qwen3-tts-instruct-flash'}),'qwen3-tts-instruct-flash-realtime');
  assert.equal(qwenStreamModel({...config,model:'custom'}),'');
  assert.equal(qwenStreamModel({...config,model:'custom-Realtime'}),'custom-Realtime');
  const custom={...config,model:'custom',streamModel:'my+voice',international:true};
  assert.equal(qwenStreamModel(custom),'my+voice');
  assert.deepEqual(qwenTtsSocket(custom),{url:'wss://dashscope-intl.aliyuncs.com/api-ws/v1/realtime?model=my%2Bvoice',headers:{Authorization:'Bearer voice-key'}});
  for(const baseUrl of ['http://unsafe','https://bad@gateway','https://bad/#frag']){
    assert.throws(()=>qwenTtsSocket({...custom,baseUrl}));
  }
  assert.throws(()=>qwenTtsSocket({...config,key:'invalid\nkey'}));
});

test('whole document is submitted once after the server handshake, then audio starts before session.finished',()=>{
  const reader=build(),text='a'.repeat(500)+'你好';
  assert.deepEqual(JSON.parse(reader.open(config)).session,{mode:'server_commit',voice:'Cherry',language_type:'Auto',response_format:'pcm',sample_rate:24000});
  const writes=reader.receive('{"type":"session.updated"}',text).write!.map(x=>JSON.parse(x));
  assert.deepEqual(writes.map(x=>x.type),['input_text_buffer.append','input_text_buffer.append','session.finish']);
  assert.equal(writes[0].text+writes[1].text,text);
  assert.deepEqual(reader.receive('{"type":"session.updated"}',text),{});
  assert.equal(reader.produced,false);
  assert.deepEqual(reader.receive('{"type":"response.audio.delta","delta":"AQI="}',text).audio,new Uint8Array([1,2]));
  assert.equal(reader.produced,true);
  assert.deepEqual(reader.receive('{"type":"session.finished"}',text),{complete:true});
  assert.deepEqual(reader.receive('{"type":"response.audio.delta","delta":"AQI="}',text),{});
});

test('error before first frame allows a fallback, premature termination and bad PCM after data cannot replay the prefix',()=>{
  const empty=build();
  assert.throws(()=>empty.receive('{"type":"session.finished"}','test'));
  assert.throws(()=>empty.receive('{"type":"error"}','test'));
  assert.equal(empty.produced,false);
  const reader=build();
  reader.receive('{"type":"session.updated"}','test');
  reader.receive('{"type":"response.audio.delta","delta":"AQI="}','test');
  for(const delta of ['','AA==','***'])assert.throws(()=>reader.receive(JSON.stringify({type:'response.audio.delta',delta}),'test'));
  assert.throws(()=>reader.receive('{"type":"error"}','test'));
  assert.equal(reader.produced,true);
});

test('renderer coalesces provider frames and zeroes consumed or canceled audio, only padding after complete',()=>{
  const queue=new SpeechBuffers(),target=new Uint8Array(4),first=new Uint8Array([1,2]),second=new Uint8Array([3,4,5,6]);
  queue.feed(first);
  assert.equal(queue.read(target),false);
  assert.equal(queue.drained,false);
  queue.feed(second);
  assert.equal(queue.read(target),true);
  assert.deepEqual([...target],[1,2,3,4]);
  assert.deepEqual([...first],[0,0]);
  assert.equal(queue.pending,2);
  assert.equal(queue.read(target),false);
  queue.finish();
  assert.equal(queue.read(target),true);
  assert.deepEqual([...target],[5,6,0,0]);
  assert.deepEqual([...second],[0,0,0,0]);
  assert.equal(queue.drained,true);
  assert.throws(()=>queue.feed(new Uint8Array(8)));
  const canceled=new SpeechBuffers(),secret=new Uint8Array([7,8]);
  canceled.feed(secret);canceled.clear();
  assert.deepEqual([...secret],[0,0]);assert.equal(canceled.read(target),false);
});

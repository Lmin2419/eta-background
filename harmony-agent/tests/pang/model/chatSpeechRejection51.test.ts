import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { VoicePreferencesRepository } from '../../../entry/src/main/ets/core/speech/voicePreferences';

test('the native test hook preserves the real engine write and rejects exactly the first chat enable',async()=>{
  const source=readFileSync(new URL('../../../scripts/pang-ci/native/overlay/NativeBridge.ets',import.meta.url),'utf8');
  const start=source.indexOf('  private static rejectChatSpeechWrite:');
  const logic=source.slice(start,source.indexOf('\n  }',start)+4);
  const js=transpileModule('export class NativeBridge{'+logic+'}',{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
  const result={} as {NativeBridge:{rejectChatSpeechWrite:boolean;refuseChatSpeechWrite:(raw:string)=>boolean}};
  new Function('exports',js)(result);
  const bridge=result.NativeBridge;
  assert.equal(bridge.rejectChatSpeechWrite,false);
  assert.equal(bridge.refuseChatSpeechWrite('{"chatAutoSpeak":true}'),false);
  bridge.rejectChatSpeechWrite=true;
  let raw='';
  const store={read:async()=>raw,write:async(value:string)=>{
    if(bridge.refuseChatSpeechWrite(value))throw Error('speech storage unavailable');
    raw=value;
  }};
  const prefs=new VoicePreferencesRepository(store);
  await prefs.load();
  await prefs.save({synthesis:true,autoSpeak:true});
  const previous=raw;
  assert.equal(bridge.rejectChatSpeechWrite,true);
  await assert.rejects(prefs.save({chatAutoSpeak:true}),/speech storage unavailable/);
  assert.equal(raw,previous);
  assert.equal(bridge.rejectChatSpeechWrite,false);
  const reopened=new VoicePreferencesRepository(store);
  await reopened.load();
  assert.equal(!!reopened.snapshot().chatAutoSpeak,false);
  assert.equal(reopened.snapshot().autoSpeak,true);
  await reopened.save({chatAutoSpeak:true});
  const after=new VoicePreferencesRepository(store);
  await after.load();
  assert.equal(after.snapshot().chatAutoSpeak,true);
  assert.equal(after.snapshot().autoSpeak,true);
});

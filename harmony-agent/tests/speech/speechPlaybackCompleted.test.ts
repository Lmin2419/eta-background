import test from 'node:test';
import assert from 'node:assert/strict';
import { speechPlaybackCompleted } from '../../entry/src/main/ets/core/audio';
import { readFileSync } from 'node:fs';

// Huawei Core Speech Kit docs: CompleteResponse.type=0 synthesis, =1 playback.
// https://developer.huawei.com/consumer/cn/doc/harmonyos-faqs/core-speech-kit-faq-0004
// Both notifications can arrive for one chunk and ordering is not guaranteed.
test('only playback completion for the active unique request advances a chunk',()=>{
 let active='chunk-1',cursor=0;
 const onComplete=(id:string,type:number)=>{
  if(!speechPlaybackCompleted(active,id,type))return;
  cursor++;active=cursor===1?'chunk-2':'';
 };
 onComplete('chunk-1',0);assert.equal(cursor,0);
 onComplete('wrong',1);assert.equal(cursor,0);
 onComplete('chunk-1',1);assert.equal(cursor,1);
 onComplete('chunk-1',1);onComplete('chunk-1',0);assert.equal(cursor,1);
 onComplete('chunk-2',7); assert.equal(cursor,1);
 onComplete('chunk-2',1); assert.equal(cursor,2);
 onComplete('chunk-2',0); onComplete('chunk-2',1); onComplete('',1); assert.equal(cursor,2);
});
test('pause and stop invalidate the previous request and restart uses the new request ID',()=>{
 assert.equal(speechPlaybackCompleted('','old',1),false);
 assert.equal(speechPlaybackCompleted('','',1),false);
 assert.equal(speechPlaybackCompleted('new','old',1),false);
 assert.equal(speechPlaybackCompleted('new','new',0),false);
 assert.equal(speechPlaybackCompleted('new','new',1),true);
});
test('device adapter uses the actual completion discriminator and invalidates old operations before teardown',()=>{
 const source=readFileSync(new URL('../../entry/src/default/ets/platform/SpeechService.ets',import.meta.url),'utf8');
 assert.match(source,/createEngine\(\{language:'zh-CN',person:13,online:1\}\)/);
 assert.match(source,/onComplete:\(id:string,response:textToSpeech.CompleteResponse\):void=>\{\s*if\(gen!==this.speechGeneration\|\|this.paused\|\|!speechPlaybackCompleted\(this.activeSpeechRequest,id,response.type\)\)return;/);
 assert.match(source,/this.activeSpeechRequest='';this.cursor\+\+;/);
 assert.match(source,/else\{this.releaseSpeech\(false\);status\(/);
 assert.match(source,/pauseSpeech\(\):void\{this.paused=true;this.activeSpeechRequest='';try\{this.speaker\?\.stop\(\);/);
 assert.match(source,/stopSpeaking\(\):void\{this.releaseSpeech\(true\);\}/);
 assert.match(source,/releaseSpeech\(stopPlayback:boolean\):void\{this.speechGeneration\+\+;this.paused=true;this.activeSpeechRequest='';const speaker=this.speaker;this.speaker=undefined;/);
 assert.match(source,/if\(stopPlayback\)try\{speaker\?\.stop\(\);\}catch\(_\)\{this.speechCleanupFailed=true;\}try\{speaker\?\.shutdown\(\);\}/);
});

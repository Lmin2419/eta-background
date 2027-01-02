import assert from 'node:assert/strict';
import test from 'node:test';
import {desktopFailure,failureHint,safeDiagnostic,presetAction} from '../../../entry/src/main/ets/core/pang/desktop/desktopFailure';
import {mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

test('DSH failure precedence distinguishes provider setup, desktop service and workspace recovery',()=>{
 for(const [code,message,expected] of [
  ['login/required','missing API key','login'],['','sign in required','login'],
  ['workspace/archived','','workspace'],['','ENOENT /work','workspace'],
  ['','Session search is disabled','search'],['unknown-op','','plugin'],
  ['preset/invalid','','preset'],['','agentPreset missing','preset'],
  ['service/unavailable','','ready'],['','Plugin not loaded','ready'],
  ['session-create/no-id','','identity'],['bad-response','','identity'],
  ['session/workspace-attach-failed','ENOENT','moved'],['','address already in use','duplicate'],
  ['model/not-found','no API key','key'],['model/not-found','','model'],
  ['session/model-unavailable','missing API key','key'],['workspace/archived','no configured model','workspace'],
  ['','MODEL disabled','model'],['','Invalid API KEY','key']
 ]){
   const failure=desktopFailure(code,message);
   assert.equal(failure.hint,expected);
   assert.equal(failure.chooseModel,expected==='key'||expected==='model');
 }
});
test('rate limit requires a complete known diagnostic or an explicit rate code',()=>{
 for(const code of ['429','HTTP_429','rate_limit_exceeded','rate_limit_error'])assert.equal(failureHint(code,''),'rate');
 for(const text of [' HTTP 429 ','http 429: Too Many Requests','rate limited: try again later'])assert.equal(failureHint('gateway/internal',text),'rate');
 assert.equal(failureHint('model/not-found','HTTP 429'),'model');
 assert.equal(failureHint('other','429 Too Many Requests'),'');
 assert.equal(failureHint('','the example refers to HTTP 429'),'');
});
test('failure presentation, including copy details, never exposes private file paths or authentication fields',()=>{
 const raw='model not found\nAuthorization: Bearer privateValue\nC:\\Users\\someone\\work folder\nx /home/person/data\nhttps://host.example/privateValue?x=1\n{"api_key":"privateValue"}';
 const scrubbed=safeDiagnostic(raw);
 assert.match(scrubbed,/model not found/);
 assert.doesNotMatch(scrubbed,/someone|person|privateValue|host\.example/);
 const rendered=mergeDesktopMessages([],[{k:'turn_end',time:1,seq:1,turn:1,reason:'error',message:raw}])[0];
 assert.equal(rendered.failure?.hint,'model');
 assert.doesNotMatch(JSON.stringify(rendered),/someone|person|privateValue|host\.example/);
});

test('new sessions cannot silently use a broken default agent preset',()=>{
 const working={id:'a',name:'A',description:'',isDefault:false,broken:null};
 const broken={...working,id:'b',isDefault:true,broken:'missing plugin'};
 assert.equal(presetAction([]),'default');
 assert.equal(presetAction([working]),'default');
 assert.equal(presetAction([broken]),'repair');
 assert.equal(presetAction([working,broken]),'ask');
 assert.equal(presetAction([working,{...working,id:'c'}]),'ask');
});

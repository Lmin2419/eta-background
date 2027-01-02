// DesktopModelFailureTest @ 263f2bc56.
import assert from 'node:assert/strict';
import test from 'node:test';
import {desktopFailure,failureHint} from '../../../entry/src/main/ets/core/pang/desktop/desktopFailure';

test('DSH model diagnostics retain distinct instructions and only relevant actions',()=>{
  for(const [message,hint] of [
    ['pi-ai provider "sample" has no configured model "Atlas"','model'],
    ['provider "sample" has no available models','model'],
    ['Select an available model before sending a message.','model'],
    ['pi-ai adapter does not own provider "sample"','model'],
    ['no adapter registered for provider "sample"','model'],
    ['llm-pi-ai: no credential for provider route "sample"','key'],
    ['llm-deepseek: no API key for provider route "sample"','key'],
    ['provider credentials are unavailable','key'],
    ['llm-pi-ai: the API key resolved from EXAMPLE is blank','key'],
    ['Model "Atlas" does not support image input.','image'],
    ['pi-ai provider "sample" model "Atlas" does not support reasoning effort "high"','effort'],
    ['workspace "archive" not found','workspace'],
    ['session search is unavailable: this deployment does not mount @deepseek-ai/dsh-session-query','search']
  ]){
    assert.deepEqual(desktopFailure('',message),{hint,detail:message,chooseModel:!['workspace','search'].includes(hint)});
  }
  for(const code of ['session/provider-models-unavailable','models/provider-models-unavailable','session/model-unavailable','UNKNOWN_MODEL','NO_ADAPTER']){
    assert.deepEqual(desktopFailure(code,''),{hint:'model',detail:'',chooseModel:true});
  }
  assert.equal(failureHint('UNSUPPORTED_REASONING_EFFORT',''),'effort');
  assert.equal(failureHint('agent-preset/conflict',''),'preset');
  assert.equal(failureHint('','model response took longer than expected'),'');
  for(const raw of ['  ',' null ','NULL'])assert.equal(desktopFailure('error',raw).detail,'');
});

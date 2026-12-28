import test from 'node:test';
import assert from 'node:assert/strict';
import { homeModelThinking, shortHomePrompt } from '../../../entry/src/main/ets/core/pang/shell/homeComposer';
import { modelPickerPreviewFixture } from '../../../entry/src/main/ets/core/pang/model/modelPickerPreviewFixture';

test('the home prompt uses the Android 390 dp boundary at the current text scale',()=>{
  assert.equal(shortHomePrompt(389,1),true);
  assert.equal(shortHomePrompt(390,1),false);
  assert.equal(shortHomePrompt(411,2),true);
  assert.equal(shortHomePrompt(780,2),false);
});
test('home shows thinking only for the effective provider and effort, with no model request',async()=>{
  const { controller:c,requestCount }=modelPickerPreviewFixture();
  await c.initialize();
  const state=c.snapshot(),selected=state.picker.selectedModel;
  assert.ok(selected);
  const profile=state.providers.find(p=>p.id===selected.providerId);
  assert.ok(profile);
  const prefs={...state.runtimePreferences,thinkingEnabled:true};
  assert.equal(homeModelThinking(selected,profile,prefs,'high'),true);
  assert.equal(homeModelThinking(selected,profile,prefs,'off'),false);
  assert.equal(homeModelThinking(selected,profile,{...prefs,thinkingEnabled:false},null),false);
  assert.equal(homeModelThinking(null,profile,prefs,null),false);
  assert.equal(homeModelThinking(selected,undefined,prefs,null),false);
  assert.equal(homeModelThinking(selected,{...profile,id:'different'},prefs,'high'),false);
  assert.equal(requestCount(),0);
});

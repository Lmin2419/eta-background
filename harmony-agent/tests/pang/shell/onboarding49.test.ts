import test from 'node:test';
import assert from 'node:assert/strict';
import { firstGuide,onboardingModelReady } from '../../../entry/src/main/ets/core/pang/shell/onboarding49';
import { ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { EtaShellNavigation } from '../../../entry/src/main/ets/core/eta/etaShellNavigation';

const base:ModelProfile={id:'1',name:'Local',baseUrl:'',screenshots:false,allowInsecureHttp:false,model:'entry'};
test('first guide is recorded on a plain, successful startup and never replaces an external launch',()=>{
  assert.deepEqual(firstGuide(false,true,true,[base]),{remember:true,show:true});
  assert.deepEqual(firstGuide(false,true,true,[{...base,hasApiKey:true}]),{remember:true,show:false});
  for(const [seen,plain,ready] of [[true,true,true],[false,false,true],[false,true,false]]){
    assert.deepEqual(firstGuide(seen,plain,ready,[base]),{remember:false,show:false});
  }
});
test('only enabled, configured profiles with a model can finish the model step',()=>{
  assert.equal(onboardingModelReady([{...base,isEnabled:false,hasApiKey:true},base]),false);
  assert.equal(onboardingModelReady([{...base,model:' ',models:[' '],hasApiKey:true}]),false);
  assert.equal(onboardingModelReady([{...base,model:'',models:['enabled'],secretRef:'profile1'}]),true);
});
test('model settings returns to its guide and explicit home navigation clears stale return state',()=>{
  const nav=new EtaShellNavigation();
  for(const origin of ['chat','settings']){
    if(origin==='settings')nav.push('settings');
    nav.linePages.open('Onboarding');
    nav.push('providers');assert.equal(nav.screen,'providers');
    assert.ok(nav.back());assert.equal(nav.screen,origin);
    assert.equal(nav.linePages.snapshot()[0]?.name,'Onboarding');
    nav.push('providers');nav.push('chat');
    nav.push('providers');nav.back();assert.equal(nav.linePages.size,0);
  }
});

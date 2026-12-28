// Adapted from Android ScraplingRuntimeCancellationTest @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// ArkWeb has no worker preflight. Exercise both local entry points: direct
// transport and the optional, user-approved reader on the same visible page.
import assert from 'node:assert/strict';
import test from 'node:test';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {WebTools} from '../../../entry/src/main/ets/core/webTools';
import {panelRenderer,RenderedRoutes} from '../../../entry/src/main/ets/core/eta/web/renderedWeb';

const url='https://example.invalid/';
function forbiddenPanel(){
  return panelRenderer({
    available:()=>assert.fail('inspected a cancelled panel'),
    currentUrl:()=>assert.fail('read a cancelled address'),
    approve:async()=>assert.fail('requested approval after cancellation'),
    script:async()=>assert.fail('read content after cancellation')
  });
}

test('closing a paused owner prevents both web tools from beginning transport or touching the panel',async()=>{
  for(const reader of [false,true]){
    for(const name of ['web_fetch','web_search']){
      let requests=0;
      const tools=new WebTools({cancel(){},get:async()=>{requests++;return '{}';},post:async()=>assert.fail()},
        undefined,reader?forbiddenPanel():undefined);
      const control=new RunControl();
      control.pause();
      const args=name==='web_fetch'?{url}:{query:'synthetic'};
      const pending=tools.execute(name,args,control);
      tools.cancel();
      control.resume();
      const result=await pending;
      assert.equal(requests,0);
      assert.deepEqual(result,{ok:false,code:'WEB_CANCELLED'});
      assert.deepEqual(await tools.execute(name,args,new RunControl()),result);
      assert.equal(requests,0);
    }
  }
});

test('a late successful static read after owner close cannot publish text or a continuation',async()=>{
  let finish=(body:string)=>{},started=()=>{};
  const waiting=new Promise<void>(resolve=>{started=resolve;});
  const tools=new WebTools({cancel(){},get:()=>new Promise<string>(resolve=>{finish=resolve;started();}),post:async()=>assert.fail()});
  const pending=tools.execute('web_fetch',{url},new RunControl());
  await waiting;tools.cancel();finish('<main>synthetic delayed body</main>');
  assert.deepEqual(await pending,{ok:false,code:'WEB_CANCELLED'});
});

test('a lazy ArkWeb reader observes owner close and stop before checking the current URL or granting approval',async()=>{
  for(const stopped of [true,false]){
    const control=new RunControl();
    if(stopped)control.stop();
    const routes=new RenderedRoutes(forbiddenPanel(),()=>1);
    await assert.rejects(routes.render(url,0,control,()=>stopped),{message:'WEB_CANCELLED'});
    assert.equal(routes.proven(url),false);
  }
});

test('a stopped approval cannot start a read even if the approval arrives later',async()=>{
  let grant=(approved:boolean)=>{},shown=()=>{},scripts=0;
  const visible=new Promise<void>(resolve=>{shown=resolve;});
  const read=panelRenderer({
    available:()=>true,currentUrl:()=>url,
    approve:()=>new Promise<boolean>(resolve=>{grant=resolve;shown();}),
    script:async()=>{scripts++;return '';}
  });
  const routes=new RenderedRoutes(read,()=>1);
  const control=new RunControl();
  const pending=routes.render(url,0,control,()=>true);
  await visible;control.stop();
  await assert.rejects(pending,{message:'WEB_CANCELLED'});
  grant(true);await Promise.resolve();
  assert.equal(scripts,0);
  assert.equal(routes.proven(url),false);
});

test('stopping a new fetch before its first continuation prevents even one request',async()=>{
  let requests=0;
  const tools=new WebTools({cancel(){},get:async()=>{requests++;return '<main>fixture</main>';},post:async()=>assert.fail()});
  const control=new RunControl();
  const pending=tools.execute('web_fetch',{url},control);
  control.stop();
  await assert.rejects(pending,{message:'CANCELLED'});
  assert.equal(requests,0);
});

test('search cannot begin the second provider after the owner closes during the first one',async()=>{
  let requests=0;
  const tools=new WebTools({cancel(){},post:async()=>assert.fail(),get:async()=>{
    requests++;tools.cancel();throw Error('offline');
  }});
  const result=await tools.execute('web_search',{query:'synthetic'},new RunControl());
  assert.equal(requests,1);
  assert.deepEqual(result,{ok:false,code:'WEB_CANCELLED'});
});

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import type { VoiceLoader } from '../../../entry/src/main/ets/core/speech/accountVoices';

const source=transpileModule(readFileSync('entry/src/main/ets/platform/VoiceCatalogDevice.ets','utf8'),
  {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const query={url:'https://voice.example.invalid',headers:{}};
function fixture(){
  const calls:string[]=[];
  const state={throwCreate:false,throwRequest:false,body:'',responseCode:200,abort:()=>{}};
  const modules:Record<string,object>={
    '@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:23}},
    '@kit.NetworkKit':{http:{
      RequestMethod:{GET:1,POST:2},HttpDataType:{STRING:1},
      createHttp(){
        if(state.throwCreate)throw Error('internal details');
        return {
          async request(_url:string,options:{maxRedirects:number;usingCache:boolean}){
            assert.equal(options.maxRedirects,0);assert.equal(options.usingCache,false);
            calls.push('request');
            if(state.throwRequest)throw Error('internal details');
            state.abort();
            return {result:state.body,responseCode:state.responseCode};
          },
          destroy(){calls.push('close');}
        };
      }
    }}
  };
  const target={} as {loadAccountVoices:VoiceLoader};
  runInNewContext(source,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id));return modules[id];}});
  return {load:target.loadAccountVoices,calls,state};
}
test('Voice catalog has no request on startup, handles empty and denied responses without inventing voices',async()=>{
  const {calls,state,load}=fixture();
  assert.deepEqual(calls,[]);
  assert.equal((await load(query,()=>{})).body,'');
  state.responseCode=403;
  assert.equal((await load(query,()=>{})).status,403);
  assert.deepEqual(calls,['request','close','request','close']);
});
test('A cancelled voice chooser can neither start a request nor accept a late result',async()=>{
  const {calls,state,load}=fixture();
  await assert.rejects(load(query,stop=>stop()),/network/);
  assert.deepEqual(calls,['close']);
  await assert.rejects(load(query,stop=>{state.abort=stop;}),/network/);
  assert.deepEqual(calls,['close','request','close']);
});
test('Voice list creation, requests and invalid status codes fail privately with no leaked handles',async()=>{
  const {calls,state,load}=fixture();
  state.throwCreate=true;await assert.rejects(load(query,()=>{}),/network/);
  state.throwCreate=false;state.throwRequest=true;await assert.rejects(load(query,()=>{}),/network/);
  state.throwRequest=false;state.responseCode=NaN;await assert.rejects(load(query,()=>{}),/network/);
  assert.deepEqual(calls,['request','close','request','close']);
});

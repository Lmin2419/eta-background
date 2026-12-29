import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as startup from '../../../entry/src/main/ets/core/pang/shell/startupGuard';

const source=readFileSync(new URL('../../../entry/src/main/ets/platform/StartupGuard.ets',import.meta.url),'utf8');
const adapter=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText;

function fixture(){
  let disk={pending:true,early:0},writes=0;
  let fail='';
  const callbacks:Array<()=>void>=[];
  const warnings:string[]=[];
  const preferences={getPreferencesSync(){
    const cache={...disk};
    return {
      getSync(key:keyof typeof disk){if(fail==='read')throw Error();return disk[key];},
      putSync<K extends keyof typeof disk>(key:K,value:typeof disk[K]){
        if(fail===key)throw Error();
        cache[key]=value;
      },
      flushSync(){if(fail==='flush')throw Error();disk={...cache};writes++;}
    };
  }};
  const exports:{StartupGuard?:{begin(context:object):void;blocked:boolean;crashes:number;resume():void;end():void;deferWindow(cb:()=>Promise<void>):void;continueStartup():Promise<boolean>}}={};
  runInNewContext(adapter,{
    exports,
    require(id:string){
      switch(id){
        case '@kit.ArkData':return {preferences};
        case '../core/diagnostic/localReport':return {LocalDiagnosticExitRuntime:{read:()=> 'nativeCrash'}};
        case '../core/pang/shell/startupGuard':return startup;
        default:throw Error('Unexpected device dependency '+id);
      }
    },
    console:{warn:(message:string)=>warnings.push(message)},
    setTimeout(fn:()=>void,ms:number){assert.equal(ms,15000);return callbacks.push(fn);},
    // Model an already queued callback even after clearTimeout.
    clearTimeout(){}
  });
  return {guard:exports.StartupGuard!,callbacks,warnings,fail:(at:string)=>{fail=at;},disk:()=>disk,writes:()=>writes};
}

test('a late stability timer cannot clear a subsequent safe-mode launch or a stopped ability',()=>{
  const f=fixture();
  f.guard.begin({});assert.equal(f.guard.crashes,1);
  f.guard.begin({});assert.equal(f.guard.crashes,2);assert.ok(f.guard.blocked);
  assert.equal(f.callbacks.length,1);
  f.callbacks[0]();assert.deepEqual(f.disk(),{pending:true,early:2});
  f.guard.resume();assert.equal(f.guard.blocked,false);
  f.guard.end();f.callbacks[1]();assert.equal(f.writes(),2);
  f.guard.resume();f.callbacks[2]();assert.deepEqual(f.disk(),{pending:false,early:0});
  f.guard.begin({});assert.equal(f.guard.crashes,0);
});

test('a transient failure writing the launch mark still allows a later stable reset',()=>{
  for(const at of ['pending','early','flush']){
    const f=fixture();f.fail(at);f.guard.begin({});
    assert.equal(f.warnings.length,1);
    assert.equal(f.writes(),0);assert.equal(f.callbacks.length,1);
    f.fail('');f.callbacks[0]();assert.deepEqual(f.disk(),{pending:false,early:0});
    assert.equal(f.writes(),1);
  }
});

test('unavailable preferences never reuse a previous store or leave a stale count',()=>{
  const f=fixture();f.guard.begin({});f.fail('read');f.guard.begin({});
  assert.equal(f.guard.crashes,0);assert.equal(f.warnings.length,1);
  f.fail('');f.callbacks[0]();assert.equal(f.writes(),1);
  f.guard.resume();f.callbacks[1]();assert.equal(f.writes(),1);
});

test('safe mode defers the window until Continue and the previous page cannot resume a new launch',async()=>{
 const f=fixture();f.guard.begin({});f.guard.begin({});
 let done:()=>void=()=>{},runs=0;
 f.guard.deferWindow(()=>new Promise<void>(resolve=>{runs++;done=resolve;}));
 assert.equal(runs,0);
 const first=f.guard.continueStartup();
 assert.equal(runs,1);assert.ok(f.guard.blocked);
 assert.equal(await f.guard.continueStartup(),false);
 f.guard.begin({});done();
 assert.equal(await first,false);assert.ok(f.guard.blocked);
 assert.equal(await f.guard.continueStartup(),false);
 f.guard.deferWindow(async()=>{throw Error('window');});
 await assert.rejects(f.guard.continueStartup(),/window/);assert.ok(f.guard.blocked);
 f.guard.deferWindow(async()=>{runs++;});
 assert.ok(await f.guard.continueStartup());assert.equal(runs,2);
 assert.equal(f.guard.blocked,false);assert.equal(await f.guard.continueStartup(),false);
});

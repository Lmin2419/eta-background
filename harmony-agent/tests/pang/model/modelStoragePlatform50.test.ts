// Exercise the production ASSET wrapper using in-memory placeholders only.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';

const compile=(name:string)=>transpileModule(readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8'),
  {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const storageCode=compile('ProfileStore'),encodingCode=compile('Utf8');
interface Store {put(alias:string,value:string):Promise<void>;get(alias:string):Promise<string>;remove(alias:string):Promise<void>}
function host(){
  const values=new Map<string,Uint8Array>();
  const requests:string[]=[],buffers:Uint8Array[]=[];
  const failures=new Map<string,number>();
  const tag={ALIAS:'alias',SECRET:'secret',ACCESSIBILITY:'level',SYNC_TYPE:'sync',RETURN_TYPE:'return'};
  function access(name:string,query:Map<string,Uint8Array>):string{
    requests.push(name);
    const alias=new TextDecoder().decode(query.get('alias'));
    assert.ok(alias);
    if(failures.has(name))throw Object.assign(Error('sensitive SDK details'),{code:failures.get(name)});
    return alias;
  }
  const asset={Tag:tag,ReturnType:{ALL:'all'},SyncType:{NEVER:'none'},Accessibility:{DEVICE_FIRST_UNLOCKED:'device'},
    add:async(query:Map<string,Uint8Array>)=>{
      const alias=access('put',query);
      assert.equal(query.get('level'),'device');assert.equal(query.get('sync'),'none');
      values.set(alias,query.get('secret')!.slice());
    },
    query:async(query:Map<string,Uint8Array>)=>{
      const item=values.get(access('get',query));
      if(!item)return [];
      const bytes=item.slice();buffers.push(bytes);
      return [new Map([['secret',bytes]])];
    },
    remove:async(query:Map<string,Uint8Array>)=>{
      if(!values.delete(access('remove',query)))throw {code:24000002};
    }};
  const modules:Record<string,object>={
    '@kit.CoreFileKit':{},'@kit.AssetStoreKit':{asset},
    '@kit.ArkTS':{util:{
      TextEncoder:class {encodeInto(text:string){const data=new TextEncoder().encode(text);buffers.push(data);return data;}},
      TextDecoder:{create:(label:string,opts:TextDecoderOptions)=>({decodeToString:(bytes:Uint8Array)=>new TextDecoder(label,opts).decode(bytes)})}
    }}
  };
  const run=(code:string)=>{
    const output={};
    runInNewContext(code,{exports:output,require:(id:string)=>{assert.ok(modules[id],id);return modules[id];}});
    return output;
  };
  modules['./Utf8']=run(encodingCode);
  const loaded=run(storageCode) as {AssetSecretStorage:new()=>Store};
  const open=()=>new loaded.AssetSecretStorage();
  return {asset,values,requests,buffers,failures,open,store:open()};
}
test('empty ASSET key names and values cannot accidentally run an unscoped operation',async()=>{
  const {requests,store}=host();
  await assert.rejects(store.get(''));await assert.rejects(store.remove(''));
  await assert.rejects(store.put('','sample'));await assert.rejects(store.put('record',''));
  assert.deepEqual(requests,[]);
});
test('an absent, empty or damaged ASSET response raises a readable failure on opening the provider',async()=>{
  const {store,buffers,values}=host();
  await assert.rejects(store.get('record'),/无法读取已保存密钥/);
  values.set('record',new Uint8Array(0));await assert.rejects(store.get('record'),/无法读取已保存密钥/);
  values.set('record',new Uint8Array([97,0xff]));await assert.rejects(store.get('record'),/无法读取已保存密钥/);
  assert.deepEqual([...buffers.at(-1)!],[0,0]);
});
test('ASSET retains the original on denied operations, clears transient byte arrays and reopens valid text',async()=>{
  const {store,buffers,failures,open}=host();
  await store.put('record','样例 📁');
  assert.ok(buffers.at(-1)!.every(byte=>byte===0));
  assert.equal(await open().get('record'),'样例 📁');
  assert.ok(buffers.at(-1)!.every(byte=>byte===0));
  failures.set('put',201);failures.set('get',201);failures.set('remove',201);
  await assert.rejects(store.put('record','other'),/系统安全存储写入失败/);
  assert.ok(buffers.at(-1)!.every(byte=>byte===0));
  await assert.rejects(store.get('record'),/无法读取已保存密钥/);
  await assert.rejects(store.remove('record'),/安全存储密钥清理失败/);
  failures.clear();assert.equal(await open().get('record'),'样例 📁');
  await store.remove('record');await store.remove('record');
  await assert.rejects(open().get('record'),/无法读取已保存密钥/);
});
test('a rejected oversized ASSET item leaves no uncleared transient data or partially added record',async()=>{
  const {store,buffers,requests}=host();
  await assert.rejects(store.put('record','数'.repeat(342)),/1024/);
  assert.ok(buffers.at(-1)!.every(byte=>byte===0));assert.deepEqual(requests,[]);
});

test('a missing system completion cannot replace a saved profile or leave a temporary copy',async()=>{
  for(const empty of [undefined,null,false,{}]){
    const {store,asset,buffers,open}=host();
    await store.put('record','previous');
    const write=asset.add;
    asset.add=()=>empty as unknown as Promise<void>;
    await assert.rejects(store.put('replacement','candidate'),/系统安全存储写入失败/);
    assert.ok(buffers.at(-1)!.every(byte=>byte===0));
    assert.equal(await open().get('record'),'previous');
    await assert.rejects(open().get('replacement'),/无法读取已保存密钥/);
    asset.add=write;
    await store.put('replacement','candidate');
    assert.equal(await open().get('replacement'),'candidate');
  }
});

test('clearing a saved profile requires the system to complete, with an explicit retry after no reply',async()=>{
  const {store,asset,open}=host();
  await store.put('record','previous');
  const clear=asset.remove;
  for(const empty of [null,undefined,0,{}]){
    asset.remove=()=>empty as unknown as Promise<void>;
    await assert.rejects(store.remove('record'),/安全存储密钥清理失败/);
    assert.equal(await open().get('record'),'previous');
  }
  asset.remove=clear;
  await store.remove('record');
  await assert.rejects(open().get('record'),/无法读取已保存密钥/);
});

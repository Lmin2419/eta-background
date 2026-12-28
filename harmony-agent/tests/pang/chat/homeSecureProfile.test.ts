import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { randomUUID } from 'node:crypto';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { ProviderEditor } from '../../../entry/src/main/ets/core/foundation/providerEditor';

test('B8 security setting survives a cold reopen, failed writes never become saved keys, disabling removes the old reference',async()=>{
  const transient=randomUUID(),oversize=randomUUID().repeat(29);
  const memory=()=>{
    let raw='';
    return {read:async()=>raw,write:async(value:string)=>{
      assert.ok(!value.includes(transient)&&!value.includes(oversize),'ordinary durable data must contain no secret');
      raw=value;
    }};
  };
  const metadata=memory(),workspace=memory(),vault=new Map<string,string>();
  const store={
    async put(alias:string,value:string){
      if(Buffer.byteLength(value)>1024)throw Error('安全存储的 API Key 不能超过 1024 字节，可关闭保存密钥');
      vault.set(alias,value);
    },
    async get(alias:string){const value=vault.get(alias);if(!value)throw Error('missing');return value;},
    async remove(alias:string){vault.delete(alias);}
  };
  const cold=async()=>{
    const profiles=new ProfileRepository(metadata,store,randomUUID),drafts=new DraftRepository(workspace);
    await profiles.load();await drafts.load();
    const editor=new ProviderEditor(profiles,drafts,()=>{throw Error('No network');},()=>{});
    return {editor,profiles};
  };
  const first=await cold();
  const setup=async(name:string,value:string)=>{
    const profile=await first.profiles.save({id:'',name,baseUrl:'https://'+name+'.invalid/v1',model:'Example',
      models:['Example'],screenshots:false,allowInsecureHttp:false,streaming:true},'',false);
    first.profiles.rememberSessionKey(profile.id,profile.baseUrl,value);
    await first.editor.open(profile.id);
    assert.ok(first.editor.snapshot().draft.apiKey===value);
    assert.equal(first.editor.snapshot().draft.rememberKey,false);
    first.editor.flag('rememberKey',true);
    await first.editor.flush();
    return profile.id;
  };
  const over=await setup('overflow',oversize);
  assert.equal(await first.editor.save(),false);
  assert.ok(first.editor.snapshot().error.includes('1024'));
  assert.ok(!first.editor.snapshot().error.includes(oversize));
  assert.equal(vault.size,0);
  const good=await setup('preview',transient);
  assert.equal(await first.editor.save(),true);
  await first.editor.flush();
  assert.equal(vault.size,1);
  const replace=await cold();
  await replace.editor.open(good);
  assert.ok(replace.editor.snapshot().draft.apiKey===transient);
  replace.editor.text('apiKey',oversize);
  await replace.editor.flush();
  assert.equal(await replace.editor.save(),false);
  assert.ok(replace.editor.snapshot().error.includes('1024'));
  assert.ok(!replace.editor.snapshot().error.includes(oversize));
  assert.equal(vault.size,1);
  assert.ok([...vault.values()][0]===transient);
  await replace.editor.flush();
  const next=await cold();
  await next.editor.open(over);
  assert.ok(!next.editor.snapshot().draft.apiKey);
  assert.ok(!next.profiles.document.profiles.find(p=>p.id===over)?.secretRef);
  await next.editor.open(good);
  assert.equal(next.editor.snapshot().draft.rememberKey,true);
  assert.ok(next.editor.snapshot().draft.apiKey===transient);
  next.editor.flag('rememberKey',false);
  assert.equal(await next.editor.save(),true);
  await next.editor.flush();
  assert.equal(vault.size,0);
  const final=await cold();
  await final.editor.open(good);
  assert.equal(final.editor.snapshot().draft.rememberKey,false);
  assert.ok(!final.editor.snapshot().draft.apiKey);
});

test('B8 saved and failed secure input hints have matching resource names across all supported languages',()=>{
  const code=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/model/ProviderStatus.ets',import.meta.url),'utf8');
  const names=[...code.matchAll(/app\.string\.(pang_profile_[a-z_]+)/g)].map(m=>m[1]);
  assert.ok(names.includes('pang_profile_saved'));
  assert.ok(names.includes('pang_profile_key_too_long'));
  assert.ok(names.includes('pang_profile_key_write_failed'));
  for(const locale of ['base','zh_Hant','en_US']){
    const path=new URL('../../../entry/src/main/resources/'+locale+'/element/pang_provider_storage_string.json',import.meta.url);
    const rows=JSON.parse(readFileSync(path,'utf8')).string as {name:string;value:string}[];
    for(const name of names){
      const value=rows.find(row=>row.name===name)?.value;
      assert.ok(value);
      if(locale==='en_US')assert.doesNotMatch(value,/[\u4e00-\u9fff]/);
      if(name.endsWith('_too_long'))assert.match(value,/1024/);
    }
  }
});

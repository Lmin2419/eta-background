import test from 'node:test';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {mkdtempSync,rmSync,readFileSync,existsSync,mkdirSync,writeFileSync,symlinkSync,cpSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {execFileSync} from 'node:child_process';
const {stageTargetSources,stageEmulatorChatProduct}=createRequire(import.meta.url)('../scripts/target-source-stage.cjs') as {stageTargetSources(project:string,destination:string,target:string):{project:string;moduleDir:string;src:string};stageEmulatorChatProduct(source:string,destination:string):void};
const project=fileURLToPath(new URL('..',import.meta.url));
function isolated<T>(work:(root:string)=>T):T{const root=mkdtempSync(join(tmpdir(),'pang-source-stage-test-'));try{return work(root);}finally{rmSync(root,{recursive:true,force:true});}}
test('actual sourceRoots stage exactly one target, keep real shared host and original preview unchanged',()=>isolated(root=>{
 for(const target of ['default','emulator']){
  const stage=stageTargetSources(project,join(root,target),target),targetRoot=join(project,'entry/src',target,'ets');
  assert.deepEqual(readFileSync(join(stage.src,'platform/SpeechService.ets')),readFileSync(join(targetRoot,'platform/SpeechService.ets')));
  const chatSource=target==='default'?join(project,'entry/src/main/ets/platform/ChatProduct.ets'):join(targetRoot,'platform/ChatProduct.ets');
  assert.deepEqual(readFileSync(join(stage.src,'platform/ChatProduct.ets')),readFileSync(chatSource));
  assert.equal(existsSync(join(stage.src,'platform/SyntheticChatFixture.ts')),target==='emulator');
  for(const name of ['platform/FoundationHost.ets','pages/FoundationPreview.ets'])assert.deepEqual(readFileSync(join(stage.src,name)),readFileSync(join(project,'entry/src/main/ets',name)));
  assert.equal(existsSync(join(stage.moduleDir,'src',target)),false);
 }
 assert.equal(existsSync(join(project,'entry/src/main/ets/platform/ChatProduct.ets')),true);
 assert.equal(existsSync(join(project,'entry/src/main/ets/platform/SyntheticChatFixture.ts')),false);
}));
test('reject ambiguous conflicts, unsafe target roots, symbolic links and reused staging destination',()=>isolated(root=>{
 const synthetic=join(root,'repo');mkdirSync(synthetic);
 for(const name of ['AppScope','oh-package.json5','build-profile.json5','hvigorfile.ts','entry'])cpSync(join(project,name),join(synthetic,name),{recursive:true});
 const profile=join(synthetic,'entry/build-profile.json5'),original=readFileSync(profile,'utf8');
 const target=join(synthetic,'entry/src/emulator/ets/platform');
 writeFileSync(join(synthetic,'entry/src/main/ets/platform/SpeechService.ets'),'collision');
 assert.throws(()=>stageTargetSources(synthetic,join(root,'collision'),'emulator'),/collision/);
 rmSync(join(synthetic,'entry/src/main/ets/platform/SpeechService.ets'));
 writeFileSync(profile,original.replace('./src/emulator','../../outside'));
 assert.throws(()=>stageTargetSources(synthetic,join(root,'escape'),'emulator'),/Unexpected sourceRoots/);writeFileSync(profile,original);
 symlinkSync(join(synthetic,'entry/src/main/ets/platform/FoundationHost.ets'),join(target,'link.ets'));
 assert.throws(()=>stageTargetSources(synthetic,join(root,'symlink'),'emulator'),/symbolic link/);rmSync(join(target,'link.ets'));
 assert.throws(()=>stageTargetSources(synthetic,join(root,'unknown'),'../../other'),/Unknown source target/);
 const newStage=join(root,'new');stageTargetSources(synthetic,newStage,'emulator');assert.throws(()=>stageTargetSources(synthetic,newStage,'default'),/fresh directory/);
}));

test('disposable HAP staging replaces exactly the checked real shim and moves two emulator-only files, never the original checkout',()=>isolated(root=>{
 const archive=join(root,'archive');mkdirSync(archive);
 for(const name of ['AppScope','oh-package.json5','build-profile.json5','hvigorfile.ts','entry'])cpSync(join(project,name),join(archive,name),{recursive:true});
 const main='entry/src/main/ets/platform/ChatProduct.ets',fake='entry/src/emulator/ets/platform/ChatProduct.ets',fixture='entry/src/emulator/ets/platform/SyntheticChatFixture.ts',fixtureMain='entry/src/main/ets/platform/SyntheticChatFixture.ts';
 const original=readFileSync(join(project,main)),adapter=readFileSync(join(project,fake)),code=readFileSync(join(project,fixture));
 const host=readFileSync(join(archive,'entry/src/main/ets/platform/FoundationHost.ets')),manifest=readFileSync(join(archive,'entry/src/main/module.json5'));
 assert.throws(()=>stageEmulatorChatProduct(project,project),/separate disposable archive/);
 stageEmulatorChatProduct(project,archive);
 assert.deepEqual(readFileSync(join(archive,main)),adapter);assert.deepEqual(readFileSync(join(archive,fixtureMain)),code);
 assert.equal(existsSync(join(archive,fake)),false);assert.equal(existsSync(join(archive,fixture)),false);
 assert.deepEqual(readFileSync(join(project,main)),original);assert.deepEqual(readFileSync(join(project,fake)),adapter);assert.deepEqual(readFileSync(join(project,fixture)),code);
 assert.deepEqual(readFileSync(join(archive,'entry/src/main/ets/platform/FoundationHost.ets')),host);assert.deepEqual(readFileSync(join(archive,'entry/src/main/module.json5')),manifest);
 const changed=join(root,'changed');mkdirSync(changed);
 for(const name of ['AppScope','oh-package.json5','build-profile.json5','hvigorfile.ts','entry'])cpSync(join(project,name),join(changed,name),{recursive:true});
 writeFileSync(join(changed,main),'unexpected');assert.throws(()=>stageEmulatorChatProduct(project,changed),/differs from source/);assert.equal(readFileSync(join(changed,main),'utf8'),'unexpected');assert.equal(existsSync(join(changed,fixtureMain)),false);
}));

test('empty protected ancestor marker is not a checkout; actual initialized repo and linked worktree markers still reject',()=>isolated(root=>{
 const parent=join(root,'placeholder');mkdirSync(parent);mkdirSync(join(parent,'.git'));
 function archive(dir:string){mkdirSync(dir);for(const name of ['AppScope','oh-package.json5','build-profile.json5','hvigorfile.ts','entry'])cpSync(join(project,name),join(dir,name),{recursive:true});return dir;}
 const permitted=archive(join(parent,'archive'));stageEmulatorChatProduct(project,permitted);
 assert.equal(existsSync(join(parent,'.git','HEAD')),false);
 const repo=join(root,'real-repo');mkdirSync(repo);execFileSync('git',['init','-q',repo]);const refused=archive(join(repo,'archive'));
 const main='entry/src/main/ets/platform/ChatProduct.ets',before=readFileSync(join(refused,main));
 assert.throws(()=>stageEmulatorChatProduct(project,refused),/Git checkout/);assert.deepEqual(readFileSync(join(refused,main)),before);
 const marker=join(root,'linked-worktree');mkdirSync(marker);writeFileSync(join(marker,'.git'),'gitdir: /synthetic/path');const linked=archive(join(marker,'archive'));
 assert.throws(()=>stageEmulatorChatProduct(project,linked),/Git checkout/);
}));

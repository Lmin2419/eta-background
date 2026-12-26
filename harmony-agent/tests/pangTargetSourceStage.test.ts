import test from 'node:test';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {mkdtempSync,rmSync,readFileSync,existsSync,mkdirSync,writeFileSync,symlinkSync,cpSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
const {stageTargetSources}=createRequire(import.meta.url)('../scripts/target-source-stage.cjs') as {stageTargetSources(project:string,destination:string,target:string):{project:string;moduleDir:string;src:string}};
const project=fileURLToPath(new URL('..',import.meta.url));
function isolated<T>(work:(root:string)=>T):T{const root=mkdtempSync(join(tmpdir(),'pang-source-stage-test-'));try{return work(root);}finally{rmSync(root,{recursive:true,force:true});}}
test('actual sourceRoots stage exactly one target, keep real shared host and original preview unchanged',()=>isolated(root=>{
 for(const target of ['default','emulator']){
  const stage=stageTargetSources(project,join(root,target),target),targetRoot=join(project,'entry/src',target,'ets');
  for(const name of ['ChatProduct.ets','SpeechService.ets'])assert.deepEqual(readFileSync(join(stage.src,'platform',name)),readFileSync(join(targetRoot,'platform',name)));
  assert.equal(existsSync(join(stage.src,'platform/SyntheticChatFixture.ts')),target==='emulator');
  for(const name of ['platform/FoundationHost.ets','pages/FoundationPreview.ets'])assert.deepEqual(readFileSync(join(stage.src,name)),readFileSync(join(project,'entry/src/main/ets',name)));
  assert.equal(existsSync(join(stage.moduleDir,'src',target)),false);
 }
 assert.equal(existsSync(join(project,'entry/src/main/ets/platform/ChatProduct.ets')),false);
}));
test('reject ambiguous conflicts, unsafe target roots, symbolic links and reused staging destination',()=>isolated(root=>{
 const synthetic=join(root,'repo');mkdirSync(synthetic);
 for(const name of ['AppScope','oh-package.json5','build-profile.json5','hvigorfile.ts','entry'])cpSync(join(project,name),join(synthetic,name),{recursive:true});
 const profile=join(synthetic,'entry/build-profile.json5'),original=readFileSync(profile,'utf8');
 const target=join(synthetic,'entry/src/emulator/ets/platform');
 writeFileSync(join(synthetic,'entry/src/main/ets/platform/ChatProduct.ets'),'collision');
 assert.throws(()=>stageTargetSources(synthetic,join(root,'collision'),'emulator'),/collision/);
 rmSync(join(synthetic,'entry/src/main/ets/platform/ChatProduct.ets'));
 writeFileSync(profile,original.replace('./src/emulator','../../outside'));
 assert.throws(()=>stageTargetSources(synthetic,join(root,'escape'),'emulator'),/Unexpected sourceRoots/);writeFileSync(profile,original);
 symlinkSync(join(synthetic,'entry/src/main/ets/platform/FoundationHost.ets'),join(target,'link.ets'));
 assert.throws(()=>stageTargetSources(synthetic,join(root,'symlink'),'emulator'),/symbolic link/);rmSync(join(target,'link.ets'));
 assert.throws(()=>stageTargetSources(synthetic,join(root,'unknown'),'../../other'),/Unknown source target/);
 const newStage=join(root,'new');stageTargetSources(synthetic,newStage,'emulator');assert.throws(()=>stageTargetSources(synthetic,newStage,'default'),/fresh directory/);
}));

import test from 'node:test';
import assert from 'node:assert/strict';
import { AppearanceSettingsRepository } from '../../../entry/src/main/ets/core/eta/appearanceSettings';
import { MarkdownRenderSession } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { availableShellSettingRows,searchSettings } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

test('finished-process preference survives reopening, failed writes do not change the next response',async()=>{
  let raw='{"foldFinishedProcess":"no"}',fail=false;
  const fresh=()=>new AppearanceSettingsRepository({read:async()=>raw,write:async value=>{
    if(fail)throw Error('full');
    raw=value;
  }},{apply:async()=>{}});
  const first=fresh();await first.load();
  assert.equal(first.snapshot().foldFinishedProcess,true);
  await first.update({foldFinishedProcess:false});
  const second=fresh();await second.load();
  assert.equal(second.snapshot().foldFinishedProcess,false);
  fail=true;
  await assert.rejects(second.update({foldFinishedProcess:true}));
  assert.equal(second.snapshot().foldFinishedProcess,false);
  const session=new MarkdownRenderSession(),expanded=second.snapshot().foldFinishedProcess===false;
  assert.equal(session.thinkingExpanded(expanded),true);
  session.toggleWork(expanded);
  assert.equal(session.thinkingExpanded(expanded),false);
  assert.equal(new MarkdownRenderSession().thinkingExpanded(expanded),true);
});
test('search opens the conversation setting only if backed by the local appearance store',()=>{
  const rows=(appearance:boolean)=>availableShellSettingRows({memory:false,appearance,language:false,foldFinished:true});
  assert.equal(rows(false).includes('appearance_fold_process'),false);
  assert.equal(searchSettings(rows(true),'过程收成一行',key=>key==='appearance_fold_process'?'过程收成一行':key)[0].key,'Conversation');
});

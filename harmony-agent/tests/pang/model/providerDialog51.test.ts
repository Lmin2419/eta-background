// Real action methods from ModelProviderDetailScreen.ets, with the native dialogs replaced.
// ModelProviderDetailScreen.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { PANG_BUILTIN_PROVIDERS } from '../../../entry/src/main/ets/core/eta/builtinProviders';
import { modelProviderPreviewFixture,PREVIEW_MOVED_PROVIDER_ID } from '../../../entry/src/main/ets/core/pang/model/modelProviderPreviewFixture';
import type { FoundationController,ShellState } from '../../../entry/src/main/ets/core/foundation/controller';
import type { ProviderEditorState } from '../../../entry/src/main/ets/core/foundation/providerEditor';

type Confirmation={builder:{onRemove:()=>void};onDidDisappear:()=>void};
type Prompt={secondaryButton:{action:()=>void}};
interface Screen {
  controller:FoundationController;state:ShellState;editor:ProviderEditorState;
  actionUnavailable:boolean;confirmingRemoval:boolean;
  getUIContext:()=>{getPromptAction:()=>{showToast:()=>void};showAlertDialog:(prompt:Prompt)=>void};
  save():Promise<void>;remove():void;reset():void;
}
function mounted(c:FoundationController){
  const file=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/model/ModelProviderDetailScreen.ets',import.meta.url),'utf8');
  const actions=file.slice(file.indexOf('  private async save()'),file.indexOf('  @Builder private connection()'));
  const js=transpileModule('export class Actions{'+actions+'}',{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const exports={} as {Actions:new()=>Screen};
  const host={reject:false,toasts:0,confirmations:[] as Confirmation[],alerts:[] as Prompt[]};
  class Dialog {
    constructor(private config:Confirmation){}
    open():void{if(host.reject)throw Error('window unavailable');host.confirmations.push(this.config);}
  }
  new Function('exports','CustomDialogController','RemoveProviderDialog','PANG_BUILTIN_PROVIDERS','$r',js)(
    exports,Dialog,(input:unknown)=>input,PANG_BUILTIN_PROVIDERS,(name:string)=>name);
  const screen=new exports.Actions();screen.controller=c;
  const refresh=()=>{screen.state=c.snapshot();screen.editor=screen.state.editor;};
  screen.getUIContext=()=>({
    getPromptAction:()=>({showToast:()=>{host.toasts++;if(host.reject)throw Error('notice unavailable');}}),
    showAlertDialog:prompt=>{if(host.reject)throw Error('window unavailable');host.alerts.push(prompt);}
  });
  refresh();return {screen,host,refresh};
}

test('a notification failure after save cannot trigger another write from the old screen',async()=>{
  const f=modelProviderPreviewFixture(),c=f.controller;
  await c.initialize();c.navigate('providers');await c.openProvider('','chat_completions');
  c.editor.text('name','Saved once');c.editor.text('baseUrl','https://saved.invalid');
  const {screen,host}=mounted(c);host.reject=true;
  const persist=c.saveProvider.bind(c);let saves=0;
  c.saveProvider=async()=>{saves++;await persist();};
  await Promise.all([screen.save(),screen.save()]);
  await screen.save();
  assert.equal(host.toasts,1);assert.equal(saves,1);
  assert.equal(c.editor.state.outcome,'created');
  const id=c.editor.state.draft.id;assert.ok(id);
  c.back();await c.openProvider(id);
  assert.equal(c.editor.state.draft.name,'Saved once');
  assert.equal(f.requestCount(),0);await c.flush();
});

test('a refused delete dialog releases the controls and a stale confirmation cannot remove a reopened provider',async()=>{
  const f=modelProviderPreviewFixture(),c=f.controller;
  await c.initialize();c.navigate('providers');await c.openProvider('provider41-alpha');
  const {screen,host,refresh}=mounted(c);
  let removals=0;c.deleteProvider=async()=>{removals++;};
  host.reject=true;screen.remove();
  assert.equal(screen.actionUnavailable,true);assert.equal(screen.confirmingRemoval,false);assert.equal(removals,0);
  host.reject=false;screen.remove();assert.equal(screen.actionUnavailable,false);
  const old=host.confirmations[0];assert.ok(old);
  old.onDidDisappear();c.back();await c.openProvider('provider41-alpha');refresh();
  old.builder.onRemove();assert.equal(removals,0);
  screen.remove();host.confirmations[1].builder.onRemove();assert.equal(removals,1);
  assert.equal(f.requestCount(),0);await c.flush();
});

test('failed reset prompt and retry are scoped to the original open form, including the same stored address',async()=>{
  const f=modelProviderPreviewFixture(),c=f.controller;
  await c.initialize();c.navigate('providers');await c.openProvider(PREVIEW_MOVED_PROVIDER_ID);
  const {screen,host,refresh}=mounted(c);
  let resets=0;c.editor.resetBuiltIn=async()=>{resets++;};
  host.reject=true;screen.reset();
  assert.equal(screen.actionUnavailable,true);assert.equal(resets,0);
  host.reject=false;screen.reset();assert.equal(screen.actionUnavailable,false);
  c.back();await c.openProvider(PREVIEW_MOVED_PROVIDER_ID);refresh();
  host.alerts[0].secondaryButton.action();assert.equal(resets,0);
  screen.reset();host.alerts[1].secondaryButton.action();assert.equal(resets,1);
  assert.equal(f.requestCount(),0);await c.flush();
});

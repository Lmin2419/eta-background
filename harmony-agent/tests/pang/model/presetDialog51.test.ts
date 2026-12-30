// Exercise actual ArkUI callback methods. The window and render host are replaced on Node.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { ModelPresetRepository, validPresetName, type ModelPreset } from '../../../entry/src/main/ets/core/pang/model/modelPresets';

const settings=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/model/ModelPresetsScreen.ets',import.meta.url),'utf8');
const picker=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/model/AgentModelPicker.ets',import.meta.url),'utf8');
const target={profileId:'provider',modelId:'model',effort:null};
interface Host {
  reject:boolean;windows:WindowOptions[];
}
interface WindowOptions {
  builder:{initial?:string;name?:string;onSave:(name:string)=>Promise<boolean>;onDelete:()=>void};
  onDidDisappear:()=>void;
}
function mount<T>(logic:string,host:Host={reject:false,windows:[]}):T{
  const js=transpileModule('export class Harness{'+logic+'}',{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
  const result={} as {Harness:new()=>T};
  class Dialog {
    constructor(private config:WindowOptions){}
    open(){if(host.reject)throw Error('window unavailable');host.windows.push(this.config);}
    close(){this.config.onDidDisappear();}
  }
  new Function('exports','CustomDialogController','DeleteModelPresetDialog','PresetNameDialog','validPresetName','$r',js)(
    result,Dialog,(input:object)=>input,(input:object)=>input,validPresetName,(id:string)=>id);
  return new result.Harness();
}
interface Row{
  preset:{id:string};rowEnabled:boolean;menuVisible:boolean;
  onRename:()=>void;onRemove:()=>void;choose:(action:'remove'|'rename')=>void;finishMenu:()=>void;aboutToDisappear:()=>void;
}
test('a preset menu waits for dismissal before acting once, and discards inactive or changed rows',()=>{
  for(const mode of ['rename','remove','dismiss','gone','disabled','replaced']){
    const row=mount<Row>(settings.slice(settings.indexOf('  private pending:'),settings.indexOf('  @Builder private menu()')));
    const calls:string[]=[];
    row.preset={id:'p1'};row.menuVisible=true;row.rowEnabled=true;
    row.onRename=()=>calls.push('rename');row.onRemove=()=>calls.push('remove');
    if(mode!=='dismiss'){
      row.choose(mode==='rename'?'rename':'remove');
      row.choose('rename');
      assert.equal(row.menuVisible,false);
    }
    if(mode==='gone')row.aboutToDisappear();
    if(mode==='disabled')row.rowEnabled=false;
    if(mode==='replaced')row.preset.id='p2';
    assert.deepEqual(calls,[]);
    row.finishMenu();row.finishMenu();
    assert.deepEqual(calls,['rename','remove'].includes(mode)?[mode]:[]);
  }
});
interface Screen {
  loaded:boolean;generation:number;dialogSerial:number;busy:boolean;dialogFailed:boolean;
  repository:ModelPresetRepository;controller:object;
  openName:(preset:ModelPreset)=>void;remove:(preset:ModelPreset)=>void;
}
function fixture(){
  let raw='',next=0,writes=0;
  const store={read:async()=>raw,write:async(value:string)=>{raw=value;writes++;}};
  const open=()=>new ModelPresetRepository(store,()=>String(++next));
  const host:Host={reject:false,windows:[]},repo=open();
  const log:string[]=[];
  const controller={ports:{modelPresets:repo},snapshot:()=>({chat:{id:'chat'}}),log:(_area:string,tag:string)=>log.push(tag)};
  return {open,host,repo,writes:()=>writes,controller,log};
}
test('settings can retry a failed window and cannot delete or rename via a cancelled or old confirmation',async()=>{
  const {open,repo,host,writes,controller,log}=fixture();
  const screen=mount<Screen>(settings.slice(settings.indexOf('  private async save(name:'),settings.indexOf('  @Builder private empty()')),host);
  Object.assign(screen,{loaded:true,generation:1,dialogSerial:0,busy:false,repository:repo,controller});
  const [saved]=await repo.add('original',target,()=>true);
  host.reject=true;screen.remove(saved);
  assert.equal(screen.dialogFailed,true);assert.deepEqual(log,['model.preset.dialog.open']);
  assert.equal(writes(),1);
  host.reject=false;screen.remove(saved);screen.openName(saved);
  assert.equal(host.windows.length,1);assert.equal(screen.dialogFailed,false);
  const cancelled=host.windows[0];
  cancelled.onDidDisappear();screen.openName(saved);
  cancelled.builder.onDelete();cancelled.onDidDisappear();screen.remove(saved);
  assert.equal(host.windows.length,2);assert.equal(writes(),1);
  const rename=host.windows[1];assert.equal(rename.builder.initial,'original');
  assert.equal(await rename.builder.onSave('revised'),true);rename.onDidDisappear();
  const [renamed]=await open().list();assert.equal(renamed.name,'revised');
  screen.remove(renamed);
  assert.equal(await rename.builder.onSave('late'),false);assert.equal(writes(),2);
  const current=host.windows[2];assert.equal(current.builder.name,'revised');
  current.builder.onDelete();current.builder.onDelete();current.onDidDisappear();
  assert.deepEqual(await repo.list(),[]);assert.deepEqual(await open().list(),[]);assert.equal(writes(),3);
});
interface Picker {
  dialogFailed:boolean;presetsLoaded:boolean;presetReadFailed:boolean;
  openName:()=>void;closePresetDialog:()=>void;
}
test('home picker keeps storage untouched during read or window errors and permits a new save after cancellation',async()=>{
  const {open,host,controller,log,writes}=fixture();
  const screen=mount<Picker>(picker.slice(picker.indexOf('  private async addPreset('),picker.indexOf('  private async toggleAutoRead(')),host);
  Object.assign(screen,{state:{chat:{id:'chat'},picker:{selectedModel:{displayName:'chosen'}}},
    controller,saving:false,presetsLoaded:false,presetReadFailed:true,presetGeneration:1,dialogSerial:0,currentTarget:()=>target});
  screen.openName();assert.equal(host.windows.length,0);
  screen.presetsLoaded=true;screen.presetReadFailed=false;
  host.reject=true;screen.openName();assert.equal(screen.dialogFailed,true);assert.deepEqual(log,['model.preset.picker.open']);
  assert.equal(writes(),0);
  host.reject=false;screen.openName();screen.openName();assert.equal(host.windows.length,1);assert.equal(screen.dialogFailed,false);
  const cancelled=host.windows[0];screen.closePresetDialog();screen.openName();
  cancelled.onDidDisappear();assert.equal(await cancelled.builder.onSave('late'),false);
  assert.equal(writes(),0);assert.equal(host.windows.length,2);
  const current=host.windows[1];
  assert.equal(current.builder.initial,'chosen');assert.equal(await current.builder.onSave('new preset'),true);
  current.onDidDisappear();assert.equal(await current.builder.onSave('repeat'),false);
  assert.deepEqual(await open().list(),[{id:'1',name:'new preset',...target}]);assert.equal(writes(),1);
});

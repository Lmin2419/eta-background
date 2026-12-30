// ChatCommandPanel.kt @ bc970716. Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { chatCommandCatalog,commandQuery,matchingCommands,type ChatCommand } from '../../../entry/src/main/ets/core/pang/chat/chatCommand';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import type { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';

const code=readFileSync(new URL('../../../entry/src/main/ets/ui/eta/components/AgentChatInputBar.ets',import.meta.url),'utf8');
interface Key {
  type:number;keyCode:number;metaKey?:number;getModifierKeyState?:(keys:string[])=>boolean;
}
interface Bar{
  commands:ChatCommand[];currentCommand:number;commandFocused:boolean;commandLoadFailed:boolean;commandLoading:boolean;
  showingCommands:boolean;text:string;selectionEnd:number;selectionStart:number;
  changeCommands():void;retryCommands():void;dismissCommands():void;resetCommands():void;
  commandKey(event:Key):boolean;chooseCommand(item:ChatCommand):void;
}
function mount(c:FoundationController):Bar{
  const logic=code.slice(code.indexOf('  private commandGeneration:'),code.indexOf('  private selectionStart:')).replaceAll('@State ','');
  const js=transpileModule('export class Harness{'+logic+'}',{compilerOptions:{
    target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const result={} as {Harness:new()=>Bar};
  new Function('exports','chatCommandCatalog','commandQuery','matchingCommands','KeyType','KeyCode',js)(
    result,chatCommandCatalog,commandQuery,matchingCommands,{Up:1,Down:0},
    {KEYCODE_ENTER:13,KEYCODE_NUMPAD_ENTER:14,KEYCODE_DPAD_CENTER:15,KEYCODE_DPAD_UP:16,KEYCODE_DPAD_DOWN:17,KEYCODE_ESCAPE:27});
  return Object.assign(new result.Harness(),{controller:c,identity:c.snapshot().chat.id,state:c.snapshot(),text:'/',
    selectionStart:1,selectionEnd:1,commandFocused:true});
}
const tick=()=>new Promise<void>(resolve=>setImmediate(resolve));
test('no roles is valid, rejected role reads keep tasks visible and retry recovers the saved role without changing draft',async()=>{
  const c=previewController(true);await c.initialize();
  assert.deepEqual(await chatCommandCatalog(c),{entries:[],failed:false});
  const roles=c.ports.localRoles!;await roles.save({name:'Reader',description:'local'},null);
  await c.ports.savedTasks!.save({name:'Daily',instruction:'original',parameterized:false});
  const read=roles.list.bind(roles);
  const logged:string[]=[];c.log=(_area,stage)=>{logged.push(stage);};
  let attempts=0;
  roles.list=()=>{
    if(++attempts===1)throw Error('denied');
    if(attempts===2)return Promise.reject(Error('failure'));
    return read();
  };
  c.draft('/');
  const bar=mount(c);bar.changeCommands();await tick();
  assert.equal(bar.showingCommands,true);assert.equal(bar.commandLoadFailed,true);
  assert.deepEqual(bar.commands.map(item=>item.name),['Daily']);
  bar.retryCommands();bar.retryCommands();await tick();
  assert.equal(attempts,2);assert.equal(bar.commandLoadFailed,true);assert.equal(bar.commandLoading,false);
  bar.retryCommands();await tick();
  assert.equal(attempts,3);assert.equal(bar.commandLoadFailed,false);
  assert.deepEqual(bar.commands.map(item=>item.name),['Daily','Reader']);
  assert.deepEqual(logged,['chat.commands.roles','chat.commands.roles']);
  assert.equal(c.snapshot().chat.input,'/');assert.equal(c.runtime.active(),false);
  assert.deepEqual((await chatCommandCatalog(c)).entries.map(e=>e.name),['Daily','Reader']);
});
test('a late role read cannot reopen a dismissed panel and an edited query filters the actual response',async()=>{
  const c=previewController(true);await c.initialize();
  const roles=c.ports.localRoles!;
  await roles.save({name:'Reader',description:'local'},null);
  await roles.save({name:'Writer',description:'local'},null);
  const read=roles.list.bind(roles);
  let finish=()=>{};
  roles.list=async()=>{await new Promise<void>(resolve=>{finish=resolve;});return read();};
  const bar=mount(c);bar.changeCommands();bar.dismissCommands();finish();await tick();
  assert.equal(bar.showingCommands,false);
  bar.resetCommands();bar.changeCommands();
  bar.text='/rea';bar.selectionEnd=4;bar.selectionStart=4;bar.changeCommands();
  finish();await tick();
  assert.equal(bar.showingCommands,true);assert.deepEqual(bar.commands.map(item=>item.name),['Reader']);
  bar.resetCommands();bar.changeCommands();bar.resetCommands();finish();await tick();
  assert.equal(bar.showingCommands,false);assert.deepEqual(bar.commands,[]);
});
test('a failed saved task source does not hide characters or produce an unhandled rejection',async()=>{
  const c=previewController(true);await c.initialize();
  await c.ports.localRoles!.save({name:'Reader',description:'local'},null);
  c.ports.savedTasks!.snapshot=()=>{throw Error('unavailable');};
  const result=await chatCommandCatalog(c);
  assert.equal(result.failed,true);assert.deepEqual(result.entries.map(e=>e.name),['Reader']);
});
test('modified keys never move, accept, or close a command, held Enter chooses only once',async()=>{
  const c=previewController(true);await c.initialize();
  for(const name of ['First','Second'])await c.ports.localRoles!.save({name,description:'local'},null);
  const bar=mount(c);bar.changeCommands();await tick();
  const chosen:string[]=[];bar.chooseCommand=item=>{chosen.push(item.id);};
  for(const key of ['Ctrl','Shift','Alt','Meta','failed']){
    for(const keyCode of [13,17,27]){
      assert.equal(bar.commandKey({type:0,keyCode,metaKey:key==='Meta'?1:0,getModifierKeyState:keys=>{
        if(key==='failed')throw Error('keyboard unavailable');return keys.includes(key);
      }}),false);
    }
    assert.equal(bar.currentCommand,0);assert.deepEqual(chosen,[]);assert.equal(bar.showingCommands,true);
  }
  assert.equal(bar.commandKey({type:0,keyCode:17}),true);assert.equal(bar.currentCommand,1);
  assert.equal(bar.commandKey({type:0,keyCode:13}),true);assert.equal(bar.commandKey({type:0,keyCode:13}),true);
  assert.deepEqual(chosen,[bar.commands[1].id]);bar.commandKey({type:1,keyCode:13});
  assert.equal(bar.commandKey({type:0,keyCode:27}),true);assert.equal(bar.showingCommands,false);
});
for(const first of ['text','selection']){
  test('typing /reader51 with '+first+' first does not retry a failed role read until requested',async()=>{
    const c=previewController(true);await c.initialize();
    const roles=c.ports.localRoles!;
    await roles.save({name:'reader51',description:'command'},null);
    const read=roles.list.bind(roles);
    let attempts=0;
    roles.list=async()=>{if(++attempts===1)throw Error('first read refused');return read();};
    const bar=mount(c);bar.changeCommands();await tick();
    assert.equal(bar.commandLoadFailed,true);
    for(const ch of 'reader51'){
      const value=bar.text+ch;
      const change=()=>{bar.text=value;c.draft(value);bar.changeCommands();};
      const selection=()=>{bar.selectionStart=bar.selectionEnd=value.length;bar.changeCommands();};
      if(first==='text'){change();selection();}else{selection();change();}
      await tick();
    }
    assert.equal(attempts,1);
    assert.equal(bar.showingCommands,true);assert.equal(bar.commandLoadFailed,true);
    const noMatches:ChatCommand[]=[];
    assert.deepEqual(bar.commands,noMatches);
    bar.selectionStart=0;bar.changeCommands();await tick();
    assert.equal(bar.showingCommands,false);bar.retryCommands();assert.equal(attempts,1);
    bar.selectionStart=bar.selectionEnd;bar.changeCommands();await tick();
    assert.equal(bar.showingCommands,true);assert.equal(bar.commandLoadFailed,true);
    bar.retryCommands();await tick();assert.equal(attempts,2);
    assert.equal(bar.commandLoadFailed,false);assert.deepEqual(bar.commands.map(item=>item.name),['reader51']);
    assert.equal(c.snapshot().chat.input,'/reader51');
  });
}

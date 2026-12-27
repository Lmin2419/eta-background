import test from 'node:test';
import assert from 'node:assert/strict';
import {existsSync,readFileSync} from 'node:fs';

test('the original Memory setting reaches the new actual product screen with the same controller identity',()=>{
 const src=new URL('../../../entry/src/main/ets/',import.meta.url);
 const read=(name:string)=>readFileSync(new URL(name,src),'utf8');
 const shell=read('ui/eta/navigation/AgentAppShell.ets');
 const settings=read('ui/pang/shell/PangSettingsHome.ets');
 const fixture=read('pages/PangMemoryInAppPreview.ets');
 const original=read('pages/PangLocalMemoryPreview.ets');
 assert.match(shell,/name === AppRouteName\.Memory\) \{ PangMemoryScreen\(\{state:this\.state,controller:this\.controller,keyboardVisible:this\.keyboardVisible\}\)/);
 assert.match(settings,/ui_memory_b55ff5'\),controlId:'pang-settings-row-memory'.*onAction:\(\)=>this\.controller\?\.openMemory\(\)/);
 assert.match(fixture,/AgentAppShell\(\{state:this\.state,keyboardVisible:false,preview:true,controller:this\.controller\}\)/);
 assert.match(fixture,/localMemoryPreviewController\('synthetic memory fixture'\)/);
 assert.match(original,/PangMemoryScreen\(/);
 assert.equal(existsSync(new URL('ui/eta/screens/AgentMemoryScreen.ets',src)),false);
});

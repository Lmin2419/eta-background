// GlobalSearch.kt + SettingsSearchTest.kt @ bc970716.
import assert from 'node:assert/strict';
import test from 'node:test';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { matchingCommands, GlobalRow,globalKey,restoredSearchOffset } from '../../../entry/src/main/ets/core/pang/shell/globalSearch';
function origin(row:GlobalRow,query:string){return {query,key:globalKey(row),expanded:[row.kind],offset:27};}
test('Android exact, prefix, contains and in-order sparse search is stable and ignores instruction text',()=>{
 const names=['Xde','D_e','Dec','de','ed','DE','desk','desk2'];
 const items=names.map((name,i):GlobalRow=>({kind:'task',id:String(i),revision:1,name}));
 assert.deepEqual(matchingCommands(items,' De ').map(x=>x.name),['de','DE','Dec','desk','desk2','Xde','D_e']);
 assert.deepEqual(matchingCommands(items,' '),[]);
});
test('an explicit task result opens a separate durable draft and back restores the query, expansion and offset',async()=>{
 const shell=previewController();await shell.initialize();
 const svc=shell.ports.savedTasks!;
 const previous=shell.ports.chats.selectedId;shell.draft('preserve');
 const id=await svc.save({name:'触感检查',instruction:'daily {{topic}}',parameterized:true});
 assert.deepEqual(shell.globalMatches('触感').tasks,[]);
 assert.equal(shell.openLocalSearch(),true);shell.searchConversations('触感');
 const matches=shell.globalMatches('触感');
 assert.equal(matches.tasks[0].id,id);
 assert.deepEqual(shell.globalMatches('daily').tasks,[]);
 const restore=origin(matches.tasks[0],'触感');
 assert.equal(await shell.openSearchResult(matches.tasks[0],restore,()=>''),true);
 const draft=shell.ports.chats.selectedId;
 assert.notEqual(previous,draft);
 assert.equal(shell.ports.chats.get(draft)?.turns.length,0);
 assert.equal(shell.ports.drafts.message(draft).text,'daily {{topic}}');
 assert.equal(shell.ports.drafts.message(previous).text,'preserve');
 assert.equal(shell.back(),true);assert.equal(shell.snapshot().search,'触感');
 assert.deepEqual(shell.restoredSearch(),restore);
 assert.equal(shell.back(),true);assert.equal(shell.restoredSearch(),undefined);
 await shell.ports.drafts.load();
 assert.equal(shell.ports.drafts.message(draft).text,'daily {{topic}}');
 assert.equal(shell.openLocalSearch(),true);shell.searchConversations('触感');
 await svc.save({name:'触感检查',instruction:'changed',parameterized:false},id,1);
 assert.equal(await shell.openSearchResult(matches.tasks[0],restore,()=>''),false);
 assert.equal(shell.ports.chats.selectedId,draft);
 assert.equal(shell.ports.drafts.message(draft).text,'daily {{topic}}');
});
test('an enabled installed skill drafts localized text only if the current selection is still available',async()=>{
 const shell=previewController();await shell.initialize();
 assert.equal(shell.openLocalSearch(),true);
 shell.searchConversations('creator');
 assert.deepEqual(shell.globalMatches('creator').skills,[]);
 await shell.ports.activeSkills!.set('skill-creator',true);
 const row=shell.globalMatches('creator').skills[0];
 assert.equal(row.name,'skill-creator');
 const place=origin(row,'creator');
 await shell.ports.activeSkills!.set('skill-creator',false);
 assert.equal(await shell.openSearchResult(row,place,name=>'Use '+name),false);
 await shell.ports.activeSkills!.set('skill-creator',true);
 assert.equal(await shell.openSearchResult(row,place,name=>'Use '+name),true);
 const current=shell.ports.chats.selectedId;
 assert.equal(shell.ports.drafts.message(current).text,'Use skill-creator');
 assert.equal(shell.ports.chats.get(current)?.turns.length,0);
});

test('a settings hit returns to the exact search, including its expanded group and bottom alignment',async()=>{
 const shell=previewController();await shell.initialize();
 assert.equal(shell.openLocalSearch(),true);shell.searchConversations('MCP');
 const opened={query:'MCP',key:'setting-route_mcp_servers',expanded:['task'],offset:212,atEnd:true};
 assert.equal(shell.openSettingsCategory('Tools',opened),true);
 assert.equal(shell.snapshot().localPanel?.kind,'settingsCategory');
 assert.equal(shell.back(),true);
 assert.equal(shell.snapshot().localPanel?.kind,'localSearch');
 assert.deepEqual(shell.restoredSearch(),opened);
 assert.equal(shell.back(),true);
 assert.equal(shell.restoredSearch(),undefined);
 assert.equal(shell.snapshot().localPanel,null);
});

test('a regular settings visit cannot revive a previous search',async()=>{
 const shell=previewController();await shell.initialize();
 shell.navigateHub('settings');
 assert.equal(shell.openSettingsCategory('Tools'),true);
 assert.equal(shell.back(),true);
 assert.equal(shell.restoredSearch(),undefined);
 assert.equal(shell.snapshot().screen,'settings');
});

test('late results keep the chosen item at the same height without jumping backwards past the start',()=>{
 const position={query:'task',key:'task-a',offset:90,rowTop:155,expanded:[]};
 assert.equal(restoredSearchOffset(position,238),173);
 assert.equal(restoredSearchOffset(position,110),45);
 assert.equal(restoredSearchOffset(position,20),0);
 assert.equal(restoredSearchOffset(position,undefined),90);
 assert.equal(restoredSearchOffset(position,NaN),90);
});

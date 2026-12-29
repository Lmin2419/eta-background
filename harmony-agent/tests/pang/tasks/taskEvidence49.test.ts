import test from 'node:test';
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {RunControl,ToolResult} from '../../../entry/src/main/ets/core/types';
import {foundationChatMessages} from '../../../entry/src/main/ets/core/eta/foundationChatMessages';
import {toolActivityMessage} from '../../../entry/src/main/ets/core/eta/model/conversation';
import {completionHeadline} from '../../../entry/src/main/ets/core/pang/tasks/taskCompletion';
import {TaskEvidence,EvidenceDevice,evidenceBytes,evidenceItems,evidenceLink} from '../../../entry/src/main/ets/core/pang/tasks/taskEvidence';

test('completion card attaches only to one terminal outcome with actual tools',()=>{
 const row={id:'r',model:'L',request:'save',reasoning:'',reply:'# **Done**. other',notice:'',resultStatus:'completed' as const,
   status:'',active:false,elapsedMs:550,usage:{inputTokens:100,outputTokens:1,cachedTokens:null,contextTokens:null,reasoningTokens:null}};
 const steps=new Map([['r',[toolActivityMessage('t','file_write','Success')]]]);
 const messages=foundationChatMessages([row],[],steps);
 assert.equal(messages.filter(m=>m.completion).length,1);
 assert.deepEqual(messages.at(-1)?.completion,{turn:'r',headline:'Done',outcome:'success',failure:'',elapsedMs:550,tokens:101,tools:['file_write'],failed:0});
 assert.equal(foundationChatMessages([row]).some(m=>!!m.completion),false);
 assert.equal(foundationChatMessages([{...row,active:true}],[],steps).some(m=>!!m.completion),false);
 const failure=foundationChatMessages([{...row,resultStatus:'failed',notice:'offline'}],[],steps);
 assert.deepEqual(failure.filter(m=>m.completion).map(m=>[m.kind,m.completion!.headline]),[['notice','offline']]);
 assert.equal(completionHeadline('> 事情办好。细节'),'事情办好');
 assert.equal(completionHeadline('| table |'),'');
 assert.equal(completionHeadline('~~~ts'),'');
});
function fixture(){
 let saved='',serial=0,failed=false,active='r',bad=0;
 const files=new Map<string,string|Uint8Array>();
 let result:ToolResult={ok:true};
 const device:EvidenceDevice={
   write:async(id,data)=>{files.set(id,data);},read:async id=>String(files.get(id)),discard:async id=>{files.delete(id);},
   select:async()=>new Uint8Array([1,2,3]),photo:async id=>'private:'+id,open:async()=> 'opened'
 };
 const repo=()=>new TaskEvidence({read:async()=>saved,write:async raw=>{if(failed)throw Error('disk');saved=raw;}},
   device,()=> '12345678-1234-1234-1234-'+String(++serial).padStart(12,'0'));
 const evidence=repo(),tool=evidence.attach({definitions:[],device:{execute:async()=>result,invalidate(){}}},'owner',
   ()=>active,()=>[],()=>{bad++;});
 return {repo,evidence,device,files,fail:()=>{failed=true;},errors:()=>bad,setResult:(value:ToolResult)=>{result=value;},
   execute:(name:string,args:Record<string,unknown>)=>tool.device.execute(name,args,new RunControl())};
}
test('successful overwrite snapshots exact bytes; edit removes the stale copy but leaves a reference to the original',async()=>{
 const f=fixture(),args={name:'notes.md',text:'你好'};
 await f.execute('file_write',args);
 const row=await f.repo().list('owner','r');
 assert.equal(await f.evidence.text(row,row.documents[0]),args.text);
 assert.equal(row.documents[0].bytes,6);
 assert.equal((await f.evidence.list('other','r')).documents.length,0);
 await f.execute('file_edit',args);
 const updated=await f.evidence.list('owner','r');
 assert.equal(updated.documents[0].copy,'');
 await assert.rejects(()=>f.evidence.text(row,row.documents[0]));
 assert.equal(f.files.size,0);
 assert.equal(await f.evidence.open(updated,updated.documents[0]),'opened');
});
test('evidence excludes refused writes, sensitive memory and web credentials; a failed write leaves the previous copy',async()=>{
 const f=fixture();
 await f.execute('file_write',{name:'MEMORY.md',text:'hidden'});
 await f.execute('file_write',{name:'../private',text:'hidden'});
 f.setResult({ok:false});await f.execute('file_write',{name:'x',text:'not saved'});
 f.setResult({ok:true,data:{sensitive:true}});await f.execute('file_write',{name:'x',text:'private'});
 assert.equal(f.files.size,0);
 for(const url of ['file:///tmp/a','https://user@example.com/a','https://example.com/?token=123','https://example.com/#private'])assert.equal(evidenceLink(url),'');
 f.setResult({ok:true,data:{results:[{title:'Public',url:'https://example.com/news'},{url:'https://example.com/?query'}]}});
 await f.execute('web_search',{});
 await f.execute('browser_open',{url:'https://example.com/page'});
 await f.execute('file_write',{name:'x',text:'first'});
 f.fail();
 assert.equal((await f.execute('file_write',{name:'x',text:'second'})).ok,true);
 const row=await f.evidence.list('owner','r');
 assert.equal(f.errors(),1);
 assert.equal(await f.evidence.text(row,row.documents[0]),'first');
 assert.equal(f.files.size,1);
 assert.deepEqual(row.sources,[{title:'Public',url:'https://example.com/news'}]);
 assert.deepEqual(evidenceItems(row).map(i=>i.kind),['doc','link']);
});
test('photo chosen before clear cannot appear afterwards; private quota and failed reads are explicit',async()=>{
 const f=fixture();
 let finish:(value:Uint8Array)=>void=()=>{};
 f.device.select=()=>new Promise(resolve=>{finish=resolve;});
 const pending=f.evidence.select('owner','r');
 await f.evidence.clear(async()=>{f.files.clear();});
 finish(new Uint8Array([2]));assert.equal(await pending,false);
 assert.equal((await f.evidence.usage()).items,0);
 f.device.select=async()=>new Uint8Array(evidenceBytes+1);
 await assert.rejects(()=>f.evidence.select('owner','r'));
 f.device.select=async()=>new Uint8Array([1]);
 assert.equal(await f.evidence.select('owner','r'),true);
 const row=await f.repo().list('owner','r');
 assert.equal(await f.evidence.photo(row),'private:'+row.photo);
 await f.evidence.clear(async()=>{f.files.clear();});
 await assert.rejects(()=>f.evidence.photo(row));
});

test('save and repeat use the exact selected turn, never a URL argument or another conversation draft',async()=>{
 const shell=previewController();await shell.initialize();
 try{
   shell.draft('daily digest');await shell.send();
   const owner=shell.ports.chats.selectedId;await shell.runtime.idleConversation(owner);
   const item=shell.ports.chats.get(owner)!.turns.at(-1)!;
   const id=item.id+'-assistant';
   assert.equal(shell.taskPrompt(id),'daily digest');
   assert.equal(await shell.saveTurnTask(id),'saved');
   assert.equal(shell.ports.savedTasks?.snapshot().items[0].instruction,'daily digest');
   assert.equal(shell.repeatTurnTask('other-assistant'),false);
   assert.equal(shell.openLinePage('ScheduledTaskEditor','turn:unknown'),false);
   assert.equal(shell.repeatTurnTask(id),true);
   assert.equal(shell.snapshot().linePages.at(-1)?.name,'ScheduledTaskEditor');
   assert.equal(shell.snapshot().linePages.at(-1)?.argument,'turn:'+id);
 }finally{shell.foreground(false);}
});

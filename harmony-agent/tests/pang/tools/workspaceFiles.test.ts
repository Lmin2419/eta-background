import test from 'node:test';
import assert from 'node:assert/strict';
import { WorkspaceFiles } from '../../../entry/src/main/ets/core/pang/tools/workspaceFiles';
import { WorkspaceTools,type WorkspaceBackend } from '../../../entry/src/main/ets/core/workspace';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { linePageForSettingRow,PangLinePageStack } from '../../../entry/src/main/ets/core/pang/base/linePages';
import { availableShellSettingRows,localSettingEntryCategory } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

function fixture(){
  const data=new Map<string,string>();
  const backend:WorkspaceBackend={
    list:async()=>[...data].map(([name,text])=>({name,size:text.length,modifiedAt:0})),
    read:async name=>{if(!data.has(name))throw Error('missing');return data.get(name)!;},
    write:async(name,text)=>{data.set(name,text);},
    remove:async name=>{data.delete(name);}
  };
  const exports:string[]=[];
  const open=()=>new WorkspaceFiles(backend,{
    importFiles:async()=>{data.set('table.csv','a,b');return ['table.csv'];},
    exportFile:async name=>{exports.push(name);return true;}
  });
  return {data,backend,open,exports};
}

test('the tools category exposes a real argument-free workspace only with a workspace store',()=>{
  const base={linePages:true,appearance:false,language:false,memory:false};
  assert.ok(!availableShellSettingRows(base).includes('capability_workspace'));
  assert.ok(availableShellSettingRows({...base,workspace:true}).includes('capability_workspace'));
  assert.equal(localSettingEntryCategory('capability_workspace'),'Tools');
  assert.equal(linePageForSettingRow('capability_workspace'),'Workspace');
  const stack=new PangLinePageStack();
  assert.equal(stack.open('Workspace','../other'),false);
  assert.equal(stack.open('Workspace'),true);
  assert.equal(stack.open('LinuxFiles'),false);
  assert.equal(stack.back(),true);assert.equal(stack.size,0);
});
test('workspace import, edit, export and delete use the same durable files as the chat tools after reopen',async()=>{
  const f=fixture(),files=f.open(),control=new RunControl();
  const tools=new WorkspaceTools(f.backend);
  await files.save({name:'notes.md',original:null,text:'first'});
  assert.equal(await files.importFiles(),1);
  const rows=await f.open().list();
  assert.deepEqual(rows.map(r=>r.name),['notes.md','table.csv']);
  assert.equal(await files.exportFile(rows[1]),true);assert.deepEqual(f.exports,['table.csv']);
  const draft=await f.open().edit(rows[0]);
  assert.equal(draft.text,'first');
  await files.save({...draft,text:'next'});
  assert.deepEqual((await tools.execute('file_read',{name:'notes.md'},control)).data,{text:'next'});
  await tools.execute('file_edit',{name:'notes.md',old_text:'next',new_text:'from chat'},control);
  assert.equal((await f.open().edit((await files.list())[0])).text,'from chat');
  await files.remove(rows[1]);
  assert.deepEqual((await f.open().list()).map(r=>r.name),['notes.md']);
});
test('a stale or conflicting editor cannot overwrite a parallel assistant edit or publish a stale selection',async()=>{
  const f=fixture(),files=f.open(),tools=new WorkspaceTools(f.backend);
  f.data.set('a.txt','before');
  const row=(await files.list())[0],draft=await files.edit(row);
  await tools.execute('file_write',{name:'a.txt',text:'after'},new RunControl());
  await assert.rejects(()=>files.save({...draft,text:'stale'}));
  await assert.rejects(()=>files.save({...draft,original:null}));
  await assert.rejects(()=>files.remove(row));
  await assert.rejects(()=>files.exportFile(row));
  assert.deepEqual(f.exports,[]);assert.equal(f.data.get('a.txt'),'after');
});
test('reserved memory names, hidden entries, invalid paths and binary data stay outside the text editor',async()=>{
  const f=fixture(),files=f.open();
  for(const name of ['MEMORY.md','MEMORY-role-person.md','../gone','/x','a/b.txt','.hidden.txt']){
    f.data.set(name,'secret');await assert.rejects(()=>files.save({name,text:'x',original:null}));
  }
  assert.deepEqual(await files.list(),[]);
  f.data.set('a.txt','binary\0payload');f.data.set('b.png','raw');
  for(const row of await files.list())await assert.rejects(()=>files.edit(row));
  await assert.rejects(()=>files.save({name:'b.pdf',text:'x',original:null}));
});

test('large edits and late matches use the Android byte budget across workspace and chat',async()=>{
  const f=fixture(),files=f.open(),tools=new WorkspaceTools(f.backend);
  for(let i=0;i<101;i++)f.data.set('item-'+i+'.md','unrelated');
  const name='large.txt',text='字'.repeat(150000)+'late match';
  await files.save({name,text,original:null});
  const row=(await f.open().list()).find(x=>x.name===name)!;
  assert.equal((await f.open().edit(row)).text,text);
  const result=await tools.execute('file_search',{query:'late match'},new RunControl());
  assert.equal((result.data as {matches:{name:string}[]}).matches[0].name,name);
  const boundary='😃'.repeat(131072);
  await tools.execute('file_write',{name,text:boundary},new RunControl());
  await assert.rejects(()=>files.save({name,text:boundary+'x',original:boundary}));
  await assert.rejects(()=>tools.execute('file_write',{name,text:boundary+'x'},new RunControl()));
  assert.equal(f.data.get(name),boundary);
});

test('long filenames keep their extension across save, edit and reopen, with the filesystem byte limit enforced',async()=>{
 const f=fixture(),files=f.open();
 const name='a'.repeat(249)+'字.md';
 assert.equal(Buffer.byteLength(name),255);
 await files.save({name,original:null,text:'first'});
 const [row]=await f.open().list();
 assert.equal(row.name,name);
 const draft=await f.open().edit(row);
 assert.deepEqual(draft,{name,original:'first',text:'first'});
 await files.save({...draft,text:'second'});
 assert.equal((await f.open().edit((await f.open().list())[0])).text,'second');
 await assert.rejects(()=>files.save({name:'a'+name,original:null,text:'too long'}));
 assert.deepEqual([...f.data],[[name,'second']]);
});

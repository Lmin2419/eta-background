// Ported from data/importer/ExternalChatReaderTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import ts from 'typescript';
import {codec,zip} from '../../eta/support/skillFixture';
import * as conversations from '../../../entry/src/main/ets/core/conversations';
import * as encryption from '../../../entry/src/main/ets/core/pang/data/backupEncryption';
import * as archive from '../../../entry/src/main/ets/core/import/externalChatArchive';
import * as pang from '../../../entry/src/main/ets/core/import/pangTextReader';
import type {ImportTextPreview} from '../../../entry/src/main/ets/core/import/conversationPreview';

const raw=JSON.stringify([{uuid:'sample',name:'旅行',created_at:'2024-01-01T00:00:00Z',chat_messages:[
  {sender:'human',content:[{type:'text',text:'上海'}]},
  {sender:'assistant',text:'出发 🐾',content:[]}]}]);
const bytes=zip([['conversations.json',raw]],true);
const code=ts.transpileModule(readFileSync('entry/src/main/ets/platform/LocalConversationJsonPicker.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
function setup(data=bytes){
  const state={uris:['file://selected'],closeError:false,openError:false,statError:false,negativeSize:false,wrongType:false,deny:false,current:true,empty:false,fail:false,changed:false,opens:0,reads:0,closed:0,chunk:1,cancelAt:0};
  const picker={DocumentSelectOptions:class{},DocumentViewPicker:class{
    async select(){if(state.deny)throw Error('file://private');return state.empty?[]:state.uris;}
  }};
  const io={OpenMode:{},open:async()=>{state.opens++;if(state.openError)throw Error('file://private');state.reads=0;return {fd:5};},
    stat:async()=>{
      if(state.statError)throw Error('file://private');
      return {isFile:()=>!state.wrongType||!state.reads,size:state.negativeSize?-1:data.length,mtime:state.changed&&state.reads?8:3};
    },
    close:async()=>{state.closed++;if(state.closeError)throw Error('file://private');},
    read:async(_:number,buffer:ArrayBuffer,opt:{offset:number})=>{
      if(state.fail)throw Error('file://private');
      if(++state.reads===state.cancelAt)state.current=false;
      const piece=data.subarray(opt.offset,opt.offset+Math.min(buffer.byteLength,state.chunk));
      new Uint8Array(buffer).set(piece);
      return piece.length;
    }};
  const modules:Record<string,object>={
    '@kit.CoreFileKit':{picker,fileIo:io},'@kit.ArkTS':{util:{TextDecoder:{create:()=>{
      const decoder=new TextDecoder('utf-8',{fatal:true});
      return {decodeToString:(p:Uint8Array,opts?:TextDecodeOptions)=>decoder.decode(p,opts)};
    }}}},
    '../core/import/pangTextReader':pang,'../core/conversations':conversations,'../core/import/externalChatArchive':archive,
    '../core/pang/data/backupEncryption':encryption,'./pang/media/ChatAttachmentStore':{DocumentCodec:class{inflateRaw=codec.inflateRaw;}}};
  const api={} as {chooseLocalConversationJson:(ctx:object,current:()=>boolean,zip:boolean,mode:string)=>Promise<ImportTextPreview[]|null>};
  new Function('exports','require',code)(api,(k:string)=>{assert.ok(k in modules,k);return modules[k];});
  return {state,open:()=>api.chooseLocalConversationJson({},()=>state.current,false,'auto')};
}

test('the document picker recognizes a ZIP signature split across 1, 2 or 3 byte reads and produces the same preview as JSON',async()=>{
  const direct=setup(new TextEncoder().encode(raw));
  const expected=await direct.open();assert.equal(expected?.[0].conversations.length,1);
  for(const size of [1,2,3,4,65536]){
    const {open,state}=setup();state.chunk=size;
    assert.deepEqual(await open(),expected);
    assert.equal(state.closed,1);
  }
});
test('cold start, picker cancellation, refusal, empty file and interrupted reads cannot submit a stale preview',async()=>{
  const {state,open}=setup();
  assert.equal(state.opens,0);state.empty=true;assert.equal(await open(),null);
  state.empty=false;state.deny=true;
  await assert.rejects(open(),e=>archive.externalProblem(e)==='unreadable'&&!String(e).includes('file://'));
  assert.equal(state.opens,0);state.deny=false;
  state.cancelAt=1;assert.equal(await open(),null);
  assert.equal(state.reads,1);assert.equal(state.closed,1);
  state.current=true;state.cancelAt=0;state.fail=true;
  await assert.rejects(open(),e=>archive.externalProblem(e)==='unreadable'&&!String(e).includes('file://'));
  assert.equal(state.closed,2);
  state.fail=false;state.changed=true;
  await assert.rejects(open(),e=>archive.externalProblem(e)==='unreadable');
  assert.equal(state.closed,3);
  state.changed=false;
  assert.equal((await open())?.[0].conversations.length,1);assert.equal(state.closed,4);
  const empty=setup(new Uint8Array(0));
  await assert.rejects(empty.open(),e=>archive.externalProblem(e)==='invalid');
  assert.equal(empty.state.closed,1);
});


test('the picker refuses blank URI bodies before opening any file and still accepts a real selection',async()=>{
  const {open,state}=setup(new TextEncoder().encode(raw));
  for(const uris of [['file://'],['file://   '],[''],['file://one','file://two']]){
    state.uris=uris;
    await assert.rejects(open(),e=>archive.externalProblem(e)==='unreadable');
    assert.equal(state.opens,0);
  }
  state.uris=['file://selected'];
  assert.equal((await open())?.[0].conversations.length,1);
  assert.equal(state.closed,1);
});

test('lost access, impossible size, changed type and close failures must not present importable chats or filenames',async()=>{
  for(const key of ['openError','statError','negativeSize','wrongType','closeError'] as const){
    const {open,state}=setup(new TextEncoder().encode(raw));
    state[key]=true;
    await assert.rejects(open(),e=>archive.externalProblem(e)==='unreadable'&&!String(e).includes('file://'),key);
    assert.equal(state.closed,key==='openError'?0:1);
    state[key]=false;
    assert.equal((await open())?.[0].conversations.length,1);
  }
});

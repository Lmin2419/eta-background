// Production text and sharing adapters, with no system clipboard, external app or real file access.
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as destination from '../../../entry/src/main/ets/core/pang/chat/markdownWebLink';
import * as documents from '../../../entry/src/main/ets/core/pang/chat/conversationShare';
import * as writer from '../../../entry/src/main/ets/core/eta/markdownExportWriter';

const compile=(name:string)=>transpileModule(readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8'),
  {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const textCode=compile('EtaTextActions'),shareCode=compile('ShareDevice'),utf8Code=compile('Utf8');
function host(){
  const errors=new Set<string>(),calls:string[]=[];
  const check=(name:string)=>{calls.push(name);if(errors.has(name))throw Error('system denied');};
  const context={cacheDir:'/private',startAbility:async(arg:{action:string;uri:string})=>{
    assert.equal(arg.action,'ohos.want.action.viewData');assert.equal(arg.uri,'https://example.org/');check('view');
  }};
  const state={uri:'file://app/document.md',created:false,data:Buffer.alloc(0),clipboard:'prior',shared:''};
  const api={
    OpenMode:{WRITE_ONLY:1,CREATE:2,NOFOLLOW:4},
    access:async()=>{check('access');return state.created;},
    mkdir:async(dir:string)=>{check('mkdir');if(dir.endsWith('shared_conversations'))state.created=true;},
    listFile:async(dir:string)=>dir.endsWith('shared_conversations')
      ?['1000000000000-00000000-0000-0000-0000-000000000000']:['document.md'],
    lstat:async(dir:string)=>{
      if(!dir.endsWith('.md'))throw Error('already deleted');
      return {isFile:()=>true};
    },
    open:async()=>{check('open');return {fd:9};},
    write:async(_:number,chunk:ArrayBuffer)=>{
      check('write');
      const first=Buffer.from(chunk).subarray(0,3);
      state.data=Buffer.concat([state.data,first]);
      return first.length;
    },
    fsync:async()=>check('flush'),stat:async()=>({size:state.data.length}),
    close:async()=>check('close'),unlink:async()=>check('unlink'),rmdir:async()=>check('rmdir')
  };
  const modules:Record<string,object>={
    '@kit.BasicServicesKit':{pasteboard:{MIMETYPE_TEXT_PLAIN:'text/plain',
      createData:(_:string,text:string)=>text,getSystemPasteboard:()=>({
        setData:async(text:string)=>{check('copy');state.clipboard=text;}
      })}},
    '@kit.ArkTS':{util:{TextEncoder:class {
      encodeInto(text:string){return new TextEncoder().encode(text);}
    },generateRandomUUID:()=>'00000000-0000-0000-0000-000000000000'}},
    '@kit.CoreFileKit':{fileIo:api,fileUri:{getUriFromPath:()=>state.uri}},
    '@kit.ImageKit':{},'@kit.MediaLibraryKit':{},
    '../core/pang/chat/markdownWebLink':destination,
    '../core/eta/markdownExportWriter':writer,
    '../core/pang/chat/conversationShare':documents,
    '../../../default/ets/platform/ShareService':{
      showMarkdownShare:async(_:object,uri:string)=>{check('document');state.shared=uri;},
      showTextShare:async(_:object,text:string)=>{check('share');state.shared=text;}
    }
  };
  function execute(code:string):object{
    const output={};
    runInNewContext(code,{exports:output,require:(key:string)=>{assert.ok(modules[key],key);return modules[key];}});
    return output;
  }
  modules['./Utf8']=execute(utf8Code);
  const text=execute(textCode) as {copyEtaText(value:string):Promise<void>;openEtaLink(context:object,url:string):Promise<void>};
  const share=execute(shareCode) as {shareSelectionText(context:object,value:string):Promise<void>;
    shareConversationDocument(context:object,name:string,markdown:string):Promise<void>};
  return {state,calls,errors,context,copy:text.copyEtaText,
    open:(url:string)=>text.openEtaLink(context,url),send:(value:string)=>share.shareSelectionText(context,value),
    document:(value:string,name='document.md')=>share.shareConversationDocument(context,name,value)};
}
test('empty selection and invalid link cannot clear clipboard, start another app or open a share sheet',async()=>{
  const {copy,send,open,document,context,calls,state}=host();
  await assert.rejects(copy(''));await assert.rejects(send(''));
  await assert.rejects(open(''));await assert.rejects(open('file:///private'));
  await assert.rejects(document(''));await assert.rejects(document('example','../bad.md'));
  context.cacheDir='';await assert.rejects(document('example'));
  assert.deepEqual(calls,[]);assert.equal(state.clipboard,'prior');
});
test('the clipboard, system link and share chooser propagate refusal and allow the next explicit action',async()=>{
  const {copy,send,open,errors,state,calls}=host();
  const url='https://example.org/';
  errors.add('copy');errors.add('share');errors.add('view');
  await assert.rejects(copy('new'));await assert.rejects(send('new'));await assert.rejects(open(url));
  assert.equal(state.clipboard,'prior');assert.equal(state.shared,'');
  errors.clear();await copy('  原文  ');await send('新分享');await open(url);
  assert.equal(state.clipboard,'  原文  ');assert.equal(state.shared,'新分享');
  assert.deepEqual(calls,['copy','share','view','copy','share','view']);
});
test('first share creates a private folder, survives expired entries and finishes UTF-8 short writes before opening',async()=>{
  const {document,state,calls}=host();
  await document('测试短写 📂');
  assert.equal(state.data.toString('utf8'),'测试短写 📂');
  assert.equal(state.shared,state.uri);
  assert.deepEqual(calls.slice(0,4),['access','mkdir','mkdir','open']);
  assert.deepEqual(calls.slice(-3),['flush','close','document']);
});
test('an empty file URI, picker refusal or I/O error cleans up the temporary share and cannot report success',async()=>{
  for(const action of ['empty','write','flush','document']){
    const {document,state,calls,errors}=host();
    if(action==='empty')state.uri='';else errors.add(action);
    await assert.rejects(document('example'),/Document share unavailable/);
    assert.equal(state.shared,'');
    assert.deepEqual(calls.slice(-2),['unlink','rmdir']);
    assert.equal(calls.includes('document'),action==='document');
  }
});

// Local voice catalogue and browser page in the disposable acceptance build.
import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {compileFunction, createContext, runInContext} from 'node:vm';
import {transpileModule, ScriptTarget, ModuleKind} from 'typescript';
import {AccountVoiceQuery, VoiceRequest} from '../../../entry/src/main/ets/core/speech/accountVoices';
import {BROWSER_READ_SCRIPT, BrowserTools} from '../../../entry/src/main/ets/core/browser';
import {BrowserReceiptHistory} from '../../../entry/src/main/ets/core/eta/browser/browserStrip';
import {chatBrowser} from '../../../entry/src/main/ets/core/pang/tools/chatBrowser';
import {RunControl} from '../../../entry/src/main/ets/core/types';

const sampleSource=readFileSync('scripts/pang-ci/native/overlay/MediaSamples.ets','utf8');
const code=transpileModule(sampleSource,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const samples=compileFunction(code+'\nreturn exports;', ['exports'])({}) as {
  sampleCatalogRequest:(request:VoiceRequest)=>VoiceRequest;
  receiptPage:string;
};

test('native catalogue isolates local requests, preserves paging and never forwards key material',async()=>{
  const routes:string[]=[],query=new AccountVoiceQuery();
  async function load(input:VoiceRequest){
    const next=samples.sampleCatalogRequest(input);
    assert.deepEqual(next.headers,next.post?{'Content-Type':'application/json'}:{});
    assert.equal(new URL(next.url).origin,'http://10.0.2.2:18080');
    const path=new URL(next.url).pathname;routes.push(path);
    return {status:200,body:JSON.stringify({voices:[],next_page_token:path.endsWith('/first')?'more':''})};
  }
  for(const base of ['https://generativelanguage.googleapis.com','https://empty.example','https://denied.example'])
    await query.request('gemini',base,'exampleonly',load);
  await query.request('minimax','https://api.minimax.cn','sample',load);
  assert.deepEqual(routes,['first','more','empty','denied','minimax'].map(name=>'/sample-voices/'+name));
  await assert.rejects(query.request('gemini','https://unrelated.example','exampleonly',load),/Unexpected sample/);
  await assert.rejects(query.request('gemini','https://empty.example','different',load),/Unexpected sample/);
  await assert.rejects(query.request('minimax','https://api.minimax.cn','',load),/missing/);
  assert.equal(routes.length,5);
});

test('receipt sample uses a single local input, production observation, approval and privacy strip',async()=>{
  class Field {
    readonly tagName='INPUT';isConnected=true;type='text';label='';valueText='';
    set value(text:string){this.valueText=text;}
    setAttribute(name:string,text:string){assert.equal(name,'aria-label');this.label=text;}
    getAttribute(name:string){return name==='aria-label'?this.label:'';}
    getBoundingClientRect(){return {x:10,y:10,top:10,left:10,bottom:50,right:110,width:100,height:40};}
    focus(){} dispatchEvent(){}
  }
  const fields:Field[]=[];
  const doc={title:'',body:{get childElementCount(){return fields.length;},appendChild:(f:Field)=>fields.push(f)},
    querySelectorAll:()=>fields,createElement:(tag:string)=>{assert.equal(tag,'input');return new Field();},
    elementFromPoint:()=>fields[0]};
  const location={href:'https://example.invalid'};
  const context=createContext({location,window:{},document:doc,innerHeight:740,innerWidth:390,
    getComputedStyle:()=>({}),HTMLInputElement:Field,Event});
  assert.throws(()=>runInContext(samples.receiptPage,context),/Expected empty page/);
  location.href='about:blank';
  const browser=new BrowserTools({ready:()=>true,navigate:async()=>assert.fail('unexpected navigation'),invalidate(){},
    async script(src){return runInContext((src===BROWSER_READ_SCRIPT?samples.receiptPage:'')+src,context);}});
  let approve=false;
  const history=new BrowserReceiptHistory();
  const tools=history.observe(chatBrowser(browser,()=>true,async()=>approve),()=>true);
  const control=new RunControl();
  const observed=await tools.device.execute('browser_read',{},control);
  assert.equal(observed.ok,true);
  const args={observation_id:observed.data?.observation_id,node_id:0,text:'blue'};
  assert.equal((await tools.device.execute('browser_input',args,control)).code,'DENIED');
  assert.equal(fields[0].valueText,'');assert.equal(history.read().length,1);
  approve=true;
  assert.equal((await tools.device.execute('browser_input',args,control)).ok,true);
  assert.equal(fields[0].valueText,'blue');
  assert.deepEqual(history.read().map(v=>[v.action,v.sensitive]),[['read',false],['input',true]]);
  assert.equal(JSON.stringify(history.read()).includes('blue'),false);
});

test('only a reload of the fixed local top-level sample requests the second document',()=>{
  const {refreshDocument}=compileFunction(code+'\nreturn exports;', ['exports'])({}) as {
    refreshDocument:(url:string,method:string,main:boolean)=>string;
  };
  const url='https://first.example/',reloaded='https://again.example/';
  for(const other of ['', 'about:blank', 'http://first.example/', 'https://first.example.org/',
    url+'?extra=1', url+'another',reloaded+'post']){
    assert.equal(refreshDocument(other,'GET',true),'');
  }
  for(const allowed of [url,reloaded]){
    assert.equal(refreshDocument(allowed,'POST',true),'');
    assert.equal(refreshDocument(allowed,'GET',false),'');
  }
  const document=refreshDocument(url,'GET',true);
  const source=document.match(/<script>([\s\S]+)<\/script>/)?.[1];
  assert.ok(source);
  for(const type of ['navigate','back_forward','reload']){
    const next:string[]=[];
    runInContext(source, createContext({
      performance:{getEntriesByType:(entry:string)=>{assert.equal(entry,'navigation');return [{type}];}},
      location:{replace:(value:string)=>next.push(value)},
    }));
    assert.deepEqual(next,type==='reload'?[reloaded]:[]);
  }
  const final=refreshDocument(reloaded,'GET',true);
  assert.match(final,/Reloaded/);
  assert.doesNotMatch(final,/<script>/);
});

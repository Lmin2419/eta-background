// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/ArtifactExport.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import ts from 'typescript';
import * as formats from '../../../entry/src/main/ets/core/pang/data/artifactExport49';

function adapter<T>(name:string,ports:Record<string,unknown>):T{
  const source=readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8');
  const js=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText;
  const output={};
  new Function('exports','require',js)(output,(key:string)=>{
    if(!(key in ports))throw Error('unknown port '+key);
    return ports[key];
  });
  return output as T;
}
interface Data {
  saveBinary(context:object,name:string,bytes:Uint8Array):Promise<boolean>;
  saveData(context:object,name:string,text:string):Promise<boolean>;
  chooseData(context:object,limit:number):Promise<string>;
}
interface Artifact {
  exportArtifact(ui:object,item:object,share:boolean,layer:string):Promise<boolean>;
}
function setup(){
  const log:string[]=[],out:number[]=[];
  const state={uris:['content://picked'],denied:false,max:2,failSync:false,shareFailed:false,grow:false,shortOutput:false};
  const input=new TextEncoder().encode('测试');
  const pick=async()=>{log.push('pick');if(state.denied)throw Error('denied');return state.uris;};
  const open=()=>{log.push('open');return {fd:9};};
  const close=()=>{log.push('close');};
  const write=(_:number,buffer:ArrayBuffer)=>{
    const count=Math.min(state.max,buffer.byteLength);
    out.push(...new Uint8Array(buffer,0,count));
    return count;
  };
  const sync=()=>{log.push('sync');if(state.failSync)throw Error('provider');};
  const core={fileIo:{OpenMode:{},openSync:open,open,closeSync:close,close,fsyncSync:sync,fsync:sync,
    writeSync:write,write,unlink:()=>log.push('unlink'),
    stat:async()=>({size:out.length-(state.shortOutput?1:0),isFile:()=>true}),
    statSync:()=>({size:input.byteLength+(state.grow&&log.includes('read')?1:0)}),
    readSync:(_:number,b:ArrayBuffer,opt:{offset:number})=>{
      log.push('read');const part=input.subarray(opt.offset,opt.offset+state.max);new Uint8Array(b).set(part);return part.length;
    }},picker:{DocumentViewPicker:class{save=pick;select=pick;}},fileUri:{getUriFromPath:(v:string)=>v}};
  const encode=(text:string)=>{
    const bytes=new TextEncoder().encode(text);
    return Uint8Array.from([99,...bytes,100]).subarray(1,1+bytes.length);
  };
  const ports={'@kit.CoreFileKit':core,'./Utf8':{utf8Bytes:encode},'../core/extensions':{},
    '@kit.AbilityKit':{wantConstant:{Flags:{FLAG_AUTH_READ_URI_PERMISSION:1}}},'@kit.ImageKit':{},
    '@kit.ArkTS':{util:{generateRandomUUID:()=>'local',TextDecoder:{create:()=>({decodeToString:(x:Uint8Array)=>new TextDecoder().decode(x)})}}}};
  const data=adapter<Data>('DataFiles',ports);
  const art=adapter<Artifact>('ExportArtifact49',{...ports,'../core/pang/data/artifactExport49':formats,'./DataFiles':data});
  const ui={getHostContext:()=>({cacheDir:'private',startAbilityForResult:async()=>{
    log.push('share');if(state.shareFailed)throw Error('share unavailable');
  }})};
  return {data,art,ui,state,out,log,input};
}
test('document picker is dormant until use, empty data never truncates a target and cancel is distinct from denial',async()=>{
  const {data,log,state,input}=setup();
  await assert.rejects(data.saveBinary({},'a',new Uint8Array()),/empty/);
  assert.deepEqual(log,[]);
  state.uris=[];
  assert.equal(await data.saveBinary({},'a',input),false);
  assert.equal(await data.chooseData({},20),'');
  state.denied=true;
  await assert.rejects(data.saveBinary({},'a',input),/denied/);
  await assert.rejects(data.chooseData({},20),/denied/);
  assert.deepEqual(log,['pick','pick','pick','pick']);
});
test('binary, text and share repeat short writes strictly inside their selected byte view',async()=>{
  for(const mode of ['text','binary','share']){
    const {data,art,ui,out,input,log}=setup();
    if(mode==='binary')await data.saveBinary({},'picture.png',Uint8Array.from([1,...input,2]).subarray(1,input.length+1));
    if(mode==='text')await data.saveData({},'doc.json','测试');
    if(mode==='share')await art.exportArtifact(ui,{complete:true,kind:'html',body:'测试'},true,'');
    assert.deepEqual(out,[...input]);
    assert.deepEqual(log,mode==='share'?['open','sync','close','share','unlink']:['pick','open','sync','close']);
  }
});
test('failed writes, refusal after the picker, failed sync and failed share all close the file',async()=>{
  for(const mode of ['zero','sync','share','bad-uri']){
    const {data,art,ui,input,log,state}=setup();
    if(mode==='zero')state.max=0;
    if(mode==='sync')state.failSync=true;
    if(mode==='share')state.shareFailed=true;
    if(mode==='bad-uri')state.uris=[''];
    if(mode==='share')await assert.rejects(art.exportArtifact(ui,{complete:true,kind:'csv',body:'x'},true,''),/unavailable/);
    else await assert.rejects(data.saveBinary({},'a',input));
    if(mode==='bad-uri')assert.deepEqual(log,['pick']);
    else assert.equal(log.filter(s=>s==='close').length,1);
    if(mode==='share')assert.equal(log.at(-1),'unlink');
  }
});
test('a short read resumes at the file offset, incomplete or growing documents are never decoded',async()=>{
  for(const mode of ['complete','zero','changing']){
    const {data,log,state}=setup();
    if(mode==='changing')state.grow=true;
    if(mode==='zero')state.max=0;
    if(mode==='complete')assert.equal(await data.chooseData({},100),'测试');
    else await assert.rejects(data.chooseData({},100));
    assert.equal(log.at(-1),'close');
  }
});

// EngineSmokeReportPreference.kt asks the system picker only on a user action.
import * as engine from '../../../entry/src/main/ets/core/diagnostic/engineSmokeReport';
interface Reports {
  readEngineReport(context:object):Promise<engine.EngineStep[]|null|undefined>;
  saveHealthFile(context:object,report:string):Promise<boolean>;
}
function healthSetup(){
  const log:string[]=[],out:number[]=[];
  const state={uris:['file://docs/report'],denied:false,input:new TextEncoder().encode('STEP 01-install\nPASS 01-install: ok'),
    interrupted:false,failSync:false,firstSize:0,changed:false};
  const select=async()=>{log.push('picker');if(state.denied)throw Error('permission');return state.uris;};
  const open=async(_:string,mode:number)=>{log.push('open');return {fd:mode};};
  const stat=async(fd:number)=>({size:fd===2?state.firstSize+out.length:state.input.length,isFile:()=>true,
    mtime:80,mtimeNs:state.changed&&log.includes('read')?2n:1n});
  const read=async(_:number,b:ArrayBuffer,opt:{offset:number})=>{
    log.push('read');
    const part=state.input.subarray(opt.offset,opt.offset+2);
    new Uint8Array(b).set(part);return part.length;
  };
  const write=async(_:number,b:ArrayBuffer,opt:{offset:number})=>{
    assert.equal(opt.offset,out.length);
    if(state.interrupted&&out.length>0)return 0;
    const count=Math.min(2,b.byteLength);
    out.push(...new Uint8Array(b,0,count));return count;
  };
  const ports={
    '@kit.CoreFileKit':{fileIo:{OpenMode:{READ_ONLY:1,WRITE_ONLY:2},open,read,write,stat,
      close:async()=>log.push('close'),truncate:async()=>{log.push('truncate');out.length=0;},
      fsync:async()=>{log.push('sync');if(state.failSync)throw Error('sync');}},
    picker:{DocumentSelectOptions:class{},DocumentSaveOptions:class{},DocumentViewPicker:class{select=select;save=select;}}},
    './Utf8':{utf8Bytes:(s:string)=>new TextEncoder().encode(s)},
    '../core/diagnostic/engineSmokeReport':engine,
    '@kit.ArkTS':{util:{TextDecoder:{create:()=>({decodeToString:(b:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(b)})}}}
  };
  return {reports:adapter<Reports>('HealthFiles',ports),log,state,out};
}
test('diagnostic file export asks on demand, cancellation and denial leave no draft, retry writes all bytes',async()=>{
  const {reports,log,state,out}=healthSetup();
  await assert.rejects(reports.saveHealthFile({},'  '));
  assert.deepEqual(log,[]);
  state.uris=[];
  assert.equal(await reports.saveHealthFile({},'{}'),false);
  state.denied=true;
  await assert.rejects(reports.saveHealthFile({},'{}'));
  assert.deepEqual(log,['picker','picker']);
  state.denied=false;state.uris=['file://docs/report'];
  const report=JSON.stringify({starts:[],reason:'模拟'});
  assert.equal(await reports.saveHealthFile({},report),true);
  assert.equal(new TextDecoder().decode(new Uint8Array(out)),report);
  assert.deepEqual(log.slice(-2),['sync','close']);
});
test('failed diagnostic save rolls back only an initially empty destination and always releases the file',async()=>{
  for(const fault of ['interrupted','sync','existing']){
    const {reports,log,state,out}=healthSetup();
    state.firstSize=fault==='existing'?7:0;
    state.interrupted=fault==='interrupted';state.failSync=fault==='sync';
    await assert.rejects(reports.saveHealthFile({},'{"starts":[]}'));
    assert.equal(out.length,0);
    assert.equal(log.includes('truncate'),fault!=='existing');
    assert.equal(log.at(-1),'close');
  }
});
test('engine report reads short chunks, detects an empty or replaced report and permits a new selection after denial',async()=>{
  const {reports,state,log}=healthSetup();
  state.uris=[];
  assert.equal(await reports.readEngineReport({}),null);
  state.denied=true;
  await assert.rejects(reports.readEngineReport({}));
  assert.deepEqual(log,['picker','picker']);
  state.denied=false;state.uris=['file://docs/report'];
  const original=state.input;state.input=new Uint8Array();
  assert.equal(await reports.readEngineReport({}),undefined);
  state.input=original;state.changed=true;
  assert.equal(await reports.readEngineReport({}),undefined);
  state.changed=false;
  assert.equal((await reports.readEngineReport({}))?.[0],engine.EngineStep.Passed);
  assert.equal(log.filter(e=>e==='close').length,3);
});

test('a picker returning an error code or multiple results cannot open or replace a document',async()=>{
  for(const uris of [['file://'],['-2004'],['  '],['file://docs/a','file://docs/b'],['file://docs/name\n']]){
    const {state,data,log,out,input}=setup();
    state.uris=uris;
    await assert.rejects(data.saveBinary({},'result.csv',input),/invalid/);
    await assert.rejects(data.chooseData({},64),/invalid/);
    assert.deepEqual(log,['pick','pick']);
    assert.deepEqual(out,[]);
  }
});

test('a short on-disk artifact is never reported saved or passed to a sharing app',async()=>{
  for(const share of [false,true]){
    const {art,ui,log,state}=setup();
    state.shortOutput=true;
    await assert.rejects(art.exportArtifact(ui,{complete:true,kind:'csv',body:'a,b'},share,''),/size/);
    assert.deepEqual(log,share?['open','sync','close','unlink']:['pick','open','sync','close']);
  }
});

// Exercise the production PDF Kit adapter with local device API substitutes.
import * as issues from '../../../entry/src/main/ets/core/pang/media/documentIssue';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import * as pages from '../../../entry/src/main/ets/core/pang/media/pdfPages';
import {checkedQuery} from '../../../entry/src/main/ets/core/pang/media/tableReader';

const source=transpileModule(readFileSync('entry/src/default/ets/platform/PdfService.ets','utf8'),{
  compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
}).outputText;

function fixture(){
  const log:string[]=[];
  const device={
    parse:0,count:1,bytes:3,encoded:'QUJD',width:720,height:540,
    parts:[] as {type:number;text:string}[],failPage:false,failText:false,failPack:false,failLoad:false
  };
  class PdfDocument {
    loadDocument(){log.push('open');if(device.failLoad)throw Error('denied');return device.parse;}
    getPageCount(){return device.count;}
    releaseDocument(){log.push('close');}
    getPage(index:number){
      log.push('page'+index);
      if(device.failPage)throw Error('page unavailable');
      return {
        getGraphicsObjects(){if(device.failText)throw Error('unreadable');return device.parts;},
        getWidth:()=>device.width,getHeight:()=>device.height,
        getCustomPagePixelMap(){return {release:async()=>{log.push('release pixels');}};},
        release(){log.push('release page');}
      };
    }
  }
  const pdfService={PdfDocument,PdfMatrix:class{},GraphicsObjectType:{OBJECT_TEXT:1},ParseResult:{PARSE_SUCCESS:0,PARSE_ERROR_PASSWORD:1}};
  const image={createImagePacker:()=>({
    packToData:async()=>{if(device.failPack)throw Error('encoder unavailable');return new ArrayBuffer(device.bytes);},
    release:async()=>{log.push('release packer');}
  })};
  const util={Base64Helper:class {async encodeToString(){return device.encoded;}}};
  const api={} as {openPdf:(path:string)=>pages.PdfSource};
  runInNewContext(source,{exports:api,require:(id:string)=>{
    if(id==='@kit.PDFKit')return {pdfService};
    if(id==='@kit.ImageKit')return {image};
    if(id==='@kit.ArkTS')return {util};
    if(id.endsWith('/documentIssue'))return issues;
    if(id.endsWith('/pdfPages'))return pages;
    throw Error(id);
  }});
  return {device,log,read:(offset=0,budget=24,imageLimit=0)=>pages.readPdf(api.openPdf('local.pdf'),{},offset,budget,imageLimit)};
}

test('PDF Kit streams long page fragments into the excerpt and only obtains the next fragment when needed',async()=>{
  const f=fixture();
  let tailReads=0;
  const large='x'.repeat(2*1024*1024+10);
  f.device.parts=[{type:2,text:'ignored'},{type:1,text:' '},{type:1,text:large},{type:1,get text(){tailReads++;return 'tail';}}];
  const first=await f.read(0,9);
  assert.equal(first.text,'P1\nxxxxxx');assert.equal(first.next,9);assert.equal(tailReads,0);
  const end=await f.read(large.length+4,16);
  assert.equal(end.text,'tail\n');assert.equal(end.next,undefined);assert.equal(tailReads,1);
  assert.deepEqual(f.log,['open','page0','release page','close','open','page0','release page','close']);
});

test('PDF Kit rejects empty documents, denied reads and corrupt pages, releasing every acquired handle',async()=>{
  for(const failure of [{count:0},{failLoad:true},{parse:1},{parse:2},{failPage:true},{failText:true},{width:0}]){
    const f=fixture();Object.assign(f.device,failure);
    await assert.rejects(async()=>f.read());
    assert.equal(f.log.at(-1),'close');
    assert.equal(f.log.filter(entry=>entry==='close').length,1);
    if(failure.failText||failure.width===0)assert.ok(f.log.includes('release page'));
  }
});

test('PDF Kit treats empty output as a failed preview and releases pixels and packer before the page',async()=>{
  for(const failure of [{bytes:0},{encoded:''},{failPack:true}]){
    const f=fixture();Object.assign(f.device,failure);
    await assert.rejects(f.read(0,24,-1));
    assert.deepEqual(f.log.slice(-4),['release packer','release pixels','release page','close']);
  }
  const f=fixture();assert.equal((await f.read(0,24,-1)).image,'data:image/jpeg;base64,QUJD');
});

test('the source byte limit is not a page index limit and Android page windows remain at most ten pages',()=>{
  assert.equal(checkedQuery({page:52428801}).page,52428801);
  assert.throws(()=>checkedQuery({page:1,through:11}));
  assert.throws(()=>checkedQuery({page:2147483648}));
  assert.deepEqual(pages.renderSize(900,601),[1440,961]);
});

test('a password-protected PDF reports a recoverable encryption error and closes the file',()=>{
  const f=fixture();f.device.parse=1;
  assert.throws(()=>f.read(),{reason:'encrypted',message:'请解锁后另存为无密码的副本'});
  assert.deepEqual(f.log,['open','close']);
});

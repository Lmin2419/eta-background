import {SampleImages} from '../../../scripts/pang-ci/native/overlay/SampleImages';
import {blackPng,whitePng} from '../../../entry/src/main/ets/core/pang/media/imagePreviewFixture';
import test from 'node:test';
import assert from 'node:assert/strict';
import {ImageStudio,ImagePort,ImageWire,IMAGE_PRESETS,preset,imageRequest,IMAGE_CREDENTIAL_ERROR} from '../../../entry/src/main/ets/core/pang/media/imageGen';
import {CAT_PROMPT,imageModels,STANDALONE,effectiveSize,formatImageBytes,imageRoot,imageLink} from '../../../entry/src/main/ets/core/pang/media/imageOptions';
import {ModelProfile,ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {RunControl} from '../../../entry/src/main/ets/core/types';

function fixture(){
  const docs={raw:'',fail:false,async read(){return this.raw;},async write(s:string){if(this.fail)throw Error('disk');this.raw=s;}};
  const byId=new Set<string>(),keys=new Map<string,string>(),calls:ImageWire[]=[];
  let seq=0;const uuid=()=>String(++seq);
  const secrets={async put(id:string,value:string){assert.ok(Buffer.byteLength(value)<=1024);keys.set(id,value);},
    async get(id:string){return keys.get(id)||'';},async remove(id:string){keys.delete(id);}};
  const profiles=new ProfileRepository({...docs},secrets,uuid);
  const port:ImagePort={async request(wire){calls.push(wire);return JSON.stringify({data:[{b64_json:'QUJD'}]});},
    async save(id){byId.add(id);return {width:12,height:14};},async size(){return 1536;},
    async download(){throw Error('unexpected download');},uri:id=>'file://private/'+id+'.png',
    async export(id){return byId.has(id);},async remove(id){byId.delete(id);},
    async reference(){return '';},cancel(){}};
  return {open:()=>new ImageStudio(docs,secrets,port,uuid,profiles),docs,port,byId,keys,profiles,calls};
}
const provider:ModelProfile={id:'example',name:'Example',model:'gpt-image-1.5',screenshots:false,allowInsecureHttp:false,
  protocol:'chat_completions',baseUrl:'https://art.example/v1',secretRef:'model-fixture',extraHeaders:{'X-Request-Group':'fixture'}};
const req={ratio:'auto',resolution:'4K',count:1,reference:'',prompt:'a clock'};

test('Android preset catalog, fixed resolutions, Vertex Express, scoped Vertex, region and watermark options affect the actual wire',()=>{
  assert.deepEqual(IMAGE_PRESETS.map(p=>imageModels[p.backend].length),[6,5,1,5,2,4]);
  const lite={...preset(0),model:'gemini-2.5-flash-image'};
  assert.deepEqual(imageRequest(lite,'key',req).body.response_format,{type:'image'});
  const vertex={...lite,geminiVertex:true,baseUrl:''};
  const express=imageRequest(vertex,'key',req);
  assert.equal(express.url,'https://aiplatform.googleapis.com/v1beta1/publishers/google/models/gemini-2.5-flash-image:generateContent');
  assert.equal(express.headers['x-goog-api-key'],'key');
  assert.deepEqual(express.body.generationConfig,{responseModalities:['IMAGE','TEXT']});
  const wire=imageRequest({...vertex,model:'gemini-3.1-flash-image',vertexProject:'sample',vertexLocation:'asia-east1'},'key',{...req,ratio:'3:4'},'data:image/png;base64,QUJD');
  assert.equal(wire.url,'https://asia-east1-aiplatform.googleapis.com/v1beta1/projects/sample/locations/asia-east1/publishers/google/models/gemini-3.1-flash-image:generateContent');
  assert.deepEqual(wire.body.generationConfig,{responseModalities:['IMAGE','TEXT'],imageConfig:{imageSize:'4K',aspectRatio:'3:4'}});
  assert.throws(()=>imageRequest({...vertex,model:'../untrusted'},'key',req));
  assert.equal(imageRequest({...preset(3),watermark:true},'key',req).body.watermark,true);
  assert.equal(effectiveSize({...preset(3),model:'doubao-seedream-5-0-pro'},'4K'),'2K');
  assert.equal(effectiveSize({...preset(3),model:'doubao-seedream-4-5'},'1K'),'2K');
  assert.equal(effectiveSize({...preset(5),model:'Kwai-Kolors/Kolors'},'2K'),'1K');
  const qwen=imageRequest({...preset(4),baseUrl:'',singapore:true,watermark:true,promptExtend:false},'key',req);
  assert.equal(qwen.url,'https://dashscope-intl.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation');
  assert.deepEqual(qwen.body.parameters,{n:1,size:'2048*2048',prompt_extend:false,watermark:true});
  assert.equal(imageRoot({...preset(4),baseUrl:'https://workspace.example/compatible-mode/v1'}),'https://workspace.example');
  assert.equal(imageRoot({...preset(5),baseUrl:'https://api.siliconflow.com'}),'https://api.siliconflow.com/v1');
});

test('Linked service uses endpoint, headers and key as one identity; no provider secret is copied, and a standalone key disables inheritance',async()=>{
  const f=fixture();f.profiles.document.profiles=[provider];f.keys.set(provider.secretRef!,'model-key');
  const studio=f.open();await studio.load();
  const draft={...preset(1),baseUrl:'https://standalone.example/v1',enabled:true,linkedProviderId:provider.id};
  await studio.save(draft);
  assert.equal(f.keys.size,1);
  assert.doesNotMatch(f.docs.raw,/model-key|X-Request-Group/);
  const fresh=f.open();await fresh.load();
  const tools=fresh.tools('owner',()=> 'turn',async(_,info)=>{assert.equal(info.service,provider.baseUrl);return true;},()=>true,async()=> '');
  assert.equal(tools.definitions.length,1);
  assert.equal((await tools.device.execute('generate_image',{prompt:'linked'},new RunControl())).ok,true);
  assert.equal(f.calls[0].url,provider.baseUrl+'/images/generations');
  assert.equal(f.calls[0].headers.Authorization,'Bearer model-key');
  assert.equal(f.calls[0].headers['X-Request-Group'],'fixture');
  await fresh.save({...draft,key:'standalone-secret'});
  await fresh.generate({prompt:'own key'});
  assert.equal(f.calls[1].url,draft.baseUrl+'/images/generations');
  assert.equal(f.calls[1].headers.Authorization,'Bearer standalone-secret');
  assert.equal(f.calls[1].headers['X-Request-Group'],undefined);
  assert.equal(imageLink('openai_compatible',{...provider,isEnabled:false}),undefined);
  assert.equal(imageLink('gemini',provider),undefined);
  assert.equal(imageLink('openai_compatible',{...provider,baseUrl:'http://art.example'}),undefined);
});

test('removed or changed providers cannot silently redirect accepted generation or inherit unrelated authentication',async()=>{
  const f=fixture();f.profiles.document.profiles=[provider];f.keys.set(provider.secretRef!,'key');
  const studio=f.open();await studio.load();await studio.save({...preset(1),enabled:true,linkedProviderId:provider.id});
  const tools=studio.tools('owner',()=> 'turn',async()=>{f.profiles.document.profiles=[{...provider,baseUrl:'https://different.example'}];return true;},()=>true,async()=> '');
  assert.equal((await tools.device.execute('generate_image',{prompt:'linked'},new RunControl())).ok,false);
  f.profiles.key=async()=>{f.profiles.document.profiles=[];return 'key';};
  await assert.rejects(studio.generate({prompt:'race'}));
  assert.equal(f.calls.length,0);
  assert.equal(studio.tools('owner',()=> 'turn',async()=>true,()=>true,async()=> '').definitions.length,0);
});

test('draft connection trial is square and cancellable, records real disk size, and never replaces the stored active provider',async()=>{
  const f=fixture(),studio=f.open();await studio.load();await studio.save({...preset(0),key:'gemini',enabled:true});
  const own={...preset(1),key:'trial-only',resolution:'2K',linkedProviderId:STANDALONE};
  const record=await studio.test(own,'localized test label');
  assert.equal(f.calls[0].body.prompt,CAT_PROMPT);assert.equal(f.calls[0].body.size,'1024x1024');assert.equal(f.calls[0].body.quality,'high');
  assert.equal(record.prompt,'localized test label');assert.equal(record.bytes,1536);
  assert.equal(formatImageBytes(record.bytes!),'1.5 KB');
  assert.equal(formatImageBytes(123),'123 B');assert.equal(formatImageBytes(2*1024*1024),'2.0 MB');
  const cold=f.open();await cold.load();assert.equal(cold.snapshot().settings.backend,'gemini');
  assert.equal(cold.snapshot().gallery.length,1);assert.doesNotMatch(f.docs.raw,/trial-only/);
  const control=new RunControl();f.port.save=async id=>{f.byId.add(id);control.stop();return {width:12,height:14};};
  await assert.rejects(cold.test(own,'cancelled',control));
  assert.equal(f.byId.size,1);assert.equal(cold.snapshot().gallery.length,1);assert.equal(cold.snapshot().busy,false);
});

test('per-channel drafts persist atomically, split large credentials without truncation, and report lost parts without overwriting the old record',async()=>{
  const f=fixture(),studio=f.open();await studio.load();
  const key='a'.repeat(1023)+'⭐'+'b'.repeat(1100);
  await studio.saveAll('gemini',[{...preset(0),key,enabled:true},{...preset(4),key:'other',watermark:true}]);
  const cold=f.open();await cold.load();
  assert.equal(await cold.savedKey('gemini'),key);assert.equal(cold.draft('qwen').watermark,true);
  const before=f.docs.raw;f.docs.fail=true;
  await assert.rejects(cold.saveAll('qwen',[{...preset(0),key:'changed'},{...preset(4),key:'new'}]));
  assert.equal(f.docs.raw,before);assert.equal(await cold.savedKey('qwen'),'other');assert.equal(f.keys.size,4);
  f.docs.fail=false;
  const slot=JSON.parse(before).slots[0];f.keys.delete(slot.ref+'-1');
  await assert.rejects(cold.savedKey('gemini'),new RegExp(IMAGE_CREDENTIAL_ERROR));
  await assert.rejects(cold.save(cold.snapshot().settings),new RegExp(IMAGE_CREDENTIAL_ERROR));
  assert.equal(f.docs.raw,before);
  await cold.save({...cold.snapshot().settings,key:'recovered'});
  assert.equal(await cold.savedKey('gemini'),'recovered');assert.equal(f.keys.size,2);
});

test('device-only trial service exercises image errors, normal saves, restart and removal through ImageStudio',async()=>{
  const f=fixture(),service=new SampleImages(),studio=f.open(),label='连通性测试 · 戴蓝色围巾的橘猫';
  const draft={...preset(0),model:'gemini-nano-banana-2.1',key:'galleryexample'};
  await studio.load();
  const inputs:string[]=[];
  f.port.request=async wire=>service.reply(wire.url,wire.headers,wire.body);
  f.port.save=async(id,data)=>{
    inputs.push(data);
    // The system codec rejects a PNG without its header and pixels.
    if(![blackPng,whitePng].includes(data))throw Error('truncated image');
    f.byId.add(id);
    return {width:1,height:1};
  };
  await assert.rejects(studio.test(draft,label));
  assert.deepEqual(inputs,[]);
  await assert.rejects(studio.test(draft,label));
  assert.deepEqual(inputs,['iVBORw0KGgo=']);
  assert.deepEqual(studio.snapshot().gallery,[]);
  assert.equal(f.byId.size,0);
  assert.equal(f.docs.raw,'');
  const black=await studio.test(draft,label),white=await studio.test(draft,label);
  assert.deepEqual(inputs.slice(1),[blackPng,whitePng]);
  assert.equal(f.byId.size,2);
  assert.equal(f.keys.size,0);
  assert.equal(f.docs.raw.includes('galleryexample'),false);
  const beforeCancel=f.docs.raw,control=new RunControl();
  let notify=()=>{},cancelled=0;
  const started=new Promise<void>(resolve=>{notify=resolve;});
  f.port.request=async wire=>{
    const reply=service.reply(wire.url,wire.headers,wire.body);
    notify();return reply;
  };
  assert.equal(service.cancelledTrial,false);
  f.port.cancel=()=>{cancelled++;service.cancel();};
  const running=studio.test(draft,label,control);
  await started;control.stop();
  await assert.rejects(running);
  assert.equal(cancelled,1);assert.equal(studio.snapshot().busy,false);
  assert.equal(service.cancelledTrial,true);
  assert.equal(f.docs.raw,beforeCancel);assert.equal(f.byId.size,2);
  assert.deepEqual(inputs.slice(1),[blackPng,whitePng]);
  const next=f.open();await next.load();
  assert.deepEqual(next.snapshot().gallery.map(g=>g.id),[white.id,black.id]);
  assert.ok(next.snapshot().gallery.every(g=>g.prompt===label&&g.width===1&&g.height===1));
  await next.remove([white.id,black.id]);
  const last=f.open();await last.load();
  assert.deepEqual(last.snapshot().gallery,[]);
  assert.equal(f.byId.size,0);
});

test('ImageGenSettingsStore keeps cleared fields empty but resolves the Android model and endpoint before consent and requests',async()=>{
  for(const [i,defaults] of IMAGE_PRESETS.entries()){
    const f=fixture(),studio=f.open();await studio.load();
    await studio.save({...preset(i),baseUrl:'',model:'   ',enabled:true,key:'example',linkedProviderId:STANDALONE});
    const next=f.open();await next.load();
    const d=next.snapshot().settings;
    assert.equal(d.backend,defaults.backend);
    assert.equal(d.model,'');assert.equal(d.baseUrl,'');
    assert.deepEqual(next.testTarget(d),{service:defaults.baseUrl,model:defaults.model});
    const approvals:Record<string,unknown>[]=[];
    const tools=next.tools('owner',()=> 'turn',async(_label,args)=>{approvals.push(args);return false;},()=>true,async()=> '');
    assert.equal((await tools.device.execute('generate_image',{prompt:'flower'},new RunControl())).ok,false);
    assert.equal(approvals.length,1);assert.equal(approvals[0].service,defaults.baseUrl);
    assert.equal(approvals[0].model,defaults.model);
    assert.equal(f.calls.length,0);
    const received=await next.generate({prompt:'flower'});
    assert.equal(received[0].model,defaults.model);
    assert.ok(f.calls[0].url.startsWith(defaults.baseUrl+'/'),f.calls[0].url);
    assert.ok((f.calls[0].url+JSON.stringify(f.calls[0].body)).includes(defaults.model));
  }
});

test('Clearing the endpoint cannot move a previously saved image key to the default host',async()=>{
  const f=fixture(),studio=f.open();await studio.load();
  await studio.save({...preset(1),enabled:true,baseUrl:'https://images.example/v1',key:'fixture'});
  const cleared={...studio.snapshot().settings,baseUrl:'',model:''};
  await assert.rejects(studio.save(cleared),/密钥/);
  await assert.rejects(studio.test(cleared,'default'));
  assert.deepEqual(f.calls,[]);
  const next=f.open();await next.load();
  assert.equal(next.snapshot().settings.baseUrl,'https://images.example/v1');
  assert.equal(await next.savedKey('openai_compatible'),'fixture');
});

test('Invalid gallery records cannot publish a partial channel or key reference before a fresh read',async()=>{
  const f=fixture(),source=f.open();await source.load();
  await source.save({...preset(1),enabled:true,key:'gallery-fixture',linkedProviderId:STANDALONE});
  const saved=f.docs.raw,doc=JSON.parse(saved);
  for(const bad of [
    {...doc,gallery:[{id:'bad'}]},
    {...doc,removing:'not a list'},
    {...doc,removing:['unknown']},
    {...doc,removing:['outside','outside']},
    {...doc,slots:[...doc.slots,...doc.slots]},
    {...doc,active:'missing'}
  ]){
    const opened=f.open(),broken=JSON.stringify(bad);f.docs.raw=broken;
    await opened.load();
    assert.equal(opened.snapshot().loaded,false);
    assert.ok(opened.snapshot().error);
    assert.equal(opened.draft('openai_compatible').hasKey,false);
    assert.equal(opened.snapshot().settings.enabled,false);
    assert.equal(opened.tools('owner',()=> 'turn',async()=>true,()=>true,async()=> '').definitions.length,0);
    await assert.rejects(opened.save({...preset(0),key:'replacement'}));
    assert.equal(f.docs.raw,broken);
    assert.equal(f.keys.size,1);
    f.docs.raw=saved;
    await opened.load();
    assert.equal(opened.snapshot().loaded,true);
    assert.equal(opened.snapshot().error,'');
    assert.equal(await opened.savedKey('openai_compatible'),'gallery-fixture');
  }
});

test('Concurrent attempts to reopen the image settings after a denied read share one retry and restore the saved channel',async()=>{
  const f=fixture(),source=f.open();await source.load();
  await source.save({...preset(4),model:'hand-picked',enabled:false});
  let reads=0;
  f.docs.read=async()=>{if(++reads===1)throw Error('denied');return f.docs.raw;};
  const opened=f.open();await opened.load();
  assert.equal(opened.snapshot().loaded,false);assert.ok(opened.snapshot().error);
  await Promise.all([opened.load(),opened.load()]);
  assert.equal(reads,2);assert.equal(opened.snapshot().loaded,true);
  assert.equal(opened.snapshot().error,'');assert.equal(opened.snapshot().settings.model,'hand-picked');
});

// ImageGenClientsTest.geminiNanoBanana3IsDefaultPresetSupports8KAndOtherModelsClampToNearestBound @ 263f2bc56.
test('Nano Banana 3 exposes 8K in the actual tool, Interactions and Vertex. Model switches persist only a supported size',async()=>{
  const f=fixture(),studio=f.open();await studio.load();
  const initial=studio.snapshot().settings;
  assert.equal(initial.model,'gemini-nano-banana-3');
  assert.equal(imageModels.gemini[0].id,initial.model);
  assert.equal(imageModels.gemini[1].id,'gemini-nano-banana-2.1');
  const request={...req,resolution:'8K'};
  const images=Array.from({length:14},()=> 'data:image/png;base64,QUJD');
  const edit=imageRequest(initial,'key',request,images);
  assert.deepEqual(edit.body.response_format,{type:'image',image_size:'8K'});
  assert.equal((edit.body.input as object[]).length,15);
  assert.throws(()=>imageRequest(initial,'key',request,[...images,images[0]]));
  const vertex=imageRequest({...initial,geminiVertex:true,baseUrl:''},'key',request);
  assert.deepEqual(vertex.body.generationConfig,{responseModalities:['IMAGE','TEXT'],imageConfig:{imageSize:'8K'}});
  assert.equal(effectiveSize({...initial,model:'models/GEMINI-NANO-BANANA-3'},'8K'),'8K');
  for(const [model,allowed] of [
    [initial.model,['1K','2K','4K','8K']],
    ['gemini-nano-banana-2.1',['1K','2K','4K']],
    [initial.model+'-unverified',['1K','2K','4K']],
    ['gemini-2.5-flash-image',['1K']]
  ] as const){
    await studio.save({...initial,enabled:true,key:'fixture',model,resolution:'8K'});
    const cold=f.open();await cold.load();
    assert.equal(cold.snapshot().settings.resolution,allowed.at(-1));
    const tools=cold.tools('owner',()=> 'turn',async()=>true,()=>true,async()=> '');
    const schema=JSON.parse(JSON.stringify(tools.definitions[0])).function.parameters.properties;
    assert.deepEqual(schema.resolution.enum,allowed);
    if(model===initial.model){
      assert.equal(schema.reference_images.maxItems,14);
      assert.equal((await tools.device.execute('generate_image',{prompt:'test',resolution:'8k'},new RunControl())).ok,true);
      assert.deepEqual(f.calls.at(-1)?.body.response_format,{type:'image',image_size:'8K'});
    }
  }
});

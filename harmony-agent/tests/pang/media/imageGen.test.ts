import test from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'node:http';
import {AddressInfo} from 'node:net';
import {ImageStudio, ImagePort, IMAGE_PRESETS, preset, imageRequest, imageResults, validImageDownload, referenceLimit} from '../../../entry/src/main/ets/core/pang/media/imageGen';
import {FoundationController} from '../../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../../entry/src/main/ets/core/drafts';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import {RunControl} from '../../../entry/src/main/ets/core/types';

const png='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
const memory=()=>({raw:'',fail:false,async read(){return this.raw;},async write(text:string){if(this.fail)throw Error('disk');this.raw=text;}});
function fixture(){
 const docs=memory(),byId=new Map<string,string>(),keys=new Map<string,string>();
 let seq=0;const uuid=()=>String(++seq);
 const secrets={async put(id:string,value:string){keys.set(id,value);},async get(id:string){return keys.get(id)||'';},async remove(id:string){keys.delete(id);}};
 const port:ImagePort={async request(){return JSON.stringify({data:[{b64_json:png}]});},
  async save(id,data){assert.equal(data,png);byId.set(id,data);return {width:1,height:1};},
  async download(){throw Error('unexpected download');},uri:id=>'file://private/'+id+'.png',
  async export(id){return byId.has(id);},async remove(id){byId.delete(id);},
  async reference(id){return 'data:image/png;base64,'+byId.get(id);},cancel(){}};
 return {open:()=>new ImageStudio(docs,secrets,port,uuid),docs,port,byId,keys,secrets,uuid};
}
const openai={...preset(1),baseUrl:'https://art.example/v1',key:'image-secret',enabled:true};
test('six Android backend wire formats and bounded media decoding',()=>{
 const req={prompt:'test',ratio:'1:1',resolution:'2K',count:1,reference:''};
 const wires=IMAGE_PRESETS.map((p,i)=>imageRequest(preset(i),'k',req));
 assert.equal(wires[0].url,'https://generativelanguage.googleapis.com/v1beta/interactions');
 assert.equal(wires[0].headers.Authorization,undefined);assert.equal(wires[0].headers['x-goog-api-key'],'k');
 assert.equal(wires[1].body.size,'1024x1024');assert.equal(wires[1].body.quality,'high');
 assert.match(wires[2].url,/images\/generations$/);assert.equal(wires[2].body.aspect_ratio,'1:1');
 assert.equal(wires[3].body.size,'2048x2048');assert.match(wires[4].url,/multimodal-generation\/generation$/);
 assert.equal(wires[5].body.image_size,'1328x1328');
 assert.deepEqual(imageResults(JSON.stringify({outputs:[{type:'image',data:png}]})),[png]);
 assert.deepEqual(imageResults(JSON.stringify({output:{choices:[{message:{content:[{image:'https://image.example/a'}]}}]}})),['https://image.example/a']);
 for(const invalid of ['{}','{"data":[]}','{"error":"fixture"}','{"images":[{"url":"http://localhost/"}]}'])assert.throws(()=>imageResults(invalid));
 for(const bad of ['http://image.example/a','https://127.0.0.1/a','https://user:key@image.example/a','https://intranet.local/abc'])assert.equal(validImageDownload(bad),false);
 assert.equal(validImageDownload('https://asset.example/abc?sig=fixture'),true);
});
test('ASSET key stays bound to the configured target, overrides and storage failures never leak it or orphan staged files',async()=>{
 const f=fixture(),studio=f.open();await studio.load();const tools=()=>studio.tools('c',()=> 'turn',async()=>true,()=>true,async()=> '');
 assert.equal(tools().definitions.length,0);await studio.save(openai);
 assert.doesNotMatch(f.docs.raw,/image-secret/);assert.doesNotMatch(JSON.stringify(studio.snapshot()),/image-secret/);
 await assert.rejects(studio.save({...studio.snapshot().settings,baseUrl:'https://other.example/v1'}),/密钥/);
 await assert.rejects(studio.save({...openai,baseUrl:'http://unsafe.example/'}),/HTTPS/);
 const current=tools();await studio.save({...openai,model:'changed',key:''});
 assert.equal((await current.device.execute('generate_image',{prompt:'not allowed'},new RunControl())).ok,false);
 assert.equal((await studio.tools('c',()=> 'turn',async()=>false,()=>true,async()=> '').device.execute('generate_image',{prompt:'denied'},new RunControl())).ok,false);
 f.docs.fail=true;await assert.rejects(studio.generate({prompt:'rollback'}));assert.equal(f.byId.size,0);
 await assert.rejects(studio.save({...openai,key:'new'}));assert.deepEqual([...f.keys.values()],['image-secret']);
 f.docs.fail=false;await studio.save({...studio.snapshot().settings,enabled:false},true);assert.equal(f.keys.size,0);assert.equal(tools().definitions.length,0);
});
test('reference images stay scoped to the current chat and refused remote URLs never reach a downloader',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 await studio.generate({prompt:'initial'},'c','first');
 let calls=0;
 f.port.request=async req=>{calls++;assert.equal(req.edit,'data:image/png;base64,'+png);assert.match(req.url,/images\/edits$/);return JSON.stringify({data:[{b64_json:png}]});};
 const args={prompt:'change',reference_images:['latest_generated_image']};
 await assert.rejects(studio.generate(args,'other','second'));assert.equal(calls,0);
 await studio.generate(args,'c','second');assert.equal(calls,1);
 await assert.rejects(studio.generate({...args,reference_images:['https://external.example/']}));assert.equal(calls,1);
 f.port.request=async()=>JSON.stringify({data:[{url:'https://127.0.0.1/a'}]});
 await assert.rejects(studio.generate({prompt:'no private requests'}));assert.equal(studio.snapshot().gallery.length,2);
});
test('real home controller to generate_image over a loopback HTTP service, durable chat link and gallery reopen, export and delete',async t=>{
 let hits=0,requestBody='',auth='',endpoint='';
 const server=createServer(async(req,res)=>{
   hits++;auth=req.headers.authorization||'';endpoint=req.url||'';
   for await(const chunk of req)requestBody+=chunk;
   res.setHeader('Content-Type','application/json');res.end(JSON.stringify({data:[{b64_json:png}]}));
 });
 await new Promise<void>(ok=>server.listen(0,'127.0.0.1',ok));t.after(()=>server.close());
 const port=(server.address() as AddressInfo).port;
 const f=fixture(),studio=f.open(),history=memory(),models=memory();
 f.port.request=async w=>{
  assert.equal(w.url,'https://art.example/v1/images/generations');
  const reply=await fetch('http://127.0.0.1:'+port+new URL(w.url).pathname,{method:'POST',headers:w.headers,body:JSON.stringify(w.body),redirect:'error'});
  return reply.text();
 };
 const profiles=new ProfileRepository(models,f.secrets,f.uuid);
 await profiles.save({id:'',name:'model',model:'chat',models:['chat'],baseUrl:'https://chat.example/v1',streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
 let prompts=0;const bodies:string[]=[];
 const chats=new ConversationRepository(history,f.uuid,Date.now,()=>{},2),drafts=new DraftRepository(memory());
 const c:FoundationController=new FoundationController({chats,profiles,drafts,images:studio,uuid:f.uuid,
  load:async()=>{await profiles.load();await chats.load();await drafts.load();},
  chatTools:id=>studio.tools(id,()=>chats.get(id)?.turns.at(-1)?.id||'',async()=>{prompts++;return true;},()=>c.canConfirmTool(id),async()=>''),
  transport:()=>({cancel(){},async post(_target,_headers,body){
    bodies.push(body);const first=bodies.length===1;
    return JSON.stringify({choices:[{message:first?{role:'assistant',content:null,tool_calls:[{id:'paint',type:'function',function:{name:'generate_image',arguments:'{"prompt":"a tiny planet"}'}}]}:{role:'assistant',content:'Done'},finish_reason:first?'tool_calls':'stop'}]});
  }})});
 await c.initialize();assert.equal(c.openLinePage('ImageGenSettings'),true);await studio.save(openai);c.back();
 c.draft('Draw a tiny planet');await c.send();await c.runtime.idle();await c.flush();
 assert.equal(hits,1);assert.equal(prompts,1);assert.equal(auth,'Bearer image-secret');assert.equal(endpoint,'/v1/images/generations');
 assert.equal(JSON.parse(requestBody).prompt,'a tiny planet');
 assert.equal(JSON.parse(bodies[0]).tools[0].function.name,'generate_image');
 assert.doesNotMatch(bodies.join(' '),/image-secret|iVBORw|file:\/\//);assert.doesNotMatch(history.raw,/image-secret|iVBORw/);
 const reopened=f.open();await reopened.load();assert.equal(reopened.snapshot().settings.hasKey,true);
 const restoredChats=new ConversationRepository(history,f.uuid);await restoredChats.load();
 const cards=chatToolSteps(restoredChats.get(chats.selectedId));
 assert.deepEqual(c.snapshot().chat.messages.flatMap(m=>m.kind==='user'?m.generated||[]:[]),['Success']);
 assert.deepEqual(Array.from(cards.values()).flat().map(card=>[card.toolName,card.status]),[['generate_image','Success']]);
 const item=reopened.snapshot().gallery[0];assert.equal(item.owner,chats.selectedId);
 assert.equal(item.turn,chats.get(chats.selectedId)?.turns[0].id);assert.equal(chats.get(chats.selectedId)?.turns[0].reply,'Done');
 assert.equal(c.openLinePage('ImageGenGallery'),true);assert.equal(await reopened.export(item.id),true);
 await reopened.remove([item.id]);assert.equal(f.byId.size,0);
 const after=f.open();await after.load();assert.deepEqual(after.snapshot().gallery,[]);
});

test('GeneratedImageStore remains browsable beyond 200 files and reopens older records beyond the 500-row Android index',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 f.port.request=async()=>JSON.stringify({data:Array.from({length:4},()=>({b64_json:png}))});
 let first='';
 for(let i=0;i<126;i++){
  const made=await studio.generate({prompt:'tile '+i,count:4},'owner','turn'+i);
  assert.equal(made.length,4);
  if(i===0)first=made[0].id;
 }
 const long='绘'.repeat(4001);
 f.port.request=async wire=>{
  assert.equal(wire.body.prompt,long);
  return JSON.stringify({data:[{b64_json:png}]});
 };
 const [latest]=await studio.generate({prompt:long},'owner','last');
 assert.equal(latest.prompt,long.slice(0,1200));
 await assert.rejects(studio.generate({prompt:'count',count:5}));
 assert.equal(JSON.parse(f.docs.raw).gallery.length,500);
 assert.doesNotMatch(f.docs.raw,/file:\/\/|image-secret/);
 const cold=f.open();await cold.load();
 const rows=cold.snapshot().gallery;
 assert.equal(rows.length,505);assert.equal(rows[0].id,latest.id);assert.equal(rows.at(-1)?.id,first);
 assert.equal(await cold.export(first),true);
 await cold.remove([first,latest.id]);
 const reopened=f.open();await reopened.load();
 assert.equal(reopened.snapshot().gallery.length,503);
 assert.equal(f.byId.has(first),false);assert.equal(f.byId.has(latest.id),false);
 assert.equal(f.byId.size,503);
});

test('reference limits and multi-image requests match the Android capability for each image provider',()=>{
 const request={prompt:'two local images',ratio:'auto',resolution:'1K',count:1,reference:''};
 const refs=['data:image/png;base64,'+png,'data:image/jpeg;base64,QUJD'];
 assert.deepEqual(IMAGE_PRESETS.map((_,n)=>referenceLimit(preset(n))),[14,8,5,10,3,0]);
 assert.equal(referenceLimit({...preset(0),model:'gemini-2.5-flash-image'}),3);
 assert.equal(referenceLimit({...preset(0),model:'gemini-3.1-flash-lite'}),1);
 assert.equal(referenceLimit({...preset(3),model:'seedream-4-5'}),14);
 assert.equal(referenceLimit({...preset(5),model:'Qwen-Image-Edit'}),1);
 assert.deepEqual(imageRequest(preset(0),'k',request,refs).body.input,[
  {type:'text',text:request.prompt},{type:'image',mime_type:'image/png',data:png},{type:'image',mime_type:'image/jpeg',data:'QUJD'}]);
 assert.deepEqual(imageRequest(preset(1),'k',request,refs).edits,refs);
 assert.deepEqual(imageRequest(preset(2),'k',request,refs).body.images,refs.map(url=>({url,type:'image_url'})));
 assert.deepEqual(imageRequest(preset(3),'k',request,refs).body.image,refs);
 assert.deepEqual(imageRequest(preset(4),'k',request,refs).body.input,{messages:[{role:'user',content:[
  {image:refs[0]},{image:refs[1]},{text:request.prompt}]}]});
 assert.throws(()=>imageRequest(preset(5),'k',request,refs));
 assert.throws(()=>imageRequest(preset(4),'k',request,refs.concat(refs)));
 assert.deepEqual(imageResults(JSON.stringify({steps:[...Array.from({length:35},()=>({thought:true})),{output_image:{b64_json:png}}]})),[png]);
});

test('multi-reference edits only read private aliases from the current chat, including after reopening',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [mine]=await studio.generate({prompt:'mine'},'a','first');
 const [other]=await studio.generate({prompt:'other'},'b','first');
 const reopened=f.open();await reopened.load();
 let hits=0,reads=0;
 const user=async()=>{reads++;return 'data:image/png;base64,'+png;};
 f.port.request=async wire=>{
  hits++;assert.deepEqual(wire.edits,['data:image/png;base64,'+png,'data:image/png;base64,'+png]);
  return JSON.stringify({data:[{b64_json:png}]});
 };
 for(const ref of [other.id,'file:///private/image.png','https://example.org/a.png','unknown']){
  await assert.rejects(reopened.generate({prompt:'edit',reference_images:['latest_user_image',ref]},'a','second',user));
 }
 assert.equal(hits,0);assert.equal(reads,0);
 await reopened.generate({prompt:'edit',reference_images:['latest_user_image',mine.id]},'a','second',user);
 assert.equal(hits,1);assert.equal(reads,1);
 await assert.rejects(reopened.generate({prompt:'edit',reference_images:Array(9).fill(mine.id)},'a','third'));
 assert.equal(hits,1);
});

import { readFileSync } from 'node:fs';
import { STUDIO_FAILURES } from '../../../entry/src/main/ets/core/pang/media/imageGen';

test('every image settings and gallery failure has a label in all locales, not a raw exception in the view',()=>{
  const base=new URL('../../../entry/src/main/',import.meta.url);
  const ui=readFileSync(new URL('ets/ui/pang/media/ImageGenPages.ets',base),'utf8');
  assert.doesNotMatch(ui,/this\.error=\(e as Error\)\.message|Text\(this\.error\|\|this\.data\.error/);
  for(const locale of ['base','zh_Hant','en_US']){
    const rows=JSON.parse(readFileSync(new URL('resources/'+locale+'/element/pang_studio_errors.json',base),'utf8')).string;
    assert.equal(rows.length,Object.keys(STUDIO_FAILURES).length);
    for(const [kind,source] of Object.entries(STUDIO_FAILURES)){
      const key='pang_studio_'+kind.toLowerCase();
      assert.ok(ui.includes("case STUDIO_FAILURES."+kind+":return $r('app.string."+key+"');"));
      const value=rows.find((row:{name:string})=>row.name===key)?.value;
      assert.ok(value?.trim());
      if(locale==='base')assert.equal(value,source);
      if(locale==='en_US')assert.doesNotMatch(value,/[\u3400-\u9fff]/);
    }
  }
});

test('storage cleanup holds generation lock and preserves presets and originals if index commit fails',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [item]=await studio.generate({prompt:'kept'},'owner','initial');
 const remove=async()=>{
   await assert.rejects(studio.generate({prompt:'other'},'owner','blocked'));
   return async()=>{await f.port.remove(item.id);};
 };
 f.docs.fail=true;await assert.rejects(studio.clearGenerated(remove));
 assert.equal(f.byId.has(item.id),true);assert.equal(studio.snapshot().gallery.length,1);
 f.docs.fail=false;await studio.clearGenerated(remove);
 const after=f.open();await after.load();
 assert.equal(f.byId.has(item.id),false);assert.deepEqual(after.snapshot().gallery,[]);
 assert.equal(after.snapshot().settings.enabled,true);assert.equal(after.snapshot().settings.hasKey,true);
});

import { generatedCards, generatedRatio, placeholderRatio } from '../../../entry/src/main/ets/core/pang/media/generatedCards';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';

test('generated bubbles keep per-request order, owner and active state, including restoration after partial and complete deletion',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const original=f.port.request;
 f.port.request=async()=>{
   const pending=studio.chatProgress('owner','turn')!;
   assert.equal(pending.count,2);assert.equal(pending.ratio,'16:9');assert.equal(pending.editing,false);
   assert.equal(studio.chatProgress('other','turn'),undefined);
   assert.equal(generatedCards([],['Running'],pending)[0].status,'Running');
   return JSON.stringify({data:[{b64_json:png},{b64_json:png}]});
 };
 const [first,second]=await studio.generate({prompt:'my moon',aspect_ratio:'16:9',count:2},'owner','turn');
 assert.equal(studio.chatProgress('owner','turn'),undefined);
 f.port.request=async wire=>{assert.equal(studio.chatProgress('owner','turn')?.editing,true);return original(wire);};
 const [third]=await studio.generate({prompt:'daytime',reference_images:[first.id]},'owner','turn');
 const reopened=f.open();await reopened.load();
 assert.equal(reopened.chatImage('other',first.id),undefined);
 assert.deepEqual(reopened.chatImages('owner','other'),[]);
 const cards=()=>generatedCards(reopened.chatImages('owner','turn'),['Success','Success','Failed']);
 assert.deepEqual(cards().map(c=>c.tiles.map(v=>v.id)),[[first.id,second.id],[third.id],[]]);
 await reopened.remove([first.id]);assert.deepEqual(cards()[0].tiles.map(t=>t.id),[second.id]);
 await reopened.remove([second.id,third.id]);assert.equal(cards()[0].status,'Success');
 assert.equal(cards()[0].tiles.length,0);assert.equal(cards()[2].status,'Failed');
 f.port.request=async()=>{throw Error('never store the raw error');};
 await assert.rejects(studio.generate({prompt:'again'},'owner','turn'));
 assert.equal(studio.chatProgress('owner','turn'),undefined);assert.doesNotMatch(f.docs.raw,/never store/);
 assert.equal(placeholderRatio(' 9:16 '),9/16);assert.equal(placeholderRatio('auto'),1);
 assert.equal(generatedRatio({...first,height:100}),0.62);assert.equal(generatedRatio({...first,width:100}),1.85);
});

test('edit from a generated image stages a new private attachment; stale, foreign and unsaved imports are rolled back',async()=>{
 const f=fixture(),studio=f.open(),history=memory(),models=memory(),store=memory(),profiles=new ProfileRepository(models,f.secrets,f.uuid);
 await profiles.save({id:'',name:'model',model:'chat',models:['chat'],baseUrl:'https://chat.example/v1',streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
 const chats=new ConversationRepository(history,f.uuid),drafts=new DraftRepository(store);
 const removed:string[]=[],received:string[]=[];let invalidate:undefined|(()=>Promise<void>);let serial=0;
 const controller=new FoundationController({chats,profiles,drafts,images:studio,uuid:f.uuid,
  load:async()=>{await profiles.load();await chats.load();await drafts.load();},
  transport:()=>({cancel(){},async post(){return JSON.stringify({choices:[{message:{role:'assistant',content:'ok'},finish_reason:'stop'}]});}}),
  attachments:{async select(){return [];},thumbnail(){return '';},async read(){return {text:''};},async remove(_owner,key){removed.push(key);},
   async receive(owner,files){assert.equal(owner,chats.selectedId);assert.equal(files[0].image,true);received.push(files[0].uri);
     const key=attachmentKey('00000000-0000-0000-0000-'+String(++serial).padStart(12,'0'),'edit.png');
     if(invalidate)await invalidate();return [key];}}});
 await controller.initialize();await studio.save(openai);controller.draft('first');await controller.send();await controller.runtime.idle();await controller.flush();
 const owner=chats.selectedId,turn=chats.get(owner)!.turns[0].id;
 const [entry]=await studio.generate({prompt:'moon'},owner,turn);
 const [elsewhere]=await studio.generate({prompt:'away'},'other',turn);
 assert.equal(await controller.editGeneratedImage(elsewhere.id),false);assert.deepEqual(received,[]);
 controller.draft('make it brighter');assert.equal(await controller.editGeneratedImage(entry.id),true);
 assert.deepEqual(received,[entry.uri]);const attached=controller.snapshot().chat.attachments!;
 assert.equal(attached.length,1);assert.match(store.raw,/edit\.png/);assert.equal(drafts.message(owner).text,'make it brighter');
 store.fail=true;assert.equal(await controller.editGeneratedImage(entry.id),false);store.fail=false;
 assert.equal(removed.length,1);assert.deepEqual(controller.snapshot().chat.attachments,attached);
 invalidate=()=>studio.remove([entry.id]);assert.equal(await controller.editGeneratedImage(entry.id),false);
 assert.equal(removed.length,2);assert.deepEqual(controller.snapshot().chat.attachments,attached);
});

test('gallery undo spans navigation but never commits before its accessibility window; errors and restart keep the original',async t=>{
 t.mock.timers.enable({apis:['setTimeout']});
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [one]=await studio.generate({prompt:'one'}),[two]=await studio.generate({prompt:'two'});
 let failures=0;
 const stage=(id:string,delay:number)=>studio.stageRemoval(id,delay,()=>{failures++;});
 stage(one.id,1);stage(one.id,8000);stage(two.id,10000);
 assert.deepEqual(studio.snapshot().pendingDeletion,[one.id,two.id]);
 let listener=studio.observe(()=>{});listener();
 t.mock.timers.tick(3999);assert.equal(f.byId.size,2);
 const cold=f.open();await cold.load();assert.equal(cold.snapshot().gallery.length,2);
 assert.deepEqual(cold.snapshot().pendingDeletion,[]);
 assert.equal(studio.undoRemoval(one.id),true);assert.equal(studio.undoRemoval(one.id),false);
 t.mock.timers.tick(6000);assert.equal(f.byId.size,2);
 t.mock.timers.tick(1);await new Promise<void>(done=>setImmediate(done));
 assert.equal(f.byId.has(two.id),false);assert.equal(f.byId.has(one.id),true);assert.equal(failures,0);
 f.docs.fail=true;stage(one.id,1);
 t.mock.timers.tick(4000);await new Promise<void>(done=>setImmediate(done));
 assert.equal(failures,1);assert.equal(f.byId.size,1);assert.deepEqual(studio.snapshot().pendingDeletion,[]);
 f.docs.fail=false;stage(one.id,1);await studio.remove([one.id]);
 t.mock.timers.tick(4000);await new Promise<void>(done=>setImmediate(done));
 assert.equal(f.byId.size,0);assert.deepEqual(studio.snapshot().pendingDeletion,[]);assert.equal(failures,1);
});

test('Qwen AUTO 2K edits use the last prepared image after reopening and never reuse dimensions from an earlier edit',async()=>{
 const f=fixture(),first=f.open();
 await first.load();
 await first.save({...preset(4),key:'fixture',enabled:true,ratio:'auto',resolution:'2K'});
 const [record]=await first.generate({prompt:'first'},'chat','one');
 const reopened=f.open();await reopened.load();
 const requests:Record<string,unknown>[]=[];
 f.port.request=async wire=>{
   requests.push(wire.body.parameters as Record<string,unknown>);
   return JSON.stringify({data:[{b64_json:png}]});
 };
 const user=async()=>'data:image/png;base64,'+png;
 const edits=[[1024,768],[768,1024],[768,1024],[1024,768],[960,1280],[960,1280]];
 f.port.prepareReference=async(url,report)=>{
   const size=edits.shift();
   if(size)report?.(size[0],size[1]);
   return url;
 };
 const ref=[record.id,'latest_user_image'];
 const edit=(options:Record<string,unknown>)=>reopened.generate({prompt:'edit',reference_images:ref,...options},'chat','edit',user);
 await edit({});await edit({reference_images:ref.slice().reverse()});
 await edit({resolution:'1K',reference_images:[record.id]});
 await edit({aspect_ratio:'16:9',reference_images:[record.id]});
 await edit({reference_images:['latest_user_image']});
 await edit({reference_images:[]});
 assert.deepEqual(requests.map(params=>params.size),['1728*2304','2304*1728',undefined,'2688*1536',undefined,'2048*2048']);
 for(const params of requests.slice(0,2)){
  const [w,h]=String(params.size).split('*').map(Number);
  assert.equal(w%16+h%16,0);assert.ok(w*h<=2048*2048);
 }
});

test('Qwen reference size follows Android bounds without reading a tool-supplied dimension',()=>{
 const req={prompt:'edit',ratio:'auto',resolution:'2K',count:1,reference:'latest_user_image'};
 const size=(ratio:number)=>(imageRequest(preset(4),'key',req,'data:image/png;base64,'+png,ratio).body.parameters as Record<string,unknown>).size;
 for(const bad of [NaN,Infinity,0,-1,0.1])assert.equal(size(bad),undefined);
 assert.equal(size(.2),'1184*3072');
 assert.equal(size(5),'3072*1184');
 assert.equal(size(1),'2000*2000');
});

test('home → Qwen settings → chat image edit confirms before reading the photo and restores only the approved gallery item',async()=>{
 for(const approved of [false,true]){
  const f=fixture(),studio=f.open(),history=memory(),profiles=new ProfileRepository(memory(),f.secrets,f.uuid);
  const chats=new ConversationRepository(history,f.uuid,Date.now,()=>{},2),drafts=new DraftRepository(memory());
  await studio.load();
  await profiles.save({id:'',name:'local',model:'chat',models:['chat'],baseUrl:'https://chat.example/v1',
    streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const events:string[]=[];
  let modelCalls=0;
  f.port.prepareReference=async (url,report)=>{events.push('decode');report?.(768,1024);return url;};
  f.port.request=async wire=>{
    events.push('send');
    assert.equal((wire.body.parameters as {size?:string}).size,'1728*2304');
    return JSON.stringify({data:[{b64_json:png}]});
  };
  const c:FoundationController=new FoundationController({chats,profiles,drafts,images:studio,uuid:f.uuid,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();},
    chatTools:id=>studio.tools(id,()=>chats.get(id)?.turns.at(-1)?.id||'',async(_title,details)=>{
      events.push('confirm');assert.equal(details.resolution,'2K');assert.equal(details.ratio,'auto');return approved;
    },()=>c.canConfirmTool(id),async()=>{events.push('read');return 'data:image/png;base64,'+png;}),
    transport:()=>({cancel(){},async post(){
      const first=modelCalls++===0;
      const call={id:'edit',type:'function',function:{name:'generate_image',arguments:JSON.stringify({
        prompt:'make a sketch',reference_images:['latest_user_image'],referenceAspectRatio:1
      })}};
      return JSON.stringify({choices:[{message:first?{role:'assistant',content:null,tool_calls:[call]}:
        {role:'assistant',content:'Done'},finish_reason:first?'tool_calls':'stop'}]});
    }})});
  await c.initialize();assert.equal(c.openLinePage('ImageGenSettings'),true);
  await studio.save({...preset(4),key:'fixture',enabled:true,ratio:'auto',resolution:'2K'});c.back();
  c.draft('Sketch this picture');await c.send();await c.runtime.idle();await c.flush();
  assert.deepEqual(events,approved?['confirm','read','decode','send']:['confirm']);
  assert.equal(c.openLinePage('ImageGenGallery'),true);
  const reopened=f.open();await reopened.load();
  const snapshot=reopened.snapshot();
  assert.equal(snapshot.settings.resolution,'2K');assert.equal(snapshot.gallery.length,approved?1:0);
  assert.doesNotMatch(history.raw,/fixture|iVBORw/);
 }
});

test('a long generated asset URL reaches the downloader unchanged and only the saved image is retained',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const path='https://asset.example/gallery/'+('segment/'.repeat(520))+'page.png?format=png';
 const fetched:string[]=[];
 f.port.request=async()=>JSON.stringify({data:[{url:path}]});
 f.port.download=async uri=>{fetched.push(uri);return png;};
 await studio.generate({prompt:'scenic landscape'},'chat','turn');
 assert.deepEqual(fetched,[path]);
 assert.ok(!f.docs.raw.includes('segment/'));
 const reopened=f.open();await reopened.load();
 assert.equal(reopened.snapshot().gallery.length,1);
 assert.equal(reopened.snapshot().gallery[0].prompt,'scenic landscape');
 assert.equal(validImageDownload(path+'#fragment'),false);
 assert.equal(validImageDownload(path+' bad'),false);
});

test('gallery keeps failed deletions and chat links, removes successful files, then permits a retry after reopen',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [one]=await studio.generate({prompt:'keep'},'owner','turn');
 const [two]=await studio.generate({prompt:'remove'},'owner','turn');
 const [three]=await studio.generate({prompt:'also keep'},'owner','turn');
 const attempted:string[]=[],unlink=f.port.remove;
 f.port.remove=async id=>{attempted.push(id);if(id===one.id||id===three.id)throw Error('rejected');await unlink(id);};
 await assert.rejects(studio.remove([one.id,two.id,three.id]),new RegExp(STUDIO_FAILURES.imageCleanup));
 assert.deepEqual(attempted,[three.id,two.id,one.id]);assert.equal(studio.snapshot().busy,false);
 assert.deepEqual(studio.snapshot().gallery.map(x=>x.id),[three.id,one.id]);
 assert.equal(studio.snapshot().error,STUDIO_FAILURES.imageCleanup);
 assert.deepEqual([...f.byId.keys()],[one.id,three.id]);
 const reopened=f.open();await reopened.load();
 assert.deepEqual(reopened.chatImages('owner','turn').map(x=>x.id),[one.id,three.id]);
 assert.equal(reopened.chatImage('owner',two.id),undefined);
 assert.equal(reopened.snapshot().gallery.length,2);
 f.port.remove=unlink;await reopened.remove([one.id,three.id]);assert.equal(f.byId.size,0);
 const empty=f.open();await empty.load();assert.deepEqual(empty.snapshot().gallery,[]);
});

test('after interruption, reopen consults only pending removals and drops only confirmed missing files',async()=>{
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [untouched]=await studio.generate({prompt:'not selected'});
 const [gone]=await studio.generate({prompt:'gone'});
 const [blocked]=await studio.generate({prompt:'blocked'});
 const [uncertain]=await studio.generate({prompt:'uncertain'});
 const unlink=f.port.remove,checks:string[]=[];
 f.port.remove=async id=>{
   f.docs.fail=true; // The write after unlink cannot finish.
   if(id!==gone.id)throw Error('no access');await unlink(id);
 };
 await assert.rejects(studio.remove([gone.id,blocked.id,uncertain.id]));
 assert.equal(f.byId.has(gone.id),false);
 f.port.missing=async id=>{
   checks.push(id);if(id===uncertain.id)throw Error('stat failed');
   return !f.byId.has(id);
 };
 const reopened=f.open();await reopened.load();
 assert.deepEqual(checks.sort(),[gone.id,blocked.id,uncertain.id].sort());
 assert.equal(reopened.snapshot().loaded,true);assert.equal(reopened.snapshot().error,STUDIO_FAILURES.imageCleanup);
 assert.deepEqual(reopened.snapshot().gallery.map(x=>x.id),[uncertain.id,blocked.id,untouched.id]);
 assert.deepEqual(reopened.snapshot().pendingDeletion,[]);
 f.docs.fail=false;f.port.remove=unlink;await reopened.remove([blocked.id,uncertain.id]);
 assert.equal(JSON.parse(f.docs.raw).removing,undefined);
 const last=f.open();await last.load();assert.deepEqual(last.snapshot().gallery.map(x=>x.id),[untouched.id]);
});

test('a rejected deferred delete reports once even after the old gallery loses its toast service',async t=>{
 t.mock.timers.enable({apis:['setTimeout']});
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [one]=await studio.generate({prompt:'retry'});
 let failed=0;
 f.port.remove=async()=>{throw Error('rejected');};
 studio.stageRemoval(one.id,4000,()=>{failed++;throw Error('page closed');});
 t.mock.timers.tick(4000);await new Promise<void>(done=>setImmediate(done));
 assert.equal(failed,1);assert.deepEqual(studio.snapshot().pendingDeletion,[]);
 assert.deepEqual(studio.snapshot().gallery.map(x=>x.id),[one.id]);
 assert.equal(studio.snapshot().error,STUDIO_FAILURES.imageCleanup);
});

test('a confirmed clear takes over queued gallery timers before a slow file deletion',async t=>{
 t.mock.timers.enable({apis:['setTimeout']});
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [older]=await studio.generate({prompt:'older'});
 const [newer]=await studio.generate({prompt:'newer'});
 let failures=0,release=()=>{},start=()=>{};
 const held=new Promise<void>(resolve=>{release=resolve;});
 const started=new Promise<void>(resolve=>{start=resolve;});
 const remove=f.port.remove;
 f.port.remove=async id=>{if(id===newer.id){start();await held;}await remove(id);};
 studio.stageRemoval(older.id,4000,()=>{failures++;});
 const clearing=studio.remove([newer.id,older.id]);
 await started;
 t.mock.timers.tick(5000);await new Promise<void>(done=>setImmediate(done));
 release();await clearing;
 assert.equal(failures,0);assert.equal(f.byId.size,0);
 assert.deepEqual(studio.snapshot().pendingDeletion,[]);
});

import { runInNewContext } from 'node:vm';
import { ScriptTarget, transpileModule } from 'typescript';
import { STANDALONE, effectiveSize } from '../../../entry/src/main/ets/core/pang/media/imageOptions';

// Use the page's real callbacks with the same empty-value notification a password
// editor sends when the saved draft drops its plaintext after an ASSET write.
function imageEditor(studio:ImageStudio,enabled:boolean){
 const source=readFileSync('entry/src/main/ets/ui/pang/media/ImageGenPages.ets','utf8');
 function methods(start:string,end:string){
   const i=source.indexOf(start),j=source.indexOf(end,i);
   assert.ok(i>=0&&j>i);return source.slice(i,j);
 }
 const src=methods('private changed()', 'private setBackend(')+methods('private apiKey(', 'private async reveal(')
   +methods('private async save()', 'private async generate(')+methods('private setModel(', 'private models(');
 const code=transpileModule('new class Form { '+src+' }()',{compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
 const form=runInNewContext(code,{STANDALONE,effectiveSize,STUDIO_FAILURES,$r:(s:string)=>s}) as {
   apiKey(text:string):void;setModel(text:string):void;save():Promise<void>;hint:string;error:string;
 };
 return Object.assign(form,{controller:{ports:{images:studio}},data:studio.snapshot(),
   draft:{...studio.pageDraft('gemini'),enabled},drafts:new Map(),revision:0,clearKey:false});
}
for(const enabled of [false,true]){
 test('image settings retain feedback and stored key when native editor echoes the post-save reset, enabled='+enabled,async()=>{
   const f=fixture(),studio=f.open();await studio.load();
   const page=imageEditor(studio,enabled);
   page.apiKey('galleryexample');await page.save();
   const saved=enabled?'app.string.imagegen_status_saved_enabled':'app.string.imagegen_status_saved';
   assert.equal(page.hint,saved);assert.equal(page.draft.key,'');assert.equal(page.draft.hasKey,true);
   page.apiKey('');assert.equal(page.hint,saved);page.setModel(page.draft.model);
   assert.equal(page.hint,saved);assert.equal(page.draft.hasKey,true);assert.equal(page.clearKey,false);
   await page.save();assert.equal(page.hint,saved);
   const restarted=f.open();await restarted.load();
   assert.equal(await restarted.savedKey('gemini'),'galleryexample');
   page.apiKey('edited');assert.equal(page.hint,'');
   page.apiKey('');assert.equal(page.clearKey,true);assert.equal(page.draft.hasKey,false);
   await page.save();
   if(enabled)assert.equal(page.error,'app.string.imagegen_error_enable_requires_api_key');
   else assert.equal(await studio.savedKey('gemini'),'');
 });
}

test('a card stages the original file only and keeps the same slot hidden from other actions until unlink finishes',async t=>{
 t.mock.timers.enable({apis:['setTimeout']});
 const f=fixture(),studio=f.open();await studio.load();await studio.save(openai);
 const [one]=await studio.generate({prompt:'one'},'owner','turn');
 const [two]=await studio.generate({prompt:'two'},'owner','turn');
 let failures=0;
 const stage=(uri:string)=>studio.stageRemoval(one.id,4000,()=>{failures++;},uri);
 const cards=()=>studio.chatImages('owner','turn');
 stage(one.uri+'-stale');
 assert.equal(failures,1);assert.deepEqual(studio.undoableRemovals(),[]);
 stage(one.uri);assert.deepEqual(studio.undoableRemovals(),[one.id]);
 assert.deepEqual(cards().map(x=>x.id),[one.id,two.id]);assert.equal(cards()[0].pending,true);
 assert.equal(studio.chatImage('owner',one.id),undefined);
 assert.equal(studio.undoRemoval(one.id),true);assert.equal(!!cards()[0].pending,false);
 assert.equal(studio.chatImage('owner',one.id)?.uri,one.uri);
 let release=()=>{};const held=new Promise<void>(resolve=>{release=resolve;});
 const remove=f.port.remove;f.port.remove=async id=>{await held;await remove(id);};
 stage(one.uri);t.mock.timers.tick(4000);await new Promise<void>(done=>setImmediate(done));
 assert.deepEqual(studio.undoableRemovals(),[]);assert.equal(studio.undoRemoval(one.id),false);
 assert.equal(cards()[0].pending,true);assert.deepEqual(studio.snapshot().pendingDeletion,[one.id]);
 release();await new Promise<void>(done=>setImmediate(done));
 assert.deepEqual(cards().map(x=>x.id),[two.id]);assert.equal(failures,1);
 const reopened=f.open();await reopened.load();assert.deepEqual(reopened.chatImages('owner','turn').map(x=>x.id),[two.id]);
});

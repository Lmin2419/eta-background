import test from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'node:http';
import {AddressInfo} from 'node:net';
import {ImageStudio, ImagePort, IMAGE_PRESETS, preset, imageRequest, imageResults, validImageDownload} from '../../../entry/src/main/ets/core/pang/media/imageGen';
import {FoundationController} from '../../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../../entry/src/main/ets/core/drafts';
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
 const item=reopened.snapshot().gallery[0];assert.equal(item.owner,chats.selectedId);
 assert.equal(item.turn,chats.get(chats.selectedId)?.turns[0].id);assert.equal(chats.get(chats.selectedId)?.turns[0].reply,'Done');
 assert.equal(c.openLinePage('ImageGenGallery'),true);assert.equal(await reopened.export(item.id),true);
 await reopened.remove([item.id]);assert.equal(f.byId.size,0);
 const after=f.open();await after.load();assert.deepEqual(after.snapshot().gallery,[]);
});

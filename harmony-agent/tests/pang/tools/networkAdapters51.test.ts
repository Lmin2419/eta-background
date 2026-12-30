// Load the actual ArkTS HTTP adapters with in-process SDK fixtures. No sockets.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import { WebTools } from '../../../entry/src/main/ets/core/webTools';
import { ActiveSkills } from '../../../entry/src/main/ets/core/pang/tools/activeSkills';
import { UserSkills } from '../../../entry/src/main/ets/core/pang/tools/userSkills';
import { chatSkillInstaller } from '../../../entry/src/main/ets/core/pang/tools/chatSkillInstaller';
import { PublicGitHubSkillSource } from '../../../entry/src/main/ets/core/eta/skills/publicGitHubSkillSource';
import {codec} from '../../eta/support/skillFixture';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import type { SkillNetwork } from '../../../entry/src/main/ets/core/eta/skills/publicGitHubSkillSource';
import * as transport from '../../../entry/src/main/ets/core/eta/web/webHttpTransport';

type Log=(stage:string)=>void;
const publicRepo='https://api.github.com/repos/example/demo';
const url='https://example.invalid/sample';
const options={timeoutMs:1500,maxBytes:400,accept:'text/plain',allowXml:false};
function fixture(){
 const log:string[]=[],listeners=new Map<string,(message?:unknown)=>void>();
 const flags={created:0,disposed:0,brokenClose:false,decodes:0};
 const kit={sdkApiVersion:26};
 const body=new Uint8Array([111,107]).buffer;
 const io={
   request:async():Promise<unknown>=>({responseCode:200,result:body}),
   requestInStream:async():Promise<unknown>=>{
     listeners.get('headersReceive')?.();
     listeners.get('dataReceive')?.(body);
     listeners.get('dataEnd')?.();
     return 200;
   },
   on:(event:string,fn:(message?:unknown)=>void)=>{listeners.set(event,fn);},
   destroy:()=>{flags.disposed++;if(flags.brokenClose)throw Error('private cleanup data');}
 };
 const http={createHttp:():unknown=>{flags.created++;return io;},HttpDataType:{ARRAY_BUFFER:4},RequestMethod:{GET:1}};
 const ports:Record<string,unknown>={
   '@kit.NetworkKit':{http},'@kit.BasicServicesKit':{deviceInfo:kit},
   '@kit.ArkTS':{util:{TextDecoder:{create:()=>({decodeToString:(bytes:Uint8Array)=>{
     if(!bytes.length)throw Error('empty device decoder');
     flags.decodes++;return new TextDecoder().decode(bytes);
   }})}}},
   '../core/eta/web/webHttpTransport':transport
 };
 function load<T>(name:string):T{
   const src=readFileSync(new URL('../../../entry/src/main/ets/platform/'+name+'.ets',import.meta.url),'utf8');
   const code=transpileModule(src,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
   const target={};
   runInNewContext(code,{exports:target,require:(name:string)=>{assert.ok(Object.hasOwn(ports,name));return ports[name];},Uint8Array,ArrayBuffer,Error});
   return target as T;
 }
 const record=(stage:string)=>log.push(stage);
 const {PublicSkillNetwork}=load<{PublicSkillNetwork:new(report:Log)=>SkillNetwork}>('SkillNetwork');
 const {createWebHttp}=load<{createWebHttp:(report:Log)=>transport.WebHttpTransport}>('WebHttp');
 return {io,kit,http,body,log,flags,listeners,skills:new PublicSkillNetwork(record),web:createWebHttp(record)};
}

test('first anonymous fetch tolerates absent metadata and empty content bypasses the device decoder',async()=>{
 const f=fixture();
 assert.equal(f.flags.created,0);
 assert.equal(f.skills.decode(new Uint8Array()),'');
 const result=await f.skills.get(publicRepo,{},64,new RunControl());
 assert.equal(result.body.length,2);assert.equal(Object.keys(result.headers).length,0);
 assert.equal((await f.web.get(url,options)).text,'ok');
 const before=f.flags.decodes;
 f.io.requestInStream=async()=>{f.listeners.get('dataEnd')?.();return 204;};
 const empty=await f.web.get(url,options);assert.equal(empty.text,'');assert.equal(f.flags.decodes,before);
 f.io.request=async()=>({responseCode:304});assert.equal((await f.skills.get(publicRepo,{},64,new RunControl())).status,304);
 f.io.request=async()=>({responseCode:200,result:new ArrayBuffer(0)});
 await assert.rejects(f.skills.get(publicRepo,{},64,new RunControl()),{message:'INVALID_GITHUB_RESPONSE'});
 assert.equal(f.flags.disposed,5);assert.ok(f.log.includes('skill.network.response'));
});

test('initialization denial is explicit, missing handles fail safely and retries use new handles',async()=>{
 const f=fixture(),create=f.http.createHttp;
 f.http.createHttp=()=>{throw {code:201,message:'private'};};
 await assert.rejects(f.skills.get(publicRepo,{},64,new RunControl()),{message:'GITHUB_NETWORK_DENIED'});
 await assert.rejects(f.web.get(url,options),{message:'WEB_PERMISSION_DENIED'});
 f.http.createHttp=()=>undefined;
 await assert.rejects(f.skills.get(publicRepo,{},64,new RunControl()),{message:'GITHUB_NETWORK_ERROR'});
 await assert.rejects(f.web.get(url,options),{message:'WEB_NETWORK_ERROR'});
 assert.ok(f.log.includes('skill.network.create.denied'));assert.ok(f.log.includes('web.network.create.denied'));
 assert.doesNotMatch(f.log.join(','),/private|example/i);
 f.http.createHttp=create;
 assert.equal((await f.web.get(url,options)).text,'ok');
 assert.equal((await f.skills.get(publicRepo,{},64,new RunControl())).status,200);
 assert.equal(f.flags.created,2);assert.equal(f.flags.disposed,2);
});

test('denied and broken callbacks, absent status and destroy failures settle without stale results',async()=>{
 const f=fixture();f.flags.brokenClose=true;
 f.io.requestInStream=async()=>{throw {code:201,message:'private'};};
 await assert.rejects(f.web.get(url,options),{message:'WEB_PERMISSION_DENIED'});
 f.io.request=async()=>{throw {code:201,message:'private'};};
 await assert.rejects(f.skills.get(publicRepo,{},64,new RunControl()),{message:'GITHUB_NETWORK_DENIED'});
 f.io.request=async()=>undefined;
 await assert.rejects(f.skills.get(publicRepo,{},64,new RunControl()),{message:'INVALID_GITHUB_RESPONSE'});
 f.io.requestInStream=async()=>undefined;
 await assert.rejects(f.web.get(url,options),{message:'WEB_NETWORK_ERROR'});
 f.io.requestInStream=async()=>{throw undefined;};
 await assert.rejects(f.web.get(url,options),{message:'WEB_NETWORK_ERROR'});
 f.io.requestInStream=async()=>{f.listeners.get('dataReceive')?.('malformed');return 200;};
 await assert.rejects(f.web.get(url,options),{message:'WEB_NETWORK_ERROR'});
 f.io.requestInStream=async()=>{throw {code:2300028,message:'private'};};
 await assert.rejects(f.web.get(url,options),{message:'WEB_TIMEOUT'});
 assert.equal(f.flags.disposed,7);assert.ok(f.log.includes('skill.network.close'));assert.ok(f.log.includes('web.network.close'));
 assert.doesNotMatch(f.log.join(','),/private|example/i);
});

test('stop destroys each request once, even when releasing the handle fails',async()=>{
 const f=fixture();f.flags.brokenClose=true;
 const control=new RunControl();
 f.io.request=async()=>{control.stop();return {responseCode:200,result:f.body};};
 await assert.rejects(f.skills.get(publicRepo,{},64,control),{message:'CANCELLED'});
 f.io.requestInStream=async()=>new Promise(()=>{});
 const opened=f.web.get(url,options);f.web.close();
 await assert.rejects(opened,{message:'WEB_CANCELLED'});
 assert.equal(f.flags.disposed,2);
});

test('SDK denial reaches the public chat tools without a second source request, browser upgrade or skill write',async()=>{
 const f=fixture();let attempts=0;
 f.http.createHttp=()=>{attempts++;throw {code:201,message:'private'};};
 const web=new WebTools({post:async()=>assert.fail(),get:async()=>assert.fail(),cancel(){},webGet:f.web.get.bind(f.web)},
   undefined,async()=>assert.fail());
 const denied='系统不允许联网，请检查应用的网络设置';
 const fetch=await web.execute('web_fetch',{url},new RunControl());
 assert.equal(fetch.ok,false);assert.equal(fetch.code,'WEB_PERMISSION_DENIED');assert.equal(fetch.message,denied);
 const search=await web.execute('web_search',{query:'example'},new RunControl());
 assert.equal(search.ok,false);assert.equal(search.code,'WEB_PERMISSION_DENIED');assert.equal(search.message,denied);
 assert.equal(attempts,2);
 const active=new ActiveSkills({read:async()=>'',write:async()=>{}});await active.set('skill-installer',true);
 const users=new UserSkills({read:async()=>'',write:async()=>assert.fail()},async()=>null);
 const tools=chatSkillInstaller(active,users,new PublicGitHubSkillSource(f.skills),{...codec,decode:b=>f.skills.decode(b)},async()=>true,()=>true);
 const fields={repository:'example/demo',ref:'main',path:'sample'};
 const run=()=>tools.device.execute('skills_inspect_github',fields,new RunControl());
 const skill=await run();
 assert.equal(skill.ok,false);assert.equal(skill.code,'GITHUB_NETWORK_DENIED');assert.equal(skill.message,denied);
 assert.equal(attempts,3);
 f.http.createHttp=()=>f.io;
 f.io.request=async()=>({responseCode:200,result:new ArrayBuffer(0)});
 const empty=await run();assert.equal(empty.ok,false);assert.equal(empty.code,'INVALID_GITHUB_RESPONSE');
 assert.match(empty.message||'',/内容为空/);assert.equal(users.version,0);
});

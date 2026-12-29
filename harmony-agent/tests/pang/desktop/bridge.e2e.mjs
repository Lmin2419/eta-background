// Ported from app/src/test/kotlin/io/github/mangi/eta/agent/remote/DesktopBridgeClientE2ETest.kt @ bc97071
// Run with node --import tsx tests/pang/desktop/bridge.e2e.mjs <read-only dsh-bridge directory>.
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {mkdtempSync,readFileSync,rmSync,mkdirSync,writeFileSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
import {resolve} from 'node:path';
import {createHash,randomBytes,randomUUID,X509Certificate} from 'node:crypto';
import tls from 'node:tls';
import net from 'node:net';
import {setTimeout as wait} from 'node:timers/promises';
import {verifyModels} from './bridgeModels.mjs';
import {homeRegistry,verifyHome} from './bridgeHome.mjs';
import {serviceFixture} from './serviceFixture.mjs';
import {DesktopClient} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient.ts';
const plugin=resolve(process.argv[2]);
const {Bridge}=await import(plugin+'/lib/bridge.js');
const {startServer}=await import(plugin+'/lib/server.js');
const token='test-token-'+'0123456789abcdef', host='127.0.0.1';
const logger={info(){},warn(){},error(){}};
const spki=leaf=>createHash('sha256').update(leaf.publicKey.export({format:'der',type:'spki'})).digest('base64url');
const codec={random:randomBytes,sha1:async b=>createHash('sha1').update(b).digest(),
  encode:s=>Buffer.from(s),decode:b=>new TextDecoder('utf8',{fatal:true}).decode(b),base64:b=>Buffer.from(b).toString('base64')};
async function until(predicate){
  for(let i=0;i<300;i++){if(predicate())return;await wait(20);}
  assert.fail('Timeout: '+String(predicate));
}
test('real bridge over pinned loopback TLS, reading, tool result, image, allow and deny, automatic reconnect, reopen and forget',async t=>{
  mkdirSync('dist',{recursive:true});
  const dir=mkdtempSync('dist/desk-test-');
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  execFileSync('openssl',['req','-x509','-newkey','rsa:2048','-nodes','-days','1','-subj','/CN=localhost','-addext','subjectAltName=IP:'+host,
    '-keyout',dir+'/key','-out',dir+'/cert'],{stdio:'ignore'});
  const cert=readFileSync(dir+'/cert'),pin=spki(new X509Certificate(cert));
  const prompts=[],subscriptions=[],marks=[],queueActions=[],branches=[];
  const inbox={'next-turn':[],'next-step':[]};
  let projectionSeq=10;
  const projectInbox=()=>bridge.onProjectionChanged('s1',[{key:'inbox',val:inbox}],++projectionSeq);
  const sessionStatus={
    async *follow(signal){
      yield {type:'baseline',items:[{sessionId:'s1',completedTurn:2,readTurn:1}]};
      if(!signal.aborted)await new Promise(resolve=>signal.addEventListener('abort',resolve,{once:true}));
    },
    async mark(id,change){marks.push({id,...change});}
  };
  const png='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
  writeFileSync(dir+'/image.png',Buffer.from(png,'base64'));
  const attachments={imageHostPath:ref=>ref.attachmentId==='pic-1'?dir+'/image.png':undefined};
  const full='fixture output '.repeat(2000);
  const tool={type:'assistant/message',seq:5,time:4,data:{turn:1,step:2,message:{id:'t',
    content:[{type:'tool-call',name:'fixture',id:'call',arguments:'{"n":17}'}]}}};
  const result={type:'tool/result',seq:6,time:5,data:{turn:1,step:2,message:{id:'r',toolCallId:'call',
    content:[{type:'text',text:full},{type:'image',attachment:{attachmentId:'pic-1',mediaType:'image/png'}}]}}};
  let emit=()=>{},reconnected=false;
  const fixture=serviceFixture(png);
  const backlog=[];
  const created=[];
  const agentPresets={remoteExportList:async()=>({presets:[
    {id:'standard',name:'standard',isDefault:true},{id:'ptc',name:'ptc'},{id:'lab',name:'Lab',broken:'missing plugin'}
  ]})};
  const controller={
    list:async()=>({items:[{sessionId:'s1',updatedAt:10,running:false,blank:false,projections:{kind:'cached',asOfSeq:1,values:{title:'Example'}}}]}),
    create:async request=>{created.push(request);return {sessionId:'s2'};},
    fork:async request=>{branches.push(request);return {sessionId:'new-branch'};},
    search:async({query})=>({items:query==='example'?[{sessionId:'s1',snippet:'matched'}]:[]}),
    events:async({beforeSeq})=>({records:beforeSeq===undefined?fixture.events:[tool,result].filter(event=>event.seq<beforeSeq).map(event=>({type:'event',event}))}),
    prompt:async request=>{
      prompts.push(request);
      if(request.content[0].text==='switch network'){
        // DSH accepted the text, then the old network vanished before the reply arrived.
        backlog.push({type:'event',event:{type:'user/message',seq:7,time:6,data:{id:'m2',source:{kind:'user',rpcId:request.requestId},content:request.content}}});
        localAddress='127.0.0.2';peer.destroy();
        return {accepted:true};
      }
      inbox['next-turn'].push({id:'q1',source:{rpcId:request.requestId},content:request.content});
      return {accepted:true};
    },
    updateQueue:async request=>{
      queueActions.push(request);
      const i=inbox['next-turn'].findIndex(item=>item.id===request.itemId);
      if(i<0)throw Object.assign(new Error('delivered'),{code:'queue-item-not-found'});
      const [removed]=inbox['next-turn'].splice(i,1);
      if(request.action.kind==='steer')inbox['next-step'].push(removed);
      projectInbox();
    },
    async *follow(request,signal){
      subscriptions.push(request);
      const queue=[];let notify=()=>{};
      emit=event=>{queue.push(event);notify();};
      signal.addEventListener('abort',()=>notify(),{once:true});
      yield {type:'snapshot',header:{},cursor:reconnected?6+backlog.length:3,hasMore:false,records:reconnected?[{type:'event',event:tool},{type:'event',event:result},...backlog]:[],
        projections:{asOfSeq:3,values:{...fixture.values,title:'Example',inbox:{'next-turn':[],'next-step':[]}}},
        ...(!reconnected?{assistantStream:{revision:2,activeAttempt:{attemptId:'a1',startedAfterSeq:3,turn:1,step:1,nextIndex:1,
          stream:[{type:'text-chunks',time0:0,index:0,dt:[0],texts:['Hel']}]}}}:{})};
      while(!signal.aborted){if(queue.length)yield queue.shift();else await new Promise(resolve=>{notify=resolve;});}
    },
    state:async()=>({cursor:3,active:true,running:false,queue:[],pendingInput:[]}),
    projections:async()=>({kind:'sequenced',asOfSeq:1,values:{inbox}}),
  };
  let bridge,stopReading,server,peer,writes=0,saved='',localAddress=host;
  async function launch(activeToken){
    bridge=new Bridge({agentPresets,controller,logger,version:'test',sessionStatus,attachments,...fixture.services});
    stopReading=bridge.startReadingFeed(sessionStatus);
    server=await startServer({bridge,token:activeToken,host,port:0,logger});
  }
  async function shutdown(){
    stopReading();bridge.dispose();await server.close();
  }
  await launch(token);
  const proxy=tls.createServer({cert,key:readFileSync(dir+'/key')},socket=>{
    peer=socket;
    const upstream=net.connect({host,port:server.port});
    upstream.on('close',()=>socket.destroy());
    socket.on('close',()=>upstream.destroy());
    upstream.on('error',()=>socket.destroy());
    socket.pipe(upstream).pipe(socket);
  });
  await new Promise(resolve=>proxy.listen(0,host,resolve));
  const ports={uuid:randomUUID,read:async()=>saved,save:async value=>{saved=value;},clear:async()=>{saved='';},codec,
    tls:()=>{
      let socket;
      return {
        open:(address,data,close)=>new Promise((resolve,reject)=>{
          assert.equal(address.host,host);
          socket=tls.connect({host,localAddress,port:address.port,ca:cert},()=>resolve(spki(socket.getPeerX509Certificate())));
          socket.on('data',data);socket.on('error',reject);socket.on('close',close);
        }),
        write:async b=>{writes++;socket.write(b);},close:()=>socket?.destroy()
      };
    }};
  let options='';
  const indications=[];
  ports.notices={read:async()=>options,write:async raw=>{options=raw;},log:()=>{},request:async()=>true,show:async()=>{},
    connection:async(online,quiet,refresh)=>{if(!refresh)indications.push([online,quiet]);}};
  let client=new DesktopClient(ports);
  t.after(async()=>{client.stop();peer?.destroy();proxy.close();await shutdown();});
  const code='pxp://'+host+':'+proxy.address().port+'?token='+token+'&pin=';
  await client.pair(code+'a'.repeat(43));
  await until(()=>client.snapshot().error==='certificate');
  assert.equal(writes,0);
  await client.pair(code.replace(token,'expired-fixture')+pin);
  await until(()=>client.snapshot().error==='auth');
  assert.equal(client.online,false);
  await client.pair(code+pin);
  await until(()=>client.snapshot().rows[0]?.id==='s1');
  assert.equal(JSON.stringify(client.snapshot()).includes(token),false);
  assert.equal(client.snapshot().rows[0].unread,true);
  await client.mark('s1',false);
  assert.equal(client.snapshot().rows[0].unread,false);
  await client.mark('s1',true);
  assert.equal(client.snapshot().rows[0].unread,true);
  assert.equal((await client.search('example'))[0].title,'Example · matched');
  bridge.onStatus('s1',true);
  await until(()=>client.snapshot().rows[0].busy);
  client.select('s1');
  await until(()=>client.snapshot().loaded);
  await until(()=>marks.length===3);
  assert.deepEqual(marks,[{id:'s1',type:'read',throughTurn:2},{id:'s1',type:'unread'},{id:'s1',type:'read',throughTurn:2}]);
  assert.equal(client.snapshot().rows[0].unread,false);
  assert.equal(await client.send('example request',['data:image/png;base64,'+png]),true);
  assert.equal(prompts[0].mode,'queue');
  assert.deepEqual(prompts[0].content[1],{type:'image',mediaType:'image/png',data:png});
  assert.equal(prompts[0].content[0].text,'example request');
  // The command can be acted on even before DSH projects its server-side queue id.
  const echo=client.snapshot().queue[0];
  assert.equal(echo.rpcId,prompts[0].requestId);
  assert.equal(await client.queueAction(echo.id,true),true);
  await until(()=>client.snapshot().queue[0]?.id==='q1'&&client.snapshot().queue[0]?.steering);
  assert.equal(client.snapshot().queue.length,1);
  inbox['next-turn'].push({id:'q2',content:[{type:'text',text:'take this back'}]});
  projectInbox();
  await until(()=>client.snapshot().queue.length===2);
  assert.equal(await client.queueAction('q2',false),true);
  assert.deepEqual(queueActions,[{sessionId:'s1',itemId:'q1',action:{kind:'steer'}},{sessionId:'s1',itemId:'q2',action:{kind:'remove'}}]);
  assert.equal(client.snapshot().queue.length,1);
  inbox['next-step']=[];
  projectInbox();
  emit({type:'assistant-stream',frame:{type:'chunk',attemptId:'a1',revision:3,index:1,time:2,chunk:{type:'text-delta',index:0,text:'lo!'}}});
  await until(()=>client.snapshot().live==='Hello!');
  emit({type:'event',event:{type:'assistant/message',seq:4,time:3,data:{turn:1,step:1,message:{id:'m',content:[{type:'text',text:'Hello!'}]},stream:[]}}});
  emit({type:'assistant-stream',frame:{type:'end',attemptId:'a1',revision:4,index:2,outcome:{kind:'committed',eventType:'assistant/message',seq:4}}});
  await until(()=>client.snapshot().items[0]?.text==='Hello!'&&!client.snapshot().live);
  emit({type:'event',event:tool});
  emit({type:'event',event:result});
  await until(()=>client.snapshot().items.length===3);
  const [,call,output]=client.snapshot().items;
  assert.equal(call.tool,'fixture');
  assert.match(call.detail,/"n":17/);
  assert.ok(output.omitted>0);
  assert.deepEqual(await client.fullResult(output.seq),{text:full,truncated:false});
  await client.image(output.images[0]);
  assert.equal(client.snapshot().image,'data:image/png;base64,'+png);
  await client.image('');
  assert.equal(client.snapshot().image,'');
  bridge.onStatus('s1',false);
  await until(()=>!client.snapshot().running&&!client.snapshot().rows[0].busy);
  assert.equal(client.snapshot().queue.length,0);
  const pending=bridge.requestApproval({agent:{id:'s1',session:{id:'s1'}},toolName:'fixture',reason:'test only',signal:new AbortController().signal},async()=>'unavailable');
  await until(()=>client.snapshot().approvals.length===1);
  await client.answer(client.snapshot().approvals[0].id,true);
  assert.equal(await pending,'allowed-once');
  await until(()=>!client.snapshot().approvals.length);
  const denied=bridge.requestApproval({agent:{id:'s1',session:{id:'s1'}},toolName:'fixture',reason:'test denial',signal:new AbortController().signal},async()=>'unavailable');
  await until(()=>client.snapshot().approvals.length===1);
  assert.equal(client.snapshot().approvals[0].reason,'test denial');
  await client.answer(client.snapshot().approvals[0].id,false);
  assert.equal(await denied,'rejected');
  await until(()=>!client.snapshot().approvals.length);
  const request={agent:{id:'s1',session:{id:'s1'}},wait:{callId:'c1',timed:true},questions:[
    {id:'fmt',question:'Format?',options:[{label:'PDF'},{label:'Markdown'}]},
    {id:'parts',question:'Parts?',options:[{label:'done'},{label:'next'}],multiSelect:true}]};
  const questions=bridge.requestQuestion(request,()=>new Promise((_,reject)=>{
    request.signal.addEventListener('abort',()=>reject(Error('answered on device')),{once:true});
  }));
  await until(()=>client.snapshot().questions.length===1);
  assert.equal(client.pendingActionCount(),1);
  const current=client.snapshot().questions[0];
  const answers=[{id:'fmt',selected:['Markdown']},{id:'parts',selected:['done','next'],custom:'risks'}];
  assert.equal(await client.answerQuestion({...current,sessionId:'s2'},answers),'closed');
  assert.equal(await client.answerQuestion(current,answers),'sent');
  assert.deepEqual(await questions,{answers});
  await until(()=>client.pendingActionCount()===0);
  assert.equal(await client.answerQuestion(current,answers),'closed');
  await fixture.verify(client,until);
  reconnected=true;peer.destroy();
  await until(()=>subscriptions.length===2&&client.snapshot().online);
  await wait(100);
  assert.equal(client.snapshot().items[0]?.text,'Hello!');
  assert.deepEqual(client.snapshot().items.map(item=>item.seq),[4,5,6]);
  assert.equal(prompts.length,1);
  assert.equal(await client.create(),'s2');
  const presets=await client.agentPresets();
  assert.deepEqual(presets.map(p=>[p.id,p.broken]),[['standard',null],['ptc',null],['lab','missing plugin']]);
  assert.equal(await client.create('','lab'),'');
  assert.equal(await client.create('','missing'),'');
  assert.equal(await client.create('','ptc'),'s2');
  assert.equal(created.length,2);
  assert.equal(created[1].agentPreset,'ptc');
  assert.equal(await client.fork(9999),'');
  assert.equal(await client.fork(),'new-branch');
  assert.deepEqual(branches,[{sessionId:'s1'}]);
  assert.deepEqual(await client.childrenOfSession(),[]);
  assert.equal((await client.transcript()).some(item=>item.text==='Hello!'),true);
  assert.equal(await client.send('switch network'),false);
  await until(()=>subscriptions.length===3&&client.snapshot().loaded);
  assert.equal(peer.remoteAddress,'127.0.0.2');
  assert.equal(client.snapshot().items.at(-1).text,'switch network');
  assert.equal(prompts.length,2);
  await shutdown();
  backlog.push({type:'event',event:{type:'assistant/message',seq:8,time:7,data:{turn:2,step:1,message:{id:'m3',content:[{type:'text',text:'back online'}]}}}});
  await launch(token);
  await until(()=>subscriptions.length===4&&client.snapshot().loaded);
  assert.deepEqual(client.snapshot().items.map(item=>item.seq),[4,5,6,7,8]);
  assert.equal(client.snapshot().items.at(-1).text,'back online');
  for(const [seq,op,fields] of [[9,'run-start',{name:'Analyze'}],[10,'agent-start',{seq:2,label:'Review',phase:'check'}],
    [11,'agent-end',{seq:2,outcome:'completed'}],[12,'run-end',{stopReason:'completed'}]]){
    emit({type:'event',event:{type:'tool-workflow/'+op,seq,time:seq,data:{runId:'review',...fields}}});
  }
  await until(()=>client.snapshot().items.find(row=>row.seq===9)?.workflow?.state==='completed');
  const workflow=client.snapshot().items.find(row=>row.seq===9).workflow;
  assert.equal(workflow.name,'Analyze');
  assert.deepEqual(workflow.phases[0].summary,[{state:'completed',count:1}]);
  assert.equal(prompts.length,2);
  client.stop();
  client=new DesktopClient(ports);
  client.observe(()=>{});
  await until(()=>client.snapshot().rows.length===1);
  assert.equal(client.snapshot().server.version,'test');
  assert.equal(client.snapshot().server.runtime,'node');
  assert.ok(Array.isArray(client.snapshot().server.api));
  assert.equal(await client.linkOption('quiet',false),'saved');
  await until(()=>indications.at(-1)?.[1]===false);
  assert.equal(await client.linkOption('enabled',false),'saved');
  assert.equal(client.online,false);assert.ok(saved);
  await until(()=>indications.at(-1)?.[0]===false);
  const beforeDisabled=writes;
  client=new DesktopClient(ports);client.restoreSavedLink();
  await until(()=>!!client.snapshot().address&&!client.snapshot().loading);
  assert.equal(client.snapshot().prefs.enabled,false);
  assert.equal(client.snapshot().prefs.quiet,false);
  assert.equal(client.online,false);assert.equal(writes,beforeDisabled);
  assert.equal(await client.linkOption('enabled',true),'saved');
  await until(()=>client.snapshot().online&&client.snapshot().rows.length===1);
  assert.deepEqual(indications.at(-1),[true,false]);
  client.stop();
  await shutdown();
  await launch('rotated-fixture');
  client=new DesktopClient(ports);
  client.observe(()=>{});
  await until(()=>client.snapshot().error==='auth');
  assert.equal(client.snapshot().online,false);
  assert.equal(client.snapshot().rows.length,0);
  assert.equal(prompts.length,2);
  assert.equal(await client.pair(''),true);
  assert.equal(saved,'');assert.equal(client.snapshot().online,false);
  await shutdown();
  fixture.services.workspaces=homeRegistry(controller);
  await launch(token);
  await verifyHome({ports,endpoint:'https://'+host+':'+proxy.address().port,pin,token,until,writes:()=>writes});
  assert.equal(prompts.length,2);
  assert.equal(saved,'');
  await verifyModels({ports,code:code+pin,until,controller,values:fixture.values,
    project:(sessionId,val)=>bridge.onProjectionChanged(sessionId,[{key:'modelSelection',val}],++projectionSeq)});
  assert.equal(prompts.length,2);
  assert.equal(saved,'');
  client=new DesktopClient(ports);
  assert.ok(await client.pair(code+pin));
  await until(()=>client.snapshot().online);
  client.select('s1');await until(()=>client.snapshot().loaded);
  assert.ok(await client.send('with file',[],[{name:'notes.txt',data:'dGVzdA=='}]));
  assert.deepEqual(prompts[2].content[1],{type:'file',receiptId:'receipt-notes'});
  assert.equal(await client.pair(''),true);
  assert.equal(saved,'');
});

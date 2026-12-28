import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { HttpTransport } from '../../../entry/src/main/ets/core/model';

class Storage {
  raw='';
  async read(){return this.raw;}
  async write(raw:string){this.raw=raw;}
}
import { createServer, request, ServerResponse } from 'node:http';
import { once } from 'node:events';
import { modelNetworkFailure, ModelHttpStream } from '../../../entry/src/main/ets/core/pang/model/networkFailure';

const frame = (content:string) => 'data: '+JSON.stringify({choices:[{delta:{content},finish_reason:null}]})+'\n\n';
const end = 'data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n';

for(const failure of ['disconnect','incomplete','refused']){
  test('A3 local socket '+failure+' survives reopening, only a manual retry sends again',{timeout:15000},async()=>{
    let sequence=0, attempts=0;
    const id=()=> 'local'+ ++sequence;
    const data=new Storage(),prefs=new Storage(),draftData=new Storage();
    const profiles=new ProfileRepository(prefs,{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
    await profiles.load();
    await profiles.save({id:'',name:'local',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],
      streaming:true,screenshots:false,allowInsecureHttp:false},'',false);
    let interrupt:ServerResponse|undefined;
    const server=createServer((req,res)=>{
      req.resume();
      res.writeHead(200,{'Content-Type':'text/event-stream'});
      if(attempts===1){
        interrupt=res;
        res.write(frame('收到一半'));
        if(failure==='incomplete')res.end();
      }else res.end(frame('重新生成')+end);
    });
    server.listen(0,'127.0.0.1');
    await once(server,'listening');
    const address=server.address();
    assert.ok(address&&typeof address!=='string');
    const port=address.port;
    if(failure==='refused')await new Promise<void>(resolve=>server.close(()=>resolve()));
    const transport=():HttpTransport=>({
      post:async()=>{throw Error('unexpected non-stream');},cancel(){},
      stream:async(_url,_headers,body,chunk,status)=>new Promise<void>((resolve,reject)=>{
        attempts++;
        const parser=new ModelHttpStream(chunk);
        const req=request({hostname:'127.0.0.1',port,method:'POST',agent:false},res=>{
          status?.(res.statusCode!);parser.status(res.statusCode!);
          res.setEncoding('utf8');
          res.on('data',(s:string)=>{
            try{parser.push(s);if(attempts===1&&failure==='disconnect')interrupt?.destroy();}
            catch(e){reject(e);}
          });
          res.on('error',()=>reject(modelNetworkFailure(2300056)));
          res.on('end',()=>{try{parser.end('');resolve();}catch(e){reject(e);}});
        });
        req.on('error',()=>reject(modelNetworkFailure(2300007)));req.end(body);
      })
    });
    async function open(){
      const chats=new ConversationRepository(data,id),drafts=new DraftRepository(draftData);
      const controller=new FoundationController({chats,drafts,profiles,uuid:id,transport,
        load:async()=>{await chats.load();await drafts.load();}});
      await controller.initialize();return controller;
    }
    try{
      const c=await open();
      c.draft('问题');await c.send();await c.runtime.idle();await c.flush();
      const reopened=await open(),row=reopened.snapshot().chat.rows[0];
      assert.equal(row.resultStatus,'failed');assert.equal(row.reply,failure==='refused'?'':'收到一半');
      assert.match(row.notice,failure==='incomplete'?/数据不完整/:/连接中断/);
      assert.equal(attempts,1);
      if(!server.listening){server.listen(port,'127.0.0.1');await once(server,'listening');}
      await reopened.requestMessageMutation(row.id+'-user','regenerate');
      await reopened.runtime.idle();await reopened.flush();
      assert.equal(attempts,2);
      const last=(await open()).snapshot().chat.rows.at(-1)!;
      assert.equal(last.resultStatus,'completed');assert.equal(last.reply,'重新生成');
    }finally{server.closeAllConnections();if(server.listening)server.close();}
  });
}

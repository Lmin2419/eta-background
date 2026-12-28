// Ported from agent/web/WebHttpTransportTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {createServer,get,IncomingMessage,ServerResponse} from 'node:http';
import {AddressInfo} from 'node:net';
import {WebHttpTransport,WebOptions,WebRequestFailure,WebStart} from '../../entry/src/main/ets/core/eta/web/webHttpTransport';
import {DecodeBytes} from '../../entry/src/main/ets/core/eta/web/webResponseDecoder';
import {WebTools} from '../../entry/src/main/ets/core/webTools';
import {RunControl} from '../../entry/src/main/ets/core/types';

const base='https://example.test';
const options:WebOptions={timeoutMs:10000,maxBytes:2*1024*1024,accept:'text/plain',allowXml:false};
const decode:DecodeBytes=(body,charset,fatal,stream)=>new TextDecoder(charset,{fatal}).decode(body,{stream});
const web=(transport:WebHttpTransport)=>new WebTools({
  cancel(){transport.close();},get:async()=>assert.fail('unexpected string adapter'),post:async()=>assert.fail(),
  webGet:(url,config)=>transport.get(url,config)
});
type Fixture=(request:IncomingMessage,response:ServerResponse)=>void;
async function fixture(handle:Fixture,run:(transport:WebHttpTransport)=>Promise<void>){
  const server=createServer(handle);
  await new Promise<void>((resolve,reject)=>server.once('error',reject).listen(0,'127.0.0.1',resolve));
  const port=(server.address() as AddressInfo).port;
  // This adapter always targets our own test fixture. No external hosts or device state participate.
  const transport=new WebHttpTransport((url,headers,_,listener)=>{
    const parsed=new URL(url);
    const request=get({host:'127.0.0.1',port,path:parsed.pathname+parsed.search,headers},response=>{
      const h=response.headers;
      listener.headers(h['content-type']||'',h.location||'',h['cf-mitigated']==='challenge');
      listener.status(response.statusCode!);
      response.on('data',bytes=>listener.data(bytes));response.on('end',()=>listener.end());
    });
    request.on('error',()=>listener.error(-1));
    return ()=>{request.destroy();};
  },decode);
  try{await run(transport);}
  finally{transport.close();server.closeAllConnections();await new Promise<void>(resolve=>server.close(()=>resolve()));}
}
test('networkFailuresHaveDistinctSafeCodesAndOnlyExposeTheHost',async()=>{
  for(const [number,expected] of [[2300006,'WEB_DNS_ERROR'],[2300060,'WEB_TLS_ERROR'],[2300007,'WEB_CONNECTION_ERROR'],[0,'WEB_NETWORK_ERROR']] as const){
    const transport=new WebHttpTransport((_,__,___,listener)=>{listener.error(number);return ()=>{};},decode);
    await assert.rejects(transport.get(base+'/search?q=private-query',options),(error:unknown)=>{
      assert.ok(error instanceof WebRequestFailure);assert.equal(error.message,expected);
      assert.equal(error.host,'example.test');assert.doesNotMatch(String(error),/private-query/);return true;
    });
    const result=await web(transport).execute('web_fetch',{url:base+'/?q=private-query'},new RunControl());
    assert.equal(result.code,expected);assert.doesNotMatch(JSON.stringify(result),/private-query/);transport.close();
  }
});
test('searchBudgetAlsoBoundsAStalledResponse',async()=>{
  await fixture((_,r)=>r.write('start'),async t=>{
    await assert.rejects(t.get(base,{...options,timeoutMs:100}),/WEB_TIMEOUT/);
  });
});
test('redirectsResolveRelativeUrlsWithoutSharingCookies',async()=>{
  const requests:string[]=[];
  await fixture((req,res)=>{
    requests.push(req.url!);assert.equal(req.headers.cookie,undefined);assert.equal(req.headers.authorization,undefined);
    if(req.url==='/start')res.writeHead(302,{Location:'/article','Set-Cookie':'synthetic=hidden'}).end();
    else res.end('正文');
  },async t=>{
    const response=await t.get(base+'/start',options);
    assert.equal(response.finalUrl,base+'/article');assert.equal(response.text,'正文');
    assert.deepEqual(requests,['/start','/article']);
  });
});
test('boundedReadReturnsPrefixAndDistinguishesExactEof',async()=>{
  await fixture((req,res)=>res.end('a'.repeat(req.url==='/exact'?16:17)),async t=>{
    const opts={...options,maxBytes:16};
    const partial=await t.get(base+'/large',opts);
    assert.equal(partial.text,'a'.repeat(16));assert.equal(partial.truncated,true);
    assert.equal((await t.get(base+'/exact',opts)).truncated,false);
  });
});
test('httpFailureDoesNotReturnRemoteErrorBody',async()=>{
  await fixture((_,res)=>res.writeHead(403).end('credential=private-server-echo'),async t=>{
    const response=await t.get(base,options);
    assert.equal(response.status,403);assert.equal(response.text,'');assert.doesNotMatch(JSON.stringify(response),/credential/);
  });
});
test('challengeHeaderSurvivesAsABooleanWithoutReadingOrExposingTheErrorBody',async()=>{
  await fixture((_,res)=>res.writeHead(403,{'cf-mitigated':'challenge','X-Private':'secret'}).end('credential=private'),async t=>{
    const response=await t.get(base,options);
    assert.equal(response.challengeDetected,true);assert.equal(response.text,'');assert.doesNotMatch(JSON.stringify(response),/credential|secret/);
    const failure=await web(t).execute('web_fetch',{url:base},new RunControl());
    assert.equal(failure.code,'WEB_CHALLENGE');assert.doesNotMatch(JSON.stringify(failure),/credential|secret/);
  });
});
test('redirectLoopsAndCredentialUrlsFailExplicitly',async()=>{
  await fixture((req,res)=>res.writeHead(302,{Location:req.url==='/loop'?'/loop':'https://user:secret@example.test/'}).end(),async t=>{
    await assert.rejects(t.get(base+'/loop',options),/WEB_REDIRECT_LOOP/);
    await assert.rejects(t.get('file:///private/file',options),/INVALID_URL/);
    for(const url of ['https://user:secret@example.test/',base+'/redirect'])await assert.rejects(t.get(url,options),/URL_CREDENTIALS_UNSUPPORTED/);
  });
});
test('closeCancelsBodyReadAndRejectsNewRequests',async()=>{
  let firstByte:()=>void;
  const started=new Promise<void>(resolve=>{firstByte=resolve;});
  await fixture((_,res)=>res.write('a',()=>firstByte()),async t=>{
    const read=t.get(base+'/slow',options);
    await started;t.close();
    await assert.rejects(read,/WEB_CANCELLED/);
    await assert.rejects(t.get(base,options),/WEB_CANCELLED/);
  });
});
test('delayed status never publishes an error body, and destroy runs only once',async()=>{
  let destroyed=0;
  const start:WebStart=(_,__,___,listener)=>{
    listener.data(Buffer.from('private'));listener.end();listener.headers('text/plain','',false);
    listener.status(403);listener.error(2300028);return ()=>{destroyed++;};
  };
  const t=new WebHttpTransport(start,decode);
  const response=await t.get(base,options);
  assert.equal(response.status,403);assert.equal(response.text,'');assert.equal(destroyed,1);t.close();assert.equal(destroyed,1);
});
test('web_fetch carries final URL, encoding loss and pagination across the same snapshot',async()=>{
  let count=0;
  await fixture((req,res)=>{
    count++;
    if(req.url==='/start')res.writeHead(301,{Location:'/folder/article'}).end();
    else res.writeHead(200,{'Content-Type':'text/html; charset=UTF-8'}).end(Buffer.concat([
      Buffer.from('<main><a href="doc">来源</a>'+'字'.repeat(1200)),Buffer.from([0xff]),Buffer.from('</main>')]));
  },async t=>{
    const tools=web(t),control=new RunControl();
    const initial=(await tools.execute('web_fetch',{url:base+'/start',max_chars:1000},control)).data!;
    assert.equal(initial.requested_url,base+'/start');assert.equal(initial.final_url,base+'/folder/article');
    assert.equal(initial.http_status,200);assert.equal(initial.charset,'UTF-8');assert.equal(initial.decoding_lossy,true);
    assert.equal(initial.has_more,true);assert.equal(initial.source_truncated,true);
    assert.deepEqual(initial.truncation_reasons,['decoding_lossy']);
    assert.equal((initial.links as {url:string}[])[0].url,base+'/folder/doc');
    const continued=(await tools.execute('web_fetch',{document_id:initial.document_id,offset_chars:initial.next_offset_chars},control)).data!;
    assert.equal(continued.decoding_lossy,true);assert.equal(continued.final_url,initial.final_url);
    assert.equal(continued.has_more,false);assert.equal(continued.truncated,true);assert.equal(count,2);
  });
});

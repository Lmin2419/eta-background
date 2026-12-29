import test from 'node:test';
import assert from 'node:assert/strict';
import { McpOAuthClient,oauthRedirect,OAuthPort } from '../../entry/src/main/ets/core/eta/mcp/mcpOAuth';
import { McpServerRepository } from '../../entry/src/main/ets/core/eta/mcp/mcpRepository';
import { McpUiStore } from '../../entry/src/main/ets/core/eta/mcp/mcpUiStore';
import { modernResult } from './mcpFixture';

const origin='https://issuer.example',resource='https://tools.example/mcp';
function browser(callback='correct'){
  let now=0,n=0,requests=0,link='';
  const client:McpOAuthClient=new McpOAuthClient({
    random:()=>String(++n).padStart(43,'0'),challenge:async()=> 'challenge',
    open:async url=>{
      link=url;
      const params=new URL(url).searchParams;
      const state=callback==='correct'?params.get('state'):callback;
      client.handle(oauthRedirect+'?code=example&state='+state);
    },
    json:async(url,raw,form)=>{
      if(url.startsWith('https://tools.example/.well-known/'))return JSON.stringify({resource,authorization_servers:[origin]});
      if(url===origin+'/.well-known/oauth-authorization-server')return JSON.stringify({issuer:origin,
        authorization_endpoint:origin+'/authorize',token_endpoint:origin+'/token',registration_endpoint:origin+'/register'});
      if(url===origin+'/register'){
        assert.deepEqual(JSON.parse(raw!).redirect_uris,[oauthRedirect]);return JSON.stringify({client_id:'public'});
      }
      assert.equal(url,origin+'/token');assert.ok(form);
      const fields=new URLSearchParams(raw);
      assert.equal(fields.get('resource'),resource);
      assert.equal(fields.get('grant_type'),requests?'refresh_token':'authorization_code');
      if(!requests)assert.equal(fields.get('code_verifier')?.length,43);
      return JSON.stringify({access_token:'sample'+ ++requests,refresh_token:'example'.repeat(500),token_type:'Bearer',expires_in:60});
    }
  } satisfies OAuthPort,()=>now);
  return {client,requests:()=>requests,link:()=>link,expire:()=>{now=61000;}};
}
test('F3 browser sign-in, model tool access after reopen, single refresh and clear',async()=>{
  const b=browser(),assets=new Map<string,string>();let raw='',sequence=0;
  const repo=()=>new McpServerRepository({read:async()=>raw,write:async s=>{raw=s;}},
    {get:async id=>assets.get(id)!,put:async(id,value)=>{assert.ok(value.length<=1024);assets.set(id,value);},
      remove:async id=>{assets.delete(id);}},()=>String(++sequence),b.client);
  const store=new McpUiStore(repo(),()=>({cancel(){},release(){},async exchange(wire,feed){
    assert.equal(wire.headers.Authorization,'Bearer sample1');
    const headers={'content-type':'application/json'};
    feed(JSON.stringify(modernResult(JSON.parse(wire.body).id,[{name:'read',inputSchema:{}}])),headers);
    return {status:200,headers};
  }}),()=>{});
  await store.open();store.show('add');store.draft('name','Example');store.draft('url',resource);
  await store.login();
  assert.equal(store.snapshot().notice,'added');
  assert.match(b.link(),/code_challenge_method=S256/);
  assert.doesNotMatch(b.link(),/code_verifier/);
  assert.doesNotMatch(raw+JSON.stringify(store.snapshot()),/sample1|refresh_token|access_token/);
  const restored=repo(),server=(await restored.list())[0];
  assert.equal(server.authorizationType,'oauth');assert.deepEqual(server.enabledToolNames,[]);
  assert.equal(await restored.chatToken(server),'sample1');
  b.expire();
  assert.deepEqual(await Promise.all([restored.chatToken(server),restored.chatToken(server)]),['sample2','sample2']);
  assert.equal(b.requests(),2);
  await restored.delete(server.id);assert.equal(assets.size,0);
});
test('F3 mismatched or duplicate state and HTTP endpoints never exchange a code',async()=>{
  for(const value of ['other','wrong&state=duplicate']){
    const b=browser(value);await assert.rejects(b.client.authorize(resource,'demo'));
    await assert.rejects(b.client.authorize('http://tools.example/mcp'));assert.equal(b.requests(),0);
  }
});

test('explicit scope is sent once, survives refresh, and opening server settings does not renew access',async()=>{
  const b=browser(),assets=new Map<string,string>();let raw='',sequence=0;
  const repo=new McpServerRepository({read:async()=>raw,write:async value=>{raw=value;}},
    {get:async id=>assets.get(id)!,put:async(id,value)=>{assets.set(id,value);},
      remove:async id=>{assets.delete(id);}},()=>String(++sequence),b.client);
  const stages:boolean[]=[];
  const store=new McpUiStore(repo,()=>({cancel(){},release(){},async exchange(wire,feed){
    const headers={'content-type':'application/json'};
    feed(JSON.stringify(modernResult(JSON.parse(wire.body).id,[])),headers);
    return {status:200,headers};
  }}),()=>{if(store.snapshot().working)stages.push(!!store.snapshot().waitingBrowser);},()=>0);
  await store.open();store.show('add');store.draft('name','Example');store.draft('url',resource);
  await store.login('public-native','read  list read');
  assert.deepEqual(stages.slice(0,2),[false,true]);
  assert.equal(new URL(b.link()).searchParams.get('scope'),'read list');
  const server=(await repo.list())[0];
  b.expire();
  await store.open(server.id);
  assert.equal(b.requests(),1);
  assert.deepEqual(store.snapshot().authorization,[{id:server.id,reauth:false,scope:'read list'}]);
  assert.doesNotMatch(raw+JSON.stringify(store.snapshot()),/sample1|refresh_token|access_token/);
  assert.equal(await repo.chatToken(server),'sample2');
  assert.equal((await repo.authorizationStatus([server],0))[0].scope,'read list');
  assets.clear();
  assert.deepEqual(await repo.authorizationStatus([server],0),[{id:server.id,reauth:true,scope:''}]);
});
test('scope is validated before opening the system browser',async()=>{
  for(const value of ['read\nwrite','one"two','one\\two']){
    const b=browser();
    await assert.rejects(b.client.authorize(resource,'public-native',value));
    assert.equal(b.link(),'');assert.equal(b.requests(),0);
  }
});

test('only an unauthenticated HTTPS 401 with a Bearer challenge offers the browser, without opening it',async()=>{
 for(const [status,challenge,mode,detected] of [
  [401,'Bearer','none',true],[401,'Basic realm="a,b", bEaReR scope="read"','none',true],
  [403,'Bearer','none',false],[401,'Basic realm="a,Bearer example"','none',false],
  [401,'Basic realm="ok", Bearer = other','none',false],[401,'Bearer','bearer',false],
  [401,'','none',false]
 ] as const){
  const b=browser();
  const repo=new McpServerRepository({read:async()=>'',write:async()=>{assert.fail();}},
    {get:async()=>'',put:async()=>{assert.fail();},remove:async()=>{assert.fail();}},()=>'',b.client);
  const store=new McpUiStore(repo,()=>({cancel(){},release(){},async exchange(){
    return {status,headers:{'WWW-Authenticate':challenge}};
  }}),()=>{});
  await store.open();store.show('add');store.stageAdd({name:'Example',url:resource,token:mode==='bearer'?'example':''});
  await store.add(mode);
  assert.equal(store.snapshot().notice,detected?'oauth_detected':'connection_failed',challenge);
  assert.equal(store.snapshot().modal,'add');
  assert.equal(b.link(),'');
 }
});

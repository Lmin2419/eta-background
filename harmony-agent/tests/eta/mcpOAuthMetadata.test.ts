// Ported from agent/mcp/McpOAuthClientTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {McpOAuthClient,oauthRedirect} from '../../entry/src/main/ets/core/eta/mcp/mcpOAuth';

// In-process metadata and native callback fixture. No browser, listener or network.
const site='https://auth.example.test',issuer=site+'/tenant1',host='https://api.example.test',resource=host+'/backend/api/v1/mcp';
const discovery=[host+'/.well-known/oauth-protected-resource/backend/api/v1/mcp',host+'/.well-known/oauth-protected-resource',
  site+'/.well-known/oauth-authorization-server/tenant1',site+'/.well-known/openid-configuration/tenant1',
  issuer+'/.well-known/openid-configuration'];
function fixture(metadata:Record<string,unknown>={},includeIssuer=true){
  let openings=0,exchanges=0;
  const visited:string[]=[];
  const client:McpOAuthClient=new McpOAuthClient({
    random:()=> 's'.repeat(43),challenge:async()=> 'synthetic-proof',
    open:async url=>{
      openings++;
      const params=new URL(url).searchParams;
      assert.equal(params.get('code_challenge_method'),'S256');
      assert.equal(params.get('redirect_uri'),oauthRedirect);
      assert.equal(params.get('resource'),resource);
      assert.equal(params.get('client_id'),'example-public-client');
      const callback=new URL(oauthRedirect);
      callback.searchParams.set('state',params.get('state')!);
      callback.searchParams.set('code','synthetic-callback');
      if(includeIssuer)callback.searchParams.set('iss',issuer);
      client.handle(callback.toString());
    },
    json:async url=>{
      if(url===site+'/token'){
        exchanges++;return JSON.stringify({access_token:'synthetic-response',token_type:'Bearer'});
      }
      visited.push(url);
      if(url===discovery[1])return JSON.stringify({resource,authorization_servers:[issuer]});
      if(url===discovery[4])return JSON.stringify({issuer,authorization_endpoint:site+'/authorize',token_endpoint:site+'/token',
        code_challenge_methods_supported:['S256'],authorization_response_iss_parameter_supported:true,
        token_endpoint_auth_methods_supported:['none'],...metadata});
      throw Error('unavailable fixture metadata');
    }
  });
  return {client,visited,begin:()=>client.authorize(resource,'example-public-client'),openings:()=>openings,exchanges:()=>exchanges};
}
test('discoveryUrlsAndSecurityChecksFollowMcpSpec',async()=>{
  const f=fixture();
  assert.equal((await f.begin()).issuer,issuer);
  assert.deepEqual(f.visited,discovery);assert.equal(f.openings(),1);assert.equal(f.exchanges(),1);
  await assert.rejects(f.client.authorize('http://example.test/mcp','example-public-client'));
  assert.deepEqual(f.visited,discovery);
});
test('rejectsServerWithoutPkceS256Support',async()=>{
  const f=fixture({code_challenge_methods_supported:['plain']});
  await assert.rejects(f.begin(),/MCP_OAUTH_FAILED/);assert.equal(f.openings(),0);assert.equal(f.exchanges(),0);
});
test('native callback enforces required issuer for RFC 9207',async()=>{
  const f=fixture({},false);
  await assert.rejects(f.begin(),/MCP_OAUTH_FAILED/);
  assert.equal(f.openings(),1);assert.equal(f.exchanges(),0);
  const optional=fixture({authorization_response_iss_parameter_supported:false},false);
  assert.equal((await optional.begin()).issuer,issuer);
});
test('public native app does not open unsupported confidential flows',async()=>{
  const f=fixture({token_endpoint_auth_methods_supported:['client_secret_basic']});
  await assert.rejects(f.begin(),/MCP_OAUTH_FAILED/);
  assert.equal(f.openings(),0);assert.equal(f.exchanges(),0);
});

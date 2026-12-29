import test from 'node:test';
import {setImmediate as flush} from 'node:timers/promises';
import {DeskPeer} from './deskPeer';
import assert from 'node:assert/strict';
import {desktopPair} from '../../../entry/src/main/ets/core/pang/desktop/desktopSocket';
import {manualPair} from '../../../entry/src/main/ets/core/pang/desktop/manualPair';

const pin='a'.repeat(43), token='fixture-value+sample/=';
test('typed pair uses exactly the same authority, mandatory pin and secret as a genuine pxp code',()=>{
  for(const authority of ['desk.example.test','127.0.0.1:9443','desk.example.test:443']){
    const result=manualPair(' https://'+authority+'/ ',pin+'\n',' '+token+'\n');
    assert.equal(result.error,'');
    const parsed=desktopPair(result.code);
    assert.ok(parsed);
    assert.equal(parsed.address.authority,authority.replace(/:443$/,''));
    assert.equal(parsed.address.pin,pin);
    assert.equal(parsed.token,token);
    assert.deepEqual(parsed,desktopPair('pxp://'+authority+'?token='+encodeURIComponent(token)+'&pin='+pin));
  }
});
test('incomplete or malformed fields never become a saved pairing or the empty forget command',()=>{
  for(const address of ['','http://desk.example.test','https://desk.example.test:0','https://desk.example.test:99999',
    'https://desk.example.test/a','https://desk.example.test?query=1','https://desk.example.test#section',
    'https://user@desk.example.test','https://desk..test','https://desk.test\n.example'])
    assert.deepEqual(manualPair(address,pin,token),{code:'',error:'address'});
  for(const v of ['',pin+'a',pin.slice(0,42),pin.slice(0,42)+'!'])
    assert.deepEqual(manualPair('https://desk.example.test',v,token),{code:'',error:'pin'});
  for(const v of ['',' ','fixture\nvalue','fixture&key=value'])
    assert.deepEqual(manualPair('https://desk.example.test',pin,v),{code:'',error:'token'});
});

test('manual pairing connects, reopens without a secret in the displayed snapshot and forgets explicitly',async t=>{
  const peer=new DeskPeer(),client=peer.client;
  t.after(()=>client.stop());
  const result=manualPair('https://desk.example.test:9443',pin,token);
  assert.ok(result.code);
  assert.equal(await client.pair(result.code),true);
  await flush();
  assert.equal(client.online,true);
  assert.equal(client.snapshot().address,'desk.example.test:9443');
  assert.equal(client.snapshot().rows[0].title,'test');
  assert.equal(JSON.stringify(client.snapshot()).includes(token),false);
  assert.equal(JSON.stringify(client.snapshot()).includes(pin),false);
  client.stop();
  client.reconnect();
  assert.equal(client.snapshot().loading,true);
  await flush();
  assert.equal(client.snapshot().loading,false);
  assert.equal(client.online,true);
  assert.equal(peer.all('sessions.list').length,2);
  assert.equal(await client.pair(''),true);
  client.reconnect();
  assert.equal(client.snapshot().loading,true);
  await flush();
  assert.equal(client.snapshot().loading,false);
  assert.equal(client.snapshot().address,'');
  assert.equal(client.online,false);
  assert.equal(peer.all('sessions.list').length,2);
});

test('stored pairing can reconnect only to the saved authority and pin and never copies the secret into settings',async t=>{
 const peer=new DeskPeer(),client=peer.client;
 t.after(()=>client.stop());
 const address='desk.example.test:9443',code=manualPair('https://'+address,pin,token).code;
 assert.equal(await client.pair(code),true);await flush();
 assert.equal(await client.pairingPin(address),pin);
 assert.equal(await client.pairingPin('other.example.test'),'');
 assert.equal(await client.reconnectSaved('other.example.test',pin),false);
 assert.equal(await client.reconnectSaved(address,'b'.repeat(43)),false);
 assert.equal(await client.reconnectSaved(address,''),false);
 assert.equal(peer.all('sessions.list').length,1);
 assert.equal(await client.reconnectSaved(address,pin),true);
 await flush();
 assert.equal(peer.all('sessions.list').length,2);
 assert.equal(JSON.stringify(client.snapshot()).includes(token),false);
 await client.pair('');
 assert.equal(await client.pairingPin(address),'');
 assert.equal(await client.reconnectSaved(address,pin),false);
});

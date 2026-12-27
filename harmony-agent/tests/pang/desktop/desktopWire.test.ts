// Ported from app/src/test/kotlin/io/github/mangi/eta/agent/remote/{DesktopBridgePairing,DesktopReconnect37}Test.kt @ bc97071
import assert from 'node:assert/strict';
import test from 'node:test';
import {createHash,randomBytes} from 'node:crypto';
import {DesktopCodec, DesktopSocket, desktopPair} from '../../../entry/src/main/ets/core/pang/desktop/desktopSocket';
import {mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

const pin='A'.repeat(43),code='pxp://desk.example:8443?pin='+pin+'&token=fixture';
const codec:DesktopCodec={random:randomBytes,sha1:async b=>createHash('sha1').update(b).digest(),encode:s=>Buffer.from(s),
  decode:b=>new TextDecoder('utf8',{fatal:true}).decode(b),base64:b=>Buffer.from(b).toString('base64')};
test('only complete pin pairs are accepted and header injection is rejected',()=>{
  const pair=desktopPair(' '+code+' ');
  assert.deepEqual(pair?.address,{host:'desk.example',port:8443,authority:'desk.example:8443',pin});
  assert.equal(pair?.token,'fixture');
  for(const bad of [code.replace('pxp:','http:'),code.replace(pin,'A'),code.replace('desk','user@desk'),code.replace('8443','0'),code.replace('8443','65536'),
    code.replace('fixture',''),code+'%0D%0Atest',code+'&token=extra',code+'#fragment',code.replace('pin=', 'foo=')])assert.equal(desktopPair(bad),null);
});
test('pin mismatch and a late TLS handshake after close send zero bytes',async()=>{
  for(const closing of [true,false]){
    let writes=0,failure='';
    const wire=new DesktopSocket({open:async address=>closing?address.pin:'Z'.repeat(43),
      write:async()=>{writes++;},close(){}},codec,()=>assert.fail(),()=>assert.fail(),reason=>{failure=reason;});
    const pending=wire.connect(desktopPair(code)!);
    if(closing)wire.close();
    await pending;
    assert.equal(writes,0);
    assert.equal(failure,closing?'':'certificate');
  }
});
test('upgrade validates the response challenge and rejects redirects and unauthorized responses',async()=>{
  for(const status of ['101 Switching Protocols','302 Found','401 Unauthorized']){
    let receive:(data:Uint8Array)=>void=()=>assert.fail(),failure='';
    const wire=new DesktopSocket({open:async (address,onData)=>{receive=onData;return address.pin;},write:async()=>{},close(){}},
      codec,()=>assert.fail(),()=>assert.fail(),reason=>{failure=reason;});
    await wire.connect(desktopPair(code)!);
    receive(Buffer.from('HTTP/1.1 '+status+'\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: invalid\r\n\r\n'));
    assert.equal(failure,status.startsWith('401')?'auth':'protocol');
  }
});
test('history joins overlapping pages without duplicates and keeps tools, reasoning and image references',()=>{
  const rows=Array.from({length:5000},(_,seq)=>({seq,k:'user',text:'example'}));
  const all=mergeDesktopMessages(mergeDesktopMessages([],rows.slice(2500)),rows.slice(0,2600));
  assert.deepEqual(all.map(m=>m.seq),rows.map(m=>m.seq));
  const item=mergeDesktopMessages([],[{seq:1,k:'assistant',blocks:[{type:'reasoning',text:'why'},{type:'tool',name:'fixture',args:{a:1}},
    {type:'text',text:'answer'}],imageRefs:[{attachmentId:'img'}]}])[0];
  assert.equal(item.text,'answer');assert.match(item.detail,/why\nfixture/);assert.equal(item.images.length,1);
});

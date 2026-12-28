import assert from 'node:assert/strict';
import test from 'node:test';
import {createHash,randomBytes,randomUUID} from 'node:crypto';
import {setImmediate as flush} from 'node:timers/promises';
import {DesktopClient,DesktopPorts} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

const code='pxp://fixture.invalid?pin='+'A'.repeat(43)+'&token=synthetic';
function fixture(failure:'save'|'verify'|'handshake'|'frame'){
  let writes=0,closed=0;
  let receive:(bytes:Uint8Array)=>void=()=>assert.fail('missing receive callback');
  const ports:DesktopPorts={
    uuid:randomUUID,read:async()=>'',clear:async()=>{},
    save:async()=>{if(failure==='save')throw Error('asset unavailable');},
    codec:{
      random:size=>{
        if(size===4&&failure==='frame')throw Error('platform service unavailable');
        return randomBytes(size);
      },
      async sha1(data){
        if(failure==='handshake')throw Error('platform service unavailable');
        return createHash('sha1').update(data).digest();
      },
      encode:s=>Buffer.from(s),decode:b=>Buffer.from(b).toString(),base64:b=>Buffer.from(b).toString('base64')
    },
    tls:()=>({
      async open(address,onData){
        if(failure==='verify')throw Error('certificate');
        receive=onData;return address.pin;
      },
      async write(bytes){
        writes++;
        const request=Buffer.from(bytes).toString();
        const key=/Sec-WebSocket-Key: (.*)\r/.exec(request)?.[1];
        assert.ok(key);
        const accept=createHash('sha1').update(key+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
        receive(Buffer.from('HTTP/1.1 101 OK\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: '+accept+'\r\n\r\n'));
      },
      close(){closed++;}
    })
  };
  return {client:new DesktopClient(ports),writes:()=>writes,closed:()=>closed};
}

for(const stage of ['save','verify','handshake','frame'] as const){
  test('desktop platform '+stage+' failure closes pending work without sending a fallback frame',async t=>{
    const deadlines=t.mock.method(globalThis,'setTimeout');
    const f=fixture(stage);
    t.after(()=>f.client.stop());
    assert.equal(await f.client.pair(code),stage!=='save');
    await flush();
    const state=f.client.snapshot();
    assert.equal(state.loading,false);
    assert.equal(state.pending,false);
    assert.equal(state.online,false);
    assert.equal(state.connecting,false);
    assert.equal(state.error,stage==='save'?'storage':stage==='verify'?'certificate':'network');
    assert.equal(f.writes(),stage==='frame'?1:0);
    assert.equal(f.closed(),stage==='save'?0:1);
    assert.equal(JSON.stringify(state).includes('synthetic'),false);
    assert.equal(deadlines.mock.calls.some(call=>Number(call.arguments[1])===60_000),false);
  });
}

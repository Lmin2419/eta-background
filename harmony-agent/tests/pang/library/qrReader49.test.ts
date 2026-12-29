// Android CharacterQr.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { offlineQr,qrLayout } from '../../../entry/src/main/ets/core/eta/offlineQr';
import { decodeQrGrid,readQrLuma,qrSampleSize } from '../../../entry/src/main/ets/core/eta/offlineQrReader';

test('Character reader checks parity and round trips M-level byte symbols for every version without clipping',()=>{
  for(let v=1;v<=40;v++){
    const text='a'.repeat(qrLayout(v).data-(v<10?2:3));
    const symbol=offlineQr(text)!;
    assert.equal(symbol.side,v*4+17);assert.equal(decodeQrGrid(symbol),text);
    symbol.modules[symbol.modules.length-1]^=1;
    assert.equal(decodeQrGrid(symbol),null);
  }
});
test('Clean exports and dialog screenshots read back even above 512 characters and at non-integer scale',()=>{
  const text='etax://character/v1#'+'a'.repeat(900);
  const symbol=offlineQr(text)!,n=symbol.side;
  for(const scale of [5,1,3.55]){
    const side=Math.ceil(n*scale),w=side+64,h=w+128;
    const image=new Uint8Array(w*h).fill(255);
    for(let y=0;y<side;y++){
      for(let x=0;x<side;x++){
        const module=symbol.modules[Math.floor(y*n/side)*n+Math.floor(x*n/side)];
        image[(y+56)*w+32+x]=module?0:255;
      }
    }
    assert.equal(readQrLuma(image,w,h),text);
    image.fill(0,0,9*w);image.fill(0,(h-8)*w);
    assert.equal(readQrLuma(image,w,h),text);
    assert.equal(readQrLuma(image.reverse(),w,h),text);
  }
});
test('Image decode respects Android native sampling bounds and rejects malformed dimensions and blank screenshots',()=>{
  assert.equal(qrSampleSize(8000,8000),8);
  assert.equal(qrSampleSize(8000,8001),0);assert.equal(qrSampleSize(0,500),0);
  assert.equal(qrSampleSize(3000,1000),2);assert.equal(qrSampleSize(2000,1000),1);
  assert.equal(readQrLuma(new Uint8Array(99),10,10),null);
  assert.equal(readQrLuma(new Uint8Array(200*200),200,200),null);
  assert.equal(readQrLuma(new Uint8Array(200*200).fill(255),200,200),null);
  assert.equal(decodeQrGrid({side:20,modules:new Uint8Array(400)}),null);
});

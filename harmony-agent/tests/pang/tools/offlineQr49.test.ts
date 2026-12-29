import assert from 'node:assert/strict';
import test from 'node:test';
import {createHash} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {offlineQr,qrFunctionModules,qrLayout} from '../../../entry/src/main/ets/core/eta/offlineQr';
test('QR M is bit-identical to an independent Model 2 encoder for the same mask, including beyond ArkUI 512',()=>{
  // ISO byte-mode golden symbols from python-qrcode 8.2, forced masks 0–7, margin excluded.
  const vectors=JSON.parse(readFileSync('tests/eta/support/qrM49.json','utf8')) as {n:number;side:number;symbols:string[]}[];
  for(const v of vectors){
    const qr=offlineQr('x'.repeat(v.n))!;
    assert.equal(qr.side,v.side);
    assert.ok(v.symbols.includes(createHash('sha256').update(qr.modules).digest('hex')));
  }
  assert.equal(offlineQr('x'.repeat(2332)),null);
  assert.equal(offlineQr(''),null);
});
test('each QR version has room for exactly its data and correction blocks',()=>{
  for(let version=1;version<=40;version++){
    const layout=qrLayout(version);
    const modules=qrFunctionModules(version);
    const bits=modules.filter(p=>!p).length;
    assert.equal(Math.floor(bits/8),layout.data+layout.ecc*layout.blocks);
  }
});

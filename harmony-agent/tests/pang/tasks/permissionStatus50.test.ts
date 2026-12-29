import test from 'node:test';
import assert from 'node:assert/strict';
import { permissionStatus,microphoneAction } from '../../../entry/src/main/ets/core/pang/shell/permissionStatus';

test('Permission summaries distinguish unknown, denied and granted without writing or requesting access',()=>{
  const fail=():never=>{throw Error('unavailable');};
  assert.deepEqual(permissionStatus(()=>true,()=>0),{notifications:'allowed',microphone:'allowed',missing:0});
  assert.deepEqual(permissionStatus(()=>false,()=>-1),{notifications:'denied',microphone:'denied',missing:2});
  assert.deepEqual(permissionStatus(fail,()=>0),{notifications:'unknown',microphone:'allowed',missing:-1});
  assert.deepEqual(permissionStatus(()=>false,fail),{notifications:'denied',microphone:'unknown',missing:-1});
  assert.deepEqual(permissionStatus(()=>null as unknown as boolean,()=>undefined as unknown as number),
    {notifications:'unknown',microphone:'unknown',missing:-1});
  assert.equal(permissionStatus(()=>true,()=>-1).missing,1);
});
test('Explicit microphone request and second tap after a refusal are separate actions; missing responses never count as consent',async()=>{
  const actions:string[]=[];
  const request=async()=>{actions.push('request');return [-1];};
  const settings=async()=>{actions.push('settings');return [0];};
  assert.equal(await microphoneAction(false,request,settings),'denied');
  assert.deepEqual(actions,['request']);
  assert.equal(await microphoneAction(true,request,settings),'allowed');
  assert.deepEqual(actions,['request','settings']);
  for(const result of [[],[0,0],[12],undefined as unknown as number[]]){
    assert.equal(await microphoneAction(false,async()=>result,settings),'unknown');
  }
  await assert.rejects(microphoneAction(false,async()=>{throw Error('unavailable');},settings),/unavailable/);
  assert.deepEqual(actions,['request','settings']);
});

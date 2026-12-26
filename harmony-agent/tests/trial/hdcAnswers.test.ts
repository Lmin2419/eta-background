import test from 'node:test';
import assert from 'node:assert/strict';
import { connectAccepted, trustAnswer, withoutAddresses } from '../../entry/src/main/ets/core/trial/hdcAnswers';

test('the client library says "Connect OK", which must count as connected', () => {
  assert.equal(connectAccepted('Connect OK'), true);
  assert.equal(connectAccepted('[Info]Target is connected, repeat operation'), true);
  assert.equal(connectAccepted('[Fail]Connect failed'), false);
  assert.equal(connectAccepted('[Fail]CreateConnect failed'), false);
  assert.equal(connectAccepted(''), false);
});
test('identity answers separate waiting, denied and lost', () => {
  assert.equal(trustAnswer('uid=2000(shell) gid=2000(shell)'), 'trusted');
  assert.equal(trustAnswer('[Fail][E000002]:The device unauthorized.\r\nThis server\'s public key is not set.'), 'waiting');
  assert.equal(trustAnswer('[Fail][E000004]:The communication channel is being established.'), 'waiting');
  assert.equal(trustAnswer('[Fail][E000003]:The device unauthorized.\r\nThe user denied the access for the device.'), 'denied');
  assert.equal(trustAnswer('[Fail][E001005] Device not found or connected'), 'lost');
});
test('addresses never reach the report', () => {
  assert.equal(withoutAddresses('cannot reach 10.0.0.8:43210\r\n now'), 'cannot reach [地址] now');
});

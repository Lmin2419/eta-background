import test from 'node:test';
import assert from 'node:assert/strict';
import { availableProviderProtocols } from '../../../entry/src/main/ets/core/pang/model/providerProtocolOptions';

test('all four existing actual protocols are available in the custom form without separate entries',()=>{
  assert.deepEqual(availableProviderProtocols(false,'chat_completions').map(p=>p.id),['anthropic','responses','chat_completions','gemini']);
  assert.deepEqual(availableProviderProtocols(true,'responses').map(p=>p.id),['anthropic','responses','chat_completions']);
  assert.deepEqual(availableProviderProtocols(true,'gemini').map(p=>p.id),['gemini']);
});

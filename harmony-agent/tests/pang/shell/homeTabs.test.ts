import test from 'node:test';
import assert from 'node:assert/strict';
import { pangDisplayTabs } from '../../../entry/src/main/ets/core/pang/shell/homeTabs';
test('original four PANG tabs require a real desktop route and preserved real gallery entry',()=>{
  assert.deepEqual(pangDisplayTabs(true,true),['chat','projects','desktop','tasks']);
  for(const [desktop,gallery] of [[false,false],[true,false],[false,true]]){
    assert.deepEqual(pangDisplayTabs(desktop,gallery),['chat','projects','gallery','tasks']);
  }
});

// Preserve every approved interaction in the original local preview while
// exercising the status below the fold. No device action changes are allowed.
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {readFileSync} from 'node:fs';
import test from 'node:test';

test('the additional preview scroll leaves all 36 reviewed steps byte-for-byte intact',()=>{
  const file=readFileSync('tests/ui/25-pang-trial.json','utf8');
  const lines=file.split('\n');
  assert.deepEqual(JSON.parse(file).steps.slice(25,27),[
    {swipe:{direction:'up',distance:0.21,duration:0.5},only:'preview'},
    {waitFor:{id:'pang-trial-back',enabled:true},only:'preview'}
  ]);
  const previous=lines.slice(0,26).concat(lines.slice(28)).join('\n');
  assert.equal(createHash('sha256').update(previous).digest('hex'),
    '4d32dd746f07de56907da48f1c8e6b2982f401ab779f48f69d2a2db8ce93bd7d');
});

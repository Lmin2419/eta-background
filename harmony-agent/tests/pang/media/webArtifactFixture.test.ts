import test from 'node:test';
import assert from 'node:assert/strict';
import {previewReplyChunks} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {webArtifact} from '../../../entry/src/main/ets/core/pang/media/webArtifact';

test('web preview commands are exact and only match the final user message',()=>{
  const ordinary=previewReplyChunks('{}');
  for(const command of ['page-card-47','drawing-card-47']){
    for(const content of [command,[{type:'text',text:command}]]){
      const body=JSON.stringify({messages:[{role:'user',content}]});
      const chunks=previewReplyChunks(body);
      const type=command==='page-card-47'?'html':'svg';
      assert.equal(webArtifact(type,chunks[0].slice(type.length+4)),null);
      const value=chunks.join('').slice(type.length+4,-4);
      assert.equal(webArtifact(type,value)?.kind,type);
    }
    assert.deepEqual(previewReplyChunks(JSON.stringify({messages:[{role:'assistant',content:command}]})),ordinary);
    assert.deepEqual(previewReplyChunks(JSON.stringify({messages:[{role:'user',content:command},{role:'user',content:'other'}]})),ordinary);
    assert.deepEqual(previewReplyChunks(JSON.stringify({messages:[{role:'user',content:command+' suffix'}]})),ordinary);
  }
});

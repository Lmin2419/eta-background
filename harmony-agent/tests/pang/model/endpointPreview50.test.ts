import test from 'node:test';
import assert from 'node:assert/strict';
import { previewInferenceUrl } from '../../../entry/src/main/ets/core/pang/model/endpointPreview';
import { editModelAddress, emptyModelDraft } from '../../../entry/src/main/ets/core/modelForm';
import { modelEndpoint } from '../../../entry/src/main/ets/core/model';

test('provider preview follows the normalized protocol path, including model and Vertex deployment placeholders',()=>{
  const baseUrl='https://provider.example/v1/';
  assert.equal(previewInferenceUrl({baseUrl}),baseUrl+'chat/completions');
  assert.equal(previewInferenceUrl({baseUrl:baseUrl+'chat/completions'}),baseUrl+'chat/completions');
  assert.equal(previewInferenceUrl({baseUrl,protocol:'responses'}),baseUrl+'responses');
  assert.equal(previewInferenceUrl({baseUrl,protocol:'anthropic'}),baseUrl+'messages');
  assert.equal(previewInferenceUrl({baseUrl,protocol:'gemini'}),baseUrl+'interactions');
  assert.equal(previewInferenceUrl({baseUrl,protocol:'gemini',geminiGenerateContent:true}),baseUrl+'models/{model}:streamGenerateContent?alt=sse');
  assert.equal(previewInferenceUrl({baseUrl:'https://aiplatform.googleapis.com',protocol:'gemini',geminiVertex:true,vertexProject:'demo-project',vertexLocation:'global'}),
    'https://aiplatform.googleapis.com/v1beta1/projects/demo-project/locations/global/publishers/google/models/{model}:streamGenerateContent?alt=sse');
});
test('invalid, empty, query-bearing and credential-bearing addresses produce no duplicate hint, HTTP preview cannot authorize a request',()=>{
  for(const baseUrl of ['','https://','bad','https://user@private.invalid','https://provider.example/key?secret=x','https://provider.example/#secret','https://provider.example:99999']){
    assert.equal(previewInferenceUrl({baseUrl}),'');
  }
  const draft={...emptyModelDraft(),baseUrl:'http://localhost:8000/v1',apiKey:'unrelated',extraHeaders:{'X-Private':'private'}};
  assert.equal(previewInferenceUrl(draft),'http://localhost:8000/v1/chat/completions');
  assert.throws(()=>modelEndpoint(draft),/HTTPS/);
  const cleared=editModelAddress(draft,'');
  assert.equal(previewInferenceUrl(cleared),'');
  assert.equal(cleared.apiKey,'');
  assert.deepEqual(cleared.extraHeaders,{});
});

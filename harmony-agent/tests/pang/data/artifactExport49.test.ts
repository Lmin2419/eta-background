import assert from 'node:assert/strict';
import test from 'node:test';
import { artifactBar,exportKind,validateCapture } from '../../../entry/src/main/ets/core/pang/data/artifactExport49';
import { ReplyArtifact } from '../../../entry/src/main/ets/core/pang/data/artifactHistory49';
function card(kind:string,body=''):ReplyArtifact{return {kind,body,title:'',complete:true};}
test('export follows Android format detection and never treats a quoted tab as a delimiter',()=>{
  for(const kind of ['svg','html'])assert.equal(exportKind(card(kind)).extension,kind);
  assert.deepEqual(exportKind(card('chart')),{extension:'png',mime:'image/png'});
  for(const line of ['"a\tb",b','a,b\nA\tB','\n\r\n"left\t""middle",right']){
    assert.deepEqual(exportKind(card('csv',line)),{mime:'text/csv',extension:'csv'});
  }
  for(const line of ['\tname\t','\n\r\n"first"\t"last"','\n"left\t""middle"\tright']){
    assert.deepEqual(exportKind(card('csv',line)),{mime:'text/tab-separated-values',extension:'tsv'});
  }
  assert.throws(()=>exportKind(card('unsupported')));
  assert.throws(()=>exportKind({...card('svg'),complete:false}));
});
test('chart capture respects original graphics layer area including both endpoints',()=>{
  validateCapture(1,1);validateCapture(4000,3000);
  for(const dims of [[NaN,4],[2,0],[0,1],[4001,3000],[1,12000001]])assert.throws(()=>validateCapture(dims[0],dims[1]));
});

test('WebArtifactBar stacks only below 300dp of content or above 130% and scales large labels independently',()=>{
  assert.equal(artifactBar(324,1.3).stack,false);
  assert.equal(artifactBar(323,1).stack,true);
  assert.equal(artifactBar(380,1.31).stack,true);
  assert.deepEqual(artifactBar(250,1),{stack:true,title:'17fp',version:'13fp',button:'16fp',minimum:44,titleRise:0});
  assert.deepEqual(artifactBar(250,2),{stack:true,title:'29vp',version:'25vp',button:'28vp',minimum:53,titleRise:2});
  assert.deepEqual(artifactBar(900,2),artifactBar(250,2));
});

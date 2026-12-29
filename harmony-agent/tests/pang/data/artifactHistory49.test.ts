import test from 'node:test';
import assert from 'node:assert/strict';
import { AgentChatMessageUi } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { completedWindow,revisionGroups,replyArtifact,cardVersions } from '../../../entry/src/main/ets/core/pang/data/artifactHistory49';
const user=(content='revise'):AgentChatMessageUi=>({id:'u',kind:'user',content,images:[],isEdited:false});
const answer=(id:string,content:string,isStreaming=false):AgentChatMessageUi=>({id,kind:'assistant',content,isStreaming} as AgentChatMessageUi);
const page=(title='demo',body='v1')=>'~~~html\r\n<html><title>'+title+'</title>'+body+'</html>\r\n~~~';
test('artifact formats validate complete bodies without rewriting tabular edge cells',()=>{
  const table='\tx\t\r\n'.repeat(9);
  assert.equal(replyArtifact('tsv',table,false)?.body,table);
  assert.equal(replyArtifact('csv',table,false)?.title,'\tx\t');
  assert.equal(replyArtifact('csv','a,b\n'.repeat(8),false),null);
  assert.equal(replyArtifact('csv','a,b',true)?.complete,false);
  assert.equal(replyArtifact('html','<html>',false),null);
  assert.equal(replyArtifact('svg','<svgx></svg>',false),null);
  assert.equal(replyArtifact('html','x'.repeat(320001),true),null);
  assert.equal(replyArtifact('chart','{"kind":',true)?.complete,false);
  assert.equal(replyArtifact('chart','{"kind":"bar","data":[["Mon",24]]}',false)?.chart?.points.length,1);
  assert.equal(replyArtifact('xml','<svg></svg>',true),null);
});
test('revision prompt, title and type are required and previous disclosure applies only to the original fence',()=>{
  const a=answer('a',page()),b=answer('b',page('demo','v2'));
  const groups=revisionGroups([a,user('请调整一点'),b]);
  assert.equal(groups.get('a')?.superseded,true);
  assert.deepEqual(groups.get('b')?.items.map(v=>v.body),['<html><title>demo</title>v1</html>','<html><title>demo</title>v2</html>']);
  assert.equal(cardVersions(groups.get('a')!.items[0],groups.get('b')).items.length,1);
  for(const value of [page('other'),page()+'\n'+page(),page()+'\n```',' '+page(),'~~~svg\n<svg></svg>\n~~~']){
    assert.equal(revisionGroups([a,user(),answer('b',value)]).size,0);
  }
  assert.equal(revisionGroups([a,user('independent request'),b]).size,0);
  assert.equal(revisionGroups([a,user('x'.repeat(160)+'修改'),b]).size,0);
  assert.equal(revisionGroups([a,user('make it red'),answer('2',page(''))]).size,2);
  assert.equal(revisionGroups([a,user(),answer('partial',page(),true)]).size,0);
});
test('completed window keeps raw event boundaries, reuses stable rows and never reads unfinished content',()=>{
  const first=answer('a',page()),partial=answer('b','',true);
  Object.defineProperty(partial,'content',{get(){throw new Error('stream body was read');}});
  const window=completedWindow([first,partial]);
  assert.equal(completedWindow([first,partial],window),window);
  assert.deepEqual(completedWindow([first,...Array(120).fill(partial)],window),[]);
  assert.equal(revisionGroups([first,partial]).size,0);
});
test('only Android’s last eight adjacent changes appear on the latest card, earlier source remains readable',()=>{
  const rows:AgentChatMessageUi[]=[];
  for(let n=0;n<10;n++)rows.push(user(),answer(String(n),page('demo',String(n))));
  const result=revisionGroups(rows);
  assert.equal(result.get('9')?.items.length,8);
  assert.ok(result.get('9')?.items[0].body.endsWith('2</html>'));
  assert.equal(result.get('8')?.items.length,1);
  assert.ok(result.get('0')?.superseded);
});

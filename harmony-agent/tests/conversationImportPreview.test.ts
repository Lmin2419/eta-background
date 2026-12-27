import test from 'node:test';
import assert from 'node:assert/strict';
import { previewSelectedConversationJson } from '../entry/src/main/ets/core/import/conversationPreview';
import { exceedsLocalJsonByteLimit, parseBoundedLocalJson } from '../entry/src/main/ets/core/import/boundedLocalJson';
const preview = (value: unknown, source: 'chatgpt' | 'claude' | 'pang') => previewSelectedConversationJson(JSON.stringify(value), source);
const node = (id:string,parent:string|null,role:string,parts:unknown[]) => ({id,parent,message:{author:{role},content:{content_type:'text',parts}}});
test('ChatGPT follows selected ancestry, ignores sibling, system and non-text content',()=>{
  const value=[{id:'example',title:'Synthetic conversation',current_node:'reply',mapping:{
    root:{id:'root',parent:null,message:null}, hidden:node('hidden','root','system',['never enter context']),
    turn:node('turn','hidden','user',['Synthetic question',{kind:'attachment',url:'ignore'}]),
    reply:node('reply','turn','assistant',['Synthetic answer','Second line']), sibling:node('sibling','turn','assistant',['other branch'])}}];
  const r=preview(value,'chatgpt');assert.deepEqual(r.conversations[0].messages.map(m=>[m.role,m.text]),[['user','Synthetic question'],['assistant','Synthetic answer\nSecond line']]);
  assert.equal(r.conversations[0].candidateId,'preview-1'); assert.equal(r.counts.omitted,3);
});
test('reject ChatGPT graph cycle, broken edge, unknown source and duplicate conversation',()=>{
  const make=()=>[{id:'one',title:'Example',current_node:'a',mapping:{a:node('a','a','user',['hi'])}}];
  assert.throws(()=>preview(make(),'chatgpt'),/没有修改/);
  const broken=make();broken[0].mapping.a.parent='missing';assert.throws(()=>preview(broken,'chatgpt'),/没有修改/);
  const good=make();good[0].mapping.a.parent=null;assert.throws(()=>preview([...good,...good],'chatgpt'),/没有修改/);
});
test('Claude text blocks preferred over duplicate fallback and non-text omitted',()=>{
  const r=preview([{uuid:'one',name:'Synthetic',chat_messages:[{uuid:'a',sender:'human',text:'question'},
    {uuid:'b',sender:'assistant',text:'duplicated',content:[{type:'text',text:'answer'},{type:'tool_use',input:{action:'test'}}]}]}],'claude');
  assert.deepEqual(r.conversations[0].messages.map(m=>m.text),['question','answer']);
  assert.equal(r.counts.omitted,1);
});
const pang=()=>({format:'eta-backup',schemaVersion:6,conversations:[{id:'c',title:'Synthetic'},{id:'deleted',title:'Deleted',deleted_at:1}],
  messages:[{id:'b',conversationId:'c',sortIndex:2,type:'assistant',content:'answer'},
  {id:'a',conversationId:'c',sortIndex:0,type:'user',content:'question'},
  {id:'t',conversationId:'c',sortIndex:1,type:'tool',content:'inert'},
  {id:'d',conversationId:'deleted',sortIndex:0,type:'user',content:'deleted'}]});
test('fixed Android PANG schema6 text projection is ordered and does not include active state',()=>{
  const r=preview(pang(),'pang');assert.deepEqual(r.conversations.map(c=>c.title),['Synthetic']);
  assert.deepEqual(r.conversations[0].messages.map(m=>[m.role,m.text,m.sourceOrder]),[['user','question',0],['assistant','answer',2]]);
  assert.equal(r.counts.messages,2);assert.equal(r.counts.omitted,3);
  assert.ok(Object.isFrozen(r));assert.ok(Object.isFrozen(r.conversations[0].messages));
});
test('PANG rejects future schema, dangling links, duplicate IDs and duplicate order',()=>{
  const edits=[(x:ReturnType<typeof pang>)=>x.schemaVersion=7,(x:ReturnType<typeof pang>)=>x.messages[0].conversationId='missing',
    (x:ReturnType<typeof pang>)=>x.messages[1].id='b',(x:ReturnType<typeof pang>)=>x.messages[1].sortIndex=2];
  for (const edit of edits){const x=pang();edit(x);assert.throws(()=>preview(x,'pang'),/没有修改/);}
});
test('PANG configuration, hidden state and tool side effects cannot enter preview',()=>{
  const fixture={...pang(),providers:[{name:'synthetic',apiKey:'NOT-REAL-KEY'}],settings:{target:'not-used'},contextCheckpoints:[{historyJson:'tool command'}]};
  const s=JSON.stringify(preview(fixture,'pang'));
  for(const item of ['NOT-REAL-KEY','not-used','tool command','providers','contextCheckpoints','inert'])assert.equal(s.includes(item),false);
});
test('malformed, oversized and unsupported inputs fail closed without echoing content',()=>{
  for(const raw of ['{INVALID_PRIVATE_TEXT',' '.repeat(8_000_001)])assert.throws(()=>previewSelectedConversationJson(raw,'pang'),e=>e instanceof Error&&!e.message.includes('INVALID_PRIVATE_TEXT'));
  const x=pang();x.messages[1].content='x'.repeat(200_001);assert.throws(()=>preview(x,'pang'));
});
test('selected JSON cannot silently shadow escaped duplicate keys or hide excessive nesting',()=>{
 const sample=JSON.stringify(pang());
 const duplicate=sample.replace('"schemaVersion":6','"schemaVersion":7,"\\u0073chemaVersion":6');
 const nested=sample.slice(0,-1)+',"unknown":'+'['.repeat(50)+'0'+']'.repeat(50)+'}';
 for(const raw of [duplicate,nested])assert.throws(()=>previewSelectedConversationJson(raw,'pang'),/没有修改/);
 // Whitespace and an ordinary UTF-8 BOM keep valid local exports readable.
 assert.deepEqual(previewSelectedConversationJson('\ufeff'+sample,'pang'),preview(pang(),'pang'));
 assert.throws(()=>parseBoundedLocalJson('[0,1,2]',3),/Invalid local JSON preview/);
});
test('selected document limit uses UTF-8 bytes, not UTF-16 code units',()=>{
 for(const value of ['a','中','😀','a中😀','\ud800','\udc00','\ufeff']){
   const size=new TextEncoder().encode(value).length;
   assert.equal(exceedsLocalJsonByteLimit(value,size),false);
   assert.equal(exceedsLocalJsonByteLimit(value,size-1),true);
 }
 const tooLarge=JSON.stringify({...pang(),unknown:'中'.repeat(2_666_667)});
 assert.ok(tooLarge.length<8_000_000);
 assert.throws(()=>previewSelectedConversationJson(tooLarge,'pang'),/没有修改/);
});

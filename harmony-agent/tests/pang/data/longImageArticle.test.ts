// Based on ConversationLongImage39Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { ChatTurn,Conversation } from '../../../entry/src/main/ets/core/conversations';
import { userMessage,agentMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { articleText } from '../../../entry/src/main/ets/core/pang/data/longImageArticle';
import { LongImageArticle,boundedBitmapDimensions,layoutLongImagePages } from '../../../entry/src/main/ets/core/pang/data/longImageMemoryLayout';
import { PresentedChatSelection } from '../../../entry/src/main/ets/core/pang/data/presentedChatSelection';
import { projectSelectedLongImageText } from '../../../entry/src/main/ets/core/pang/data/selectedLongImageText';

test('mounted history admits a long answer and more than sixteen explicit rows, then pages without dropping text',()=>{
  const article=new LongImageArticle(),body='问答'.repeat(4300);
  const conversation:Conversation={id:'thread',title:'title',createdAt:0,updatedAt:1,profileId:'',mode:'chat',
    turns:Array.from({length:10},(_,i):ChatTurn=>({id:'t'+i,mode:'chat',status:'completed',notice:'',steps:[],request:'question '+i,
      reply:i===0?body:'answer '+i,modelLabel:'m',startedAt:i}))};
  const messages=conversation.turns.flatMap(turn=>[userMessage(turn.id+'-user',turn.request),agentMessage(turn.id+'-assistant',turn.reply,false)]);
  const ids=messages.map(m=>m.id);
  const ctx={conversation,selectedConversationId:conversation.id,visibleMessages:messages,
    ready:true,busy:false,active:false,editing:false,mutationPending:false,visible:true,actionsEnabled:true};
  const selection=new PresentedChatSelection(),owner=selection.claim();
  assert.ok(selection.present(owner,conversation.id,0,ids));
  const initial=selection.view(ctx);
  assert.deepEqual(initial.eligibleIds,ids);
  assert.ok(selection.start(ctx,initial.pageToken,conversation.id));
  const current=selection.view(ctx);
  for(const id of ids)assert.ok(selection.toggle(ctx,current.pageToken,conversation.id,current.session,id));
  assert.ok(selection.openPreview(ctx,current.pageToken,conversation.id,current.session));
  const intent=selection.readPreview(ctx,conversation.id,current.session)!;
  const blocks=projectSelectedLongImageText(conversation,intent)!;
  assert.equal(blocks.length,20);
  const pages=article.measure(blocks,2,t=>Array.from(t).length*14)!;
  assert.ok(pages.length>1);
  for(const p of pages)assert.ok(boundedBitmapDimensions(p.width*2,p.height*2));
  assert.equal(pages.flatMap(p=>p.blocks).flatMap(b=>b.lines).map(l=>l.text).join(''),blocks.map(b=>b.text).join(''));
  assert.equal(article.measure(blocks,2,()=>{throw Error('turning pages must reuse measurements');}),pages);
  article.clear();
  assert.equal(article.measure(blocks,2,()=>NaN),null);
  conversation.turns[0].reply='changed';
  assert.equal(selection.readPreview(ctx,conversation.id,current.session),null);
});

test('answers print structured code, table fields and headings while user punctuation stays literal',()=>{
  const code='    println("**literal**")';
  const text=['## 比较','','| 方式 | 时间 | 价格 |','|---|---|---|','| 高铁 | 一小时 | ¥73 |','',
    '| 项目 | 结果 |','|---|---|','| 天气 | 晴 |','','```kotlin',code,'```'].join('\n');
  const printed=articleText({speaker:'assistant',text});
  assert.ok(printed.some(line=>line.style==='heading'&&line.text==='比较'));
  assert.ok(printed.some(line=>line.style==='row'&&line.text==='高铁'));
  assert.ok(printed.some(line=>line.style==='cell'&&line.indent>0&&line.text==='时间：一小时'));
  assert.ok(printed.some(line=>line.style==='row'&&line.text==='天气：晴'));
  assert.ok(printed.some(line=>line.style==='code'&&line.font.includes('monospace')&&line.text===code));
  assert.doesNotMatch(printed.map(l=>l.text).join(''),/##|\||```/);
  const user='**question** | x |';
  assert.equal(articleText({speaker:'user',text:user})[0].text,user);
});

test('line boundaries preserve emoji and the Android block, character and page budgets still reject oversized exports',()=>{
  const article=new LongImageArticle(),unit='👩🏽‍💻';
  const pages=article.measure([{speaker:'user',text:unit.repeat(2000)}],2,t=>Array.from(t).length*7)!;
  const lines=pages.flatMap(p=>p.blocks.flatMap(b=>b.lines));
  assert.ok(lines.length>1&&lines.every(l=>l.text===unit.repeat(l.text.length/unit.length)));
  const measure=(t:string)=>t.length*7;
  assert.equal(article.measure([{speaker:'assistant',text:'a'.repeat(100001)}],2,measure),null);
  assert.equal(article.measure(Array.from({length:4},()=>({speaker:'user' as const,text:'b'.repeat(100000)})),2,measure),null);
  assert.equal(article.measure(Array.from({length:2001},()=>({speaker:'user' as const,text:'c'})),2,measure),null);
  assert.equal(layoutLongImagePages([{speaker:'user',text:'row\n'.repeat(302)}],measure,2,110,measure),null);
});

test('complete artifact fences print their title, partial code stays visible',()=>{
  const text=['```html','<html><title>Report</title><body>private markup</body></html>','```',
    '```html','<button>sample</button>','```'].join('\n');
  const rows=articleText({speaker:'assistant',text});
  assert.deepEqual(rows.map(r=>r.text),['[Report]','<button>sample</button>']);
  assert.equal(rows[1].style,'code');
});

test('prepending history retains only the old verified selection until the new suffix is presented',()=>{
  const conversation:Conversation={id:'owner',title:'title',createdAt:0,updatedAt:0,profileId:'',mode:'chat',
    turns:['earlier','later'].map((id):ChatTurn=>({id,mode:'chat',status:'completed',steps:[],request:id,reply:'ok',modelLabel:'m',startedAt:0,notice:''}))};
  const messages=conversation.turns.flatMap(t=>[userMessage(t.id+'-user',t.request),agentMessage(t.id+'-assistant',t.reply)]);
  const ctx={conversation,selectedConversationId:conversation.id,visibleMessages:messages.slice(2),
    ready:true,busy:false,active:false,editing:false,mutationPending:false,visible:true,actionsEnabled:true};
  const selection=new PresentedChatSelection(),owner=selection.claim();
  selection.present(owner,'owner',0,ctx.visibleMessages.map(m=>m.id));
  assert.ok(selection.start(ctx,selection.view(ctx).pageToken,'owner','later-user'));
  selection.expectEarlier('owner');
  const expanded={...ctx,visibleMessages:messages};
  const interim=selection.view(expanded);
  assert.deepEqual(interim.selectedIds,['later-user']);
  assert.deepEqual(interim.eligibleIds,['later-user','later-assistant']);
  assert.equal(selection.toggle(expanded,interim.pageToken,'owner',interim.session,'earlier-user'),false);
  selection.present(owner,'owner',0,messages.map(m=>m.id));
  assert.ok(selection.toggle(expanded,selection.view(expanded).pageToken,'owner',interim.session,'earlier-user'));
});

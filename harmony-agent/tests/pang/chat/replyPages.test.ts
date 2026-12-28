// Android reference: ui/components/AgentChatBody.kt and ui/markdown/MarkdownContent.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { agentMessage, thinkingMessage, userMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { toTimelineEntries, expandReplyPages } from '../../../entry/src/main/ets/core/eta/agentChatTimelineEntries';
import { MarkdownRenderStore } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { MarkdownBlock } from '../../../entry/src/main/ets/core/eta/markdown/markdownModel';
import { StreamingGfmParserSession } from '../../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';
import { markdownBlockGap } from '../../../entry/src/main/ets/core/eta/markdown/markdownStylePolicy';
import { ReplyPages, replyTailStart } from '../../../entry/src/main/ets/core/eta/markdown/replyPages';
import { previewReplyChunks } from '../../../entry/src/main/ets/core/foundation/previewFixture';

function parse(text:string):MarkdownBlock[]{
  return new StreamingGfmParserSession().parse(text,true).document.blocks;
}

test('the 1500-paragraph upgrade sample has one live tail, one logical message and bounded list rows',()=>{
  const answer='旧版很多段。\n\n'.repeat(1500)+'到此为止';
  assert.equal(previewReplyChunks(JSON.stringify({messages:[{role:'user',content:'paragraphs-48'}]})).join(''),answer);
  const reply=agentMessage('reply',answer);
  const blocks=parse(answer),pages=new ReplyPages();
  const initial=toTimelineEntries([userMessage('request','question'),thinkingMessage('thought','why'),reply]);
  assert.equal(blocks.length,1501);
  assert.ok(pages.update(reply.id,blocks));
  const expanded=expandReplyPages(initial,pages);
  assert.equal(expanded[0],initial[0]);assert.equal(expanded[1],initial[1]);
  assert.equal(new Set(expanded.map(item=>item.key)).size,expanded.length);
  assert.equal(expanded.at(-1)?.key,reply.id);
  const all:MarkdownBlock[]=[];
  for(const row of expanded.slice(2)){
    assert.equal(row.kind,'message');
    assert.equal(row.message,reply);
    assert.ok(row.page);
    const displayed=row.page.prefix??blocks.slice(replyTailStart(blocks));
    assert.equal(row.page.start,all.length);
    assert.ok(displayed.length>0&&displayed.length<=12);
    assert.equal(row.page.gap,markdownBlockGap(all.at(-1)??null,displayed[0],'Answer'));
    all.push(...displayed);
  }
  assert.deepEqual(all,blocks);
  assert.equal(pages.update(reply.id,parse(answer)),false);
  pages.retain(new Set(['other']));
  assert.deepEqual(expandReplyPages(initial,pages),initial);
});

test('fences, link definitions and Markdown offsets survive boundaries, including edits and shortening',()=>{
  const fence='~~~js\n'+('line;\n\n').repeat(48)+'~~~\n\n';
  const source='[docs][ref]\n\n'+'paragraph\n\n'.repeat(11)+fence+'## Heading\n\n[ref]: https://one.invalid';
  const blocks=parse(source),pages=new ReplyPages();
  assert.equal(blocks[12].kind,'code');
  assert.ok(pages.update('a',blocks));
  const old=pages.get('a')!;
  assert.equal(old[1].gap,markdownBlockGap(blocks[11],blocks[12],'Answer'));
  assert.deepEqual([...old[0].prefix!,...blocks.slice(replyTailStart(blocks))],blocks);
  const edit=parse(source.replace('one.invalid','two.invalid'));
  assert.ok(pages.update('a',edit));
  assert.notEqual(pages.get('a')![0],old[0]);
  assert.deepEqual(pages.get('a')![0].prefix,edit.slice(0,12));
  assert.ok(pages.update('a',blocks.slice(0,12)));
  assert.equal(pages.get('a'),undefined);
  assert.equal(replyTailStart([]),0);
});

test('published stream prefixes stay cached while tail text changes and close with their render session',async()=>{
  const pages=new ReplyPages(),changes:boolean[]=[];
  const store=new MarkdownRenderStore(undefined,(id,blocks)=>changes.push(pages.update(id,blocks)));
  const session=store.get('a');
  const publish=(content:string,streaming:boolean)=>new Promise<void>(resolve=>{
    const detach=session.subscribe(()=>{detach();resolve();});
    session.update(content,streaming);
  });
  const prefix='paragraph\n\n'.repeat(12);
  await publish(prefix+'a',true);
  const first=pages.get('a')!;
  await publish(prefix+'a longer tail',true);
  assert.equal(pages.get('a'),first);
  await publish(prefix+prefix+'last',false);
  assert.deepEqual(changes,[true,false,true]);
  assert.equal(pages.get('a')![0],first[0]);
  assert.equal(pages.get('a')!.at(-1)?.start,24);
  assert.equal(session.state.snapshot?.isComplete,true);
  store.clear();pages.clear();
  assert.notEqual(store.get('a'),session);assert.equal(pages.get('a'),undefined);
  store.clear();
});

test('first layout of an already completed long answer owns its snapshot before attaching or parsing again',async()=>{
  let jobs=0;
  const store=new MarkdownRenderStore(async target=>{
    jobs++;
    return new StreamingGfmParserSession().parse(target.content,!target.isStreaming);
  });
  const session=store.get('latest');
  const text='line\n\n'.repeat(1500)+'final';
  const primed=new Promise<void>(resolve=>{
    const unsubscribe=session.subscribe(()=>{unsubscribe();resolve();});
  });
  assert.equal(session.primeCompleted(text),false);
  assert.equal(session.primeCompleted(text),false);
  assert.equal(session.state.isAttachedToContent,false);
  await primed;
  assert.equal(session.primeCompleted(text),true);
  assert.equal(session.document.blocks.length,1501);
  assert.ok(session.state.snapshot?.completedDocumentFor(text));
  assert.equal(jobs,1);
  const primingJobs=jobs;
  session.attach();
  session.update(text,false);
  await new Promise(resolve=>setTimeout(resolve,10));
  assert.equal(jobs-primingJobs,0);
  const changed=new Promise<void>(resolve=>session.subscribe(resolve));
  session.update(text+' update',true);await changed;
  assert.equal(jobs-primingJobs,1);
  assert.equal(session.state.snapshot?.originalSource,text+' update');
  session.primeCompleted(text);
  assert.equal(session.state.snapshot?.originalSource,text+' update');
  session.detach();store.clear();
});

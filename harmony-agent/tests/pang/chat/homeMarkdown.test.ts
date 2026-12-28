import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { previewController, previewReplyChunks } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { MarkdownDocumentBuilder } from '../../../entry/src/main/ets/core/eta/markdown/markdownDocumentBuilder';
import { inlineFormulaSpans,formulaSelection } from '../../../entry/src/main/ets/core/pang/chat/inlineFormula';
import { visibleMarkdownWebLink } from '../../../entry/src/main/ets/core/pang/chat/markdownWebLink';

const keys=['table-48','code-48','math-48','link-48','work-48'];
const input=(text:string)=>({role:'user',content:text});
const reply=(text:string)=>previewReplyChunks(JSON.stringify({messages:[input(text)]})).join('');
test('A4/A5 preview and native home fixtures return identical source only for exact final prompts',()=>{
  const root=fileURLToPath(new URL('../../../scripts/pang-ci/native/',import.meta.url));
  const native=JSON.parse(execFileSync('python3',['-B','-c',
    'import model_server as m,sys,json;print(json.dumps({k:"".join(m.chunks(k)) for k in sys.argv[1:]}))',
    ...keys,'other'],{cwd:root,encoding:'utf8'})) as Record<string,string>;
  for(const key of keys){
    assert.equal(reply(key),native[key]);
    assert.notEqual(reply(key),native.other);
    assert.equal(reply(key+'-more'),native.other);
    assert.equal(previewReplyChunks(JSON.stringify({messages:[input(key),input('other')]})).join(''),native.other);
    assert.equal(previewReplyChunks(JSON.stringify({messages:[{role:'assistant',content:key}]})).join(''),native.other);
    assert.equal(previewReplyChunks(JSON.stringify({messages:[{role:'user',content:[{type:'text',text:key}]}]})).join(''),native[key]);
  }
});
test('A4 rendered cells, code, math and URL match the literal copy sources',()=>{
  const blocks=(key:string)=>new MarkdownDocumentBuilder().build(reply(key),true).blocks;
  const [table]=blocks('table-48');
  assert.ok(table.kind==='table');
  assert.deepEqual([table.header,...table.rows].map(row=>row.map(cell=>cell.text.text)),[['Team','Count'],['Gold','42'],['Blue','13']]);
  const [code]=blocks('code-48');
  assert.ok(code.kind==='code');
  assert.equal(code.text.text,'copy the entire source\nline 48');
  const [math,inline]=blocks('math-48');
  assert.ok(math.kind==='code'&&math.isMath);
  assert.equal(math.rawSource,'$$n \\ge 10$$');
  assert.ok(inline.kind==='paragraph');
  const spans=inlineFormulaSpans(inline.text,inline.text.text.length,inline.inlineMathSources||[]);
  const displayed=spans.map(s=>s.text).join('');
  assert.equal(displayed,'Inline x² and y₁.');
  assert.equal(formulaSelection(spans,0,displayed.length,displayed),'Inline $x^2$ and $y_1$.');
  const [link]=blocks('link-48');
  assert.ok(link.kind==='paragraph');
  const visible=inlineFormulaSpans(link.text,link.text.text.length,[]);
  assert.equal(visibleMarkdownWebLink(visible[0]),'https://example.invalid/guide?q=48#part');
});
test('A4/A5 ordinary controller reopens each response, draft and stored work without a new model run',async()=>{
  const c=previewController();await c.initialize();
  const ids:string[]=[];
  for(const key of [...keys,'search-fixture-45']){
    c.draft(key);await c.send();await c.runtime.idle();
    const state=c.snapshot().chat;
    assert.equal(state.active,false);
    assert.equal(state.rows[0].request,key);
    assert.equal(state.rows[0].reply,reply(key));
    ids.push(state.id);
    c.draft('draft48');await c.flush();
    await c.newConversation();
  }
  for(const [i,id] of ids.entries()){
    const key=keys[i]||'search-fixture-45';
    const entry=c.snapshot().paneGroups.flatMap(g=>g.items).find(s=>s.id===id);
    assert.equal(entry?.title,key);
    await c.selectConversation(id);
    const state=c.snapshot().chat;
    assert.equal(state.input,'draft48');
    assert.equal(state.rows.length,1);assert.equal(state.active,false);
    assert.equal(state.rows[0].reply,reply(key));
    if(key==='work-48')assert.equal(state.rows[0].reasoning,'Recorded thought 48.');
    if(key==='search-fixture-45'){
      const tool=state.messages.find(m=>m.kind==='tool');
      assert.equal(tool?.status,'Success');
      assert.equal(tool?.argumentsSummary,'Fixture weather');
      assert.equal(tool?.resultSummary,'Fixture forecast: sunny');
    }
  }
});
test('A5 native fixture endpoint emits thought deltas before the answer only for the exact message',()=>{
  const root=fileURLToPath(new URL('../../../scripts/pang-ci/native/',import.meta.url));
  const native=JSON.parse(execFileSync('python3',['-B','-c',`
import http.client,json,threading,model_server as m
class Local(m.Handler):
    def log_message(self,*args): pass
with m.ThreadingHTTPServer(('127.0.0.1',0),Local) as server:
    worker=threading.Thread(target=server.serve_forever,daemon=True)
    worker.start()
    def receive(text):
        client=http.client.HTTPConnection(*server.server_address,timeout=10)
        try:
            body=json.dumps({'stream':True,'messages':[{'role':'user','content':text}]})
            client.request('POST','/v1/chat/completions',body)
            response=client.getresponse()
            assert response.status==200
            rows=response.read().decode().splitlines()
            assert rows[-2]=='data: [DONE]'
            return [json.loads(row[6:])['choices'][0]['delta'] for row in rows if row.startswith('data: {')]
        finally: client.close()
    try:
        print(json.dumps([receive('work-48'),receive('work-48-more')]))
    finally:
        server.shutdown()
        worker.join()
`],{cwd:root,encoding:'utf8'})) as {content?:string;reasoning_content?:string}[][];
  assert.deepEqual(native[0],[{reasoning_content:'Recorded thought 48.'},{content:reply('work-48')},{}]);
  assert.ok(native[1].every(delta=>!delta.reasoning_content));
  assert.equal(native[1].map(delta=>delta.content||'').join(''),reply('other'));
});

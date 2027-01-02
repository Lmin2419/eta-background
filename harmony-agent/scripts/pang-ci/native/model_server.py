#!/usr/bin/env python3
"""原生验收用的假模型服务：只听本机，回的都是编好的话，和预览里的示例回复一字不差。"""
import json, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

REPLY = ['这是预览数据。', '\n\n', '回复会逐段显示，', '也可以点击停止。', '\n\n**可以继续切换会话、编辑模型或查看侧栏。**', '\n\n1. 列表第一项\n', '2. 列表第二项']
ARTIFACT = ['Local artifact fixture.\n\n',
    '```chart\n{"kind":"bar","title":"Local bar fixture","data":[["Loss",-25],["Gain",50],["Zero",0]]}\n```\n\n',
    '```csv\nColumn A,Column B,Column C,Outside column\nSample A,1,2,3\nSample B,4,5,6\nSample C,7,8,9\nExcluded fixture row,10,11,12\nF,13,14,15\nG,16,17,18\nH,19,20,21\nI,22,23,24\n```\n\n',
    '| Item | Count | Note |\n| --- | ---: | --- |\n| Native row A | 12 | plain text |\n| Native row B | 34 | plain text |\n\n', 'Artifact fixture complete.']
MODELS = ['示例模型', '示例推理模型', '新增模型 A', '新增模型 B', '新增模型 C']

def asked(body):
    last = (body.get('messages') or [{}])[-1]
    if last.get('role') != 'user': return ''
    content = last.get('content')
    if isinstance(content, str): return content
    return content[0].get('text', '') if isinstance(content, list) and len(content) == 1 else ''
# 额度用完、服务出错：带一段绝不能显示出来的原文。
FAILURES = {'limit-48': 429, 'model-failure-402-fixture': 402, 'model-failure-503-fixture': 503, 'model-unknown-53': 418}
PRIVATE = 'SYNTHETIC PRIVATE BODY MUST NOT DISPLAY'
BROKEN = '743030'  # 说到一半就断，没有结束标记
SEARCH = {'index': 0, 'id': 'fixture-45', 'type': 'function', 'function': {'name': 'web_search', 'arguments': json.dumps({'query': 'Fixture weather'})}}
CITATION = '[文档出处](https://files.pang.invalid/00000000-0000-0000-0000-000000000001.txt?page=1)'
def summarizing(body):
    rows = body.get('messages') or [{}]
    return str(rows[0].get('content')).startswith('你负责为随身助手生成继续任务所需的上下文摘要') and not body.get('tools')
def titled(body):
    # 起标题的请求：照着用户那句话回，侧栏里的名字就和没有这个功能时一样，场景好找。
    rows = json.dumps(body.get('messages') or [], ensure_ascii=False)
    if '你是对话标题生成器' not in rows or '<conversation_turn>' not in rows: return ''
    return rows.split('User: ', 1)[1].split('\\n', 1)[0]
CARDS = {
    # data49-revisions 和 previewFixture.ts 使用相同的两版周报。
    "chart-card-49": ['```chart\n{"kind":"bar","title":"Weekly","data":[["Mon",', '24],["Tue",33]]}\n```'],
    "revise-chart-49": ['```chart\n{"kind":"bar","title":"Weekly","data":[["Mon",', '57],["Tue",33]]}\n```'],
    "catalog-49": ["```csv\nQuarter,Revenue\nSpring,11\nQ1,1\nQ2,2\nQ3,3\nQ4,4\nQ5,5\nQ6,6\nQ7,7\n```\n\nInitial catalog entry."],
    "revise-catalog-49": ["```csv\nQuarter,Revenue\nSummer,22\nQ1,1\nQ2,2\nQ3,3\nQ4,4\nQ5,5\nQ6,6\nQ7,7\n```\n\nRevised catalog entry."],
    "table-48": ["| Team | Count |\n| --- | ---: |\n", "| Gold | 42 |\n| Blue | 13 |"],
    "code-48": ["```text\n", "copy the entire source\n", "line 48\n```"],
    "math-48": ["$$n \\ge 10$$\n\n", "Inline $x^2$ and $y_1$."],
    "link-48": ["[Inspect reference](https://example.invalid/guide?q=48#part)"],
    "thinking-fixture-41": ["Synthetic final answer."],
    "work-48": ["Recorded final answer."],
    "stop-48": ["```text\nstored source 48\n```", "\n\nUnexpected late answer."],
    "lost-48": ["```text\nstored source 48\n```"],
    "paragraphs-48": ["旧版很多段。\n\n" * 750, "旧版很多段。\n\n" * 750, "到此为止"],
    "page-card-47": [
        "```html\n<!doctype html><html><head><title>Sample page</title></head>\n",
        "<body><button onclick=\"this.textContent=2\">1</button></body></html>\n```"
    ],
    "drawing-card-47": [
        "```svg\n<svg viewBox=\"0 0 100 100\" xmlns=\"http://www.w3.org/2000/svg\"><title>Sample drawing</title>\n",
        "<circle cx=\"50\" cy=\"50\" r=\"32\" fill=\"teal\"/></svg>\n```"
    ]
}
def chat_tools(text):
    # Explicit prompts only. The app runs its own tool loop and stores results.
    def call(name, identifier, params, index=0):
        return dict(index=index, id=identifier, type='function',
                    function=dict(name=name, arguments=json.dumps(params, ensure_ascii=False)))
    if text == 'file-fixture-49':
        return [call('file_read', 'file-49', {'name': 'Notes.md'})]
    if text in ('plan-fixture-49', 'notice-fixture-49'):
        steps = [dict(text='Map', status='done'), dict(text='Draft', status='doing'),
                 dict(text='Record', status='skipped'), dict(text='Review', status='todo')]
        return [call('update_plan', 'plan-49', {'steps': steps})]
    if text in ('child49', 'child49error', 'child49stop'):
        prompt = {'child49':'整理天气预报','child49error':'检查只读工具','child49stop':'等待下一份预报'}[text]
        return [call('subagent', 'child-preview-49', dict(description='天气助手',prompt=prompt,readonly=True,fork=True))]
    if text == '[天气助手]\n整理天气预报':
        return [call('web_search', 'child-search-49', {'query':'Fixture weather'})]
    if text == '[天气助手]\n检查只读工具':
        return [call('file_write', 'child-preview-denied', {'name':'preview','text':'denied'})]
    if text == 'search-failure-52':
        return [call('web_search', 'search-unavailable-52', {'query':'Fixture unavailable'})]
    if text == 'stop-tools-52':
        return [call('web_search', 'stop-search-52', {'query':'Fixture weather'})]
    if text == 'parallel49':
        return [call('subagent', 'parallel-' + str(i),
                     dict(description=label, prompt='核对行程', readonly=True), i)
                for i, label in enumerate(('天气助手', '行程助手'))]
    return []


def receipt_calls(body, text):
    # Read an isolated blank-page form. Only the app can supply the actual
    # observation and node. Input goes through the product confirmation dialog.
    tools = {item.get('function', {}).get('name') for item in body.get('tools') or []}
    if not {'browser_read', 'browser_input'} <= tools: return []
    if text == 'receipts-49':
        return [dict(index=0, id='read49', type='function',
                     function=dict(name='browser_read', arguments='{}'))]
    last = (body.get('messages') or [{}])[-1]
    if last.get('role') != 'tool' or last.get('tool_call_id') != 'read49': return []
    try:
        out = json.loads(last['content'])
        observation, page = out['data']['observation_id'], out['data']['page']
        nodes = page['nodes']
        if (out['ok'] is not True or not isinstance(observation, str) or not observation.startswith('browser-') or
                page['url'] != 'about:blank' or len(nodes) != 1 or nodes[0]['label'] != 'Sample note' or
                nodes[0]['tag'] != 'INPUT' or nodes[0]['id'] != 0): return []
    except (TypeError, KeyError, ValueError): return []
    args = dict(observation_id=observation, node_id=0, text='blue')
    return [dict(index=0, id='input49', type='function',
                 function=dict(name='browser_input', arguments=json.dumps(args)))]

def chat_stream(body, text, send):
    calls = chat_tools(text) or receipt_calls(body, text)
    if calls:
        if text == '[天气助手]\n整理天气预报':
            send(json.dumps({'choices':[{'delta':{'reasoning_content':'核对预报来源。'},'finish_reason':None}]},ensure_ascii=False))
        send(json.dumps({'choices': [{'delta': {'tool_calls': calls}, 'finish_reason': 'tool_calls'}]}, ensure_ascii=False))
        return True
    last = (body.get('messages') or [{}])[-1]
    tool = last.get('tool_call_id') if last.get('role') == 'tool' else ''
    if text == 'wait-fixture-49':
        time.sleep(7.5)
    if tool == 'plan-49' and any(asked({'messages': [m]}) == 'notice-fixture-49' for m in body['messages']):
        time.sleep(13.75)
    def reply(part):
        send(json.dumps({'choices': [{'delta': {'content': part}, 'finish_reason': None}]}, ensure_ascii=False))
    if text in ('[天气助手]\n核对行程', '[行程助手]\n核对行程'):
        reply('核对中。')
        time.sleep(6 if text.startswith('[天气助手]') else 3.5)
        reply('核对完成。')
    elif text == '[天气助手]\n等待下一份预报':
        reply('正在等待更新。')
        time.sleep(45)
        reply('Unexpected late answer.')
    elif tool == 'child-preview-49':
        reply('分身已返回。')
    elif tool == 'child-search-49':
        reply('天气预报：晴。')
    elif tool == 'stop-search-52':
        reply('Tool reply retained.')
        time.sleep(15)
        reply('Unexpected late answer.')
    elif tool == 'parallel-1':
        reply('已核对两份报告。')
    else:
        return False
    send(json.dumps({'choices': [{'delta': {}, 'finish_reason': 'stop'}],
                     'usage': dict(prompt_tokens=27, prompt_tokens_details=dict(cached_tokens=8),
                                   completion_tokens=15, total_tokens=42)}))
    return True

# 只从本机模型返回结构化引文。测试不连接搜索引擎，也不打开示例网址。
def source_annotations(text):
    if text == 'sources-49':
        rows = [('今日天气', 'https://www.weather.example/today'), ('明日风力', 'https://wind.example/preview')]
    elif text == 'many-sources-49':
        rows = [(f'气象报告 {i}', f'https://weather.example/forecast/{i}') for i in range(1, 17)]
    else:
        return []
    return [dict(type='url_citation', url_citation=dict(title=title, url=url)) for title, url in rows]

def compaction_answer(text): return 'History '+text+'. '+('Keep this original answer. '*(26 if text=='compact-save-48' else 7)).strip()
def compaction_fixture(body):
    if not summarizing(body): return ''
    rows = str(body['messages'][-1].get('content', '')).splitlines()
    if not rows or rows[0] != '待整理的历史：': return ''
    try: tail = json.loads(rows[-1])
    except ValueError: return ''
    if not isinstance(tail, dict) or tail.get('role') != 'assistant': return ''
    for kind in ('stop','error'):
        if tail.get('content') == compaction_answer('compact-'+kind+'-48'): return kind
    return ''
def requested_image(body):
    if asked(body) != 'image-output-51' or not any(
            row.get('function', {}).get('name') == 'generate_image' for row in (body.get('tools') or [])):
        return None
    return dict(index=0, id='sample-image-51', type='function',
                function=dict(name='generate_image', arguments=json.dumps({'prompt':'Tiny blue planet', 'count':1})))

def chunks(text):
    if text == 'switch-49': return ['Switch fixture.', ' First response complete.']
    if text == 'running-strip-49': return ['Preparing\nCollecting sources', *REPLY]
    if text in ('compact-stop-48','compact-error-48','compact-save-48'): return [compaction_answer(text)]
    if source_annotations(text): return ['天气晴朗 [1]。明天有风 [2]。']
    if text in CARDS: return CARDS[text]
    if text == BROKEN: return ['Retained incomplete fixture text.']
    if text == 'cite-fixture-45': return [CITATION]
    return ARTIFACT if text == 'artifact-fixture-40' else REPLY
# 要在回复中途点停止的场景，得给慢机器留够时间，不然回复先说完了。
def pace(text): return 3 if text in ('local task fixture', 'local task history') else 0.5


def task_release():
    tag = 'etax-2031010101-cafe42'
    return [{'tag_name': tag, 'html_url': 'https://github.com/Lmin2419/eta-background/releases/tag/' + tag,
             'assets': [{'name': 'pang.hap', 'state': 'uploaded'}]}]
def usage(text): return {'prompt_tokens': 12, 'completion_tokens': 3, 'total_tokens': 15} if text == 'usage-fixture-40' else None

class Handler(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, form, *args): print(time.strftime('%H:%M:%S'), form % args, flush=True)
    def answer(self, value, status=200, retry_after=None, trailing_spaces=0):
        raw = json.dumps(value, ensure_ascii=False).encode() + b' ' * trailing_spaces
        self.send_response(status)
        if retry_after is not None: self.send_header('Retry-After', str(retry_after))
        self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def do_GET(self):
        # Simulate a slow catalogue, including requests that return the same
        # empty list or error. A retry must actually show the loading sheet.
        if self.path in ('/sample-voices/first', '/sample-voices/empty', '/sample-voices/denied'):
            time.sleep(1.5)
        if self.path == '/sample-voices/first':
            return self.answer(dict(voices=[dict(name='voices/Kore', displayName='Kore', type='SYSTEM', language_code='en-US'),
                                            dict(id='voice-river', display_name='River', type='CLONED',
                                                 description=['Soft', 'Low'], language_code='zh-CN')], next_page_token='more'))
        if self.path == '/sample-voices/more':
            return self.answer(dict(voices=[dict(voiceId='voice-mist', display_name='Mist', voice_type='DESIGN', languageCode='en-US')]))
        if self.path == '/sample-voices/empty': return self.answer(dict(voices=[]))
        if self.path == '/sample-voices/denied': return self.answer(dict(error=dict(code=403)), 403)
        if self.path == '/task52/releases': return self.answer(task_release())
        if self.path == '/v1/models': return self.answer({'data': [{'id': m} for m in MODELS]})
        self.answer({'error': {'message': 'not found'}}, 404)
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get('Content-Length', 0))) or b'{}')
        if self.path == '/sample-voices/minimax' and body == {'voice_type': 'all'}:
            return self.answer(dict(voice_cloning=[dict(voice_id='mini-sun', voice_name='Sunny')],
                                    system_voice=[dict(voice_id='mini-lake')]))
        if self.path != '/v1/chat/completions': return self.answer({'error': {'message': 'not found'}}, 404)
        text = asked(body)
        if not titled(body) and not summarizing(body):
            # One anonymous marker per request, including retries and errors.
            self.log_message("PANG_CHAT_REQUEST")
            # A real HTTP failure exercises the same stream, timer and journal as the product.
            if text == 'quota-prefix-51':
                return self.answer({'error': {'code': 'insufficient_quota', 'message': PRIVATE}},
                                   429, retry_after=0, trailing_spaces=70000)
            if text in ('retry-now-51', 'retry-expiry-51'):
                waiting = getattr(self.server, 'retry_waiting', set())
                self.server.retry_waiting = waiting
                if text not in waiting:
                    waiting.add(text)
                    return self.answer({'error': {'message': PRIVATE}}, 503,
                                       retry_after=55 if text == 'retry-now-51' else 18)
                waiting.remove(text)
            if text == 'retry-cold-51':
                return self.answer({'error': {'message': PRIVATE}}, 503, retry_after=55)
        if text in FAILURES: return self.answer({'error': {'message': PRIVATE}}, FAILURES[text])
        if not body.get('stream'):
            return self.answer({'choices': [{'message': {'role': 'assistant', 'content': 'OK'}, 'finish_reason': 'stop'}]})
        self.send_response(200); self.send_header('Content-Type', 'text/event-stream'); self.send_header('Transfer-Encoding', 'chunked'); self.end_headers()
        def send(line):
            raw = ('data: ' + line + '\n\n').encode(); self.wfile.write(b'%x\r\n' % len(raw) + raw + b'\r\n'); self.wfile.flush()
        try:
            if not titled(body) and not summarizing(body) and chat_stream(body, text, send):
                send('[DONE]'); self.wfile.write(b'0\r\n\r\n'); return
            if text == 'review-fixture-49':
                # Match the preview fixture. The empty test workspace has no such document.
                call = dict(index=0, id='review-49', type='function',
                            function=dict(name='file_read', arguments=json.dumps({'name': 'Missing.md'})))
                send(json.dumps({'choices': [{'delta': {'tool_calls': [call]}, 'finish_reason': 'tool_calls'}]}))
                send('[DONE]'); self.wfile.write(b'0\r\n\r\n'); return
            if text in ('status-check-48', 'calendar-cancel-48', 'calendar-invalid-48'):
                status = text == 'status-check-48'
                params = {} if status else dict(title='Planning 48', start_time='2030-05-10T08:00:00Z',
                    end_time='2030-05-10T07:00:00Z' if text == 'calendar-invalid-48' else '2030-05-10T09:00:00Z')
                call = dict(index=0, id='check-'+text, type='function',
                            function=dict(name='system_status' if status else 'calendar_draft', arguments=json.dumps(params)))
                send(json.dumps({'choices': [{'delta': {'tool_calls': [call]}, 'finish_reason': 'tool_calls'}]}))
                send('[DONE]'); self.wfile.write(b'0\r\n\r\n'); return
            image = requested_image(body)
            if image:
                send(json.dumps({'choices': [{'delta': {'tool_calls': [image]}, 'finish_reason': 'tool_calls'}]}))
                send('[DONE]'); self.wfile.write(b'0\r\n\r\n'); return
            compact = compaction_fixture(body)
            if compact == 'stop': time.sleep(15)
            if compact == 'error':
                send('[DONE]'); self.wfile.write(b'0\r\n\r\n'); return
            if text == 'search-fixture-45':
                send(json.dumps({'choices': [{'delta': {'tool_calls': [SEARCH]}, 'finish_reason': 'tool_calls'}]})); send('[DONE]'); self.wfile.write(b'0\r\n\r\n'); return
            thought = text in ('work-48', 'stop-48', 'lost-48') and not summarizing(body) and not titled(body)
            if text == 'thinking-fixture-41' and not titled(body) and not summarizing(body):
                for part in ('Recorded fixture thought A. ', 'Recorded fixture thought B.'):
                    send(json.dumps({'choices': [{'delta': {'reasoning_content': part}, 'finish_reason': None}]}))
            if thought:
                send(json.dumps({'choices': [{'delta': {'reasoning_content': 'Recorded thought 48.'}, 'finish_reason': None}]}))
            for part in ['预览摘要'] if summarizing(body) else [titled(body)] if titled(body) else chunks(text):
                if text == 'switch-49' and part == ' First response complete.': time.sleep(20)
                if text == 'running-strip-49' and part == REPLY[0]: time.sleep(60)
                if thought and text == 'stop-48' and part.startswith('\n\n'): time.sleep(10)
                time.sleep(pace(text)); send(json.dumps({'choices': [{'delta': {'content': part}, 'finish_reason': None}]}, ensure_ascii=False))
            annotations = source_annotations(text)
            if annotations and not summarizing(body) and not titled(body):
                send(json.dumps({'choices': [{'delta': {'annotations': annotations}, 'finish_reason': None}]}, ensure_ascii=False))
            if text == BROKEN or (thought and text == 'lost-48'): self.wfile.write(b'0\r\n\r\n'); return
            send(json.dumps({'choices': [{'delta': {}, 'finish_reason': 'stop'}]}))
            if usage(text): send(json.dumps({'choices': [], 'usage': usage(text)}))
            send('[DONE]'); self.wfile.write(b'0\r\n\r\n')
        except (BrokenPipeError, ConnectionResetError): self.close_connection = True  # 点了停止

if __name__ == '__main__': ThreadingHTTPServer(('127.0.0.1', int(sys.argv[1]) if len(sys.argv) > 1 else 18080), Handler).serve_forever()

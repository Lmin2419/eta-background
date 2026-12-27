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
def chunks(text): return ARTIFACT if text == 'artifact-fixture-40' else REPLY
# 要在回复中途点停止的场景，得给慢机器留够时间，不然回复先说完了。
def pace(text): return 3 if text == 'local task fixture' else 0.5
def usage(text): return {'prompt_tokens': 12, 'completion_tokens': 3, 'total_tokens': 15} if text == 'usage-fixture-40' else None

class Handler(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, form, *args): print(time.strftime('%H:%M:%S'), form % args, flush=True)
    def answer(self, value, status=200):
        raw = json.dumps(value, ensure_ascii=False).encode()
        self.send_response(status); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def do_GET(self):
        if self.path == '/v1/models': return self.answer({'data': [{'id': m} for m in MODELS]})
        self.answer({'error': {'message': 'not found'}}, 404)
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get('Content-Length', 0))) or b'{}')
        if self.path != '/v1/chat/completions': return self.answer({'error': {'message': 'not found'}}, 404)
        text = asked(body)
        if not body.get('stream'):
            return self.answer({'choices': [{'message': {'role': 'assistant', 'content': 'OK'}, 'finish_reason': 'stop'}]})
        self.send_response(200); self.send_header('Content-Type', 'text/event-stream'); self.send_header('Transfer-Encoding', 'chunked'); self.end_headers()
        def send(line):
            raw = ('data: ' + line + '\n\n').encode(); self.wfile.write(b'%x\r\n' % len(raw) + raw + b'\r\n'); self.wfile.flush()
        try:
            for part in chunks(text):
                time.sleep(pace(text)); send(json.dumps({'choices': [{'delta': {'content': part}, 'finish_reason': None}]}, ensure_ascii=False))
            send(json.dumps({'choices': [{'delta': {}, 'finish_reason': 'stop'}]}))
            if usage(text): send(json.dumps({'choices': [], 'usage': usage(text)}))
            send('[DONE]'); self.wfile.write(b'0\r\n\r\n')
        except (BrokenPipeError, ConnectionResetError): self.close_connection = True  # 点了停止

if __name__ == '__main__': ThreadingHTTPServer(('127.0.0.1', int(sys.argv[1]) if len(sys.argv) > 1 else 18080), Handler).serve_forever()

// Host integration only. npm test exercises the isolated bridge contract.
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { mkdtemp, writeFile, rm } from 'node:fs/promises'
import { createServer } from 'node:http'
import { createRequire } from 'node:module'
import { tmpdir } from 'node:os'
import { resolve } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'

const root = resolve(process.argv[2])
const WebSocket = createRequire(resolve(root, 'package.json'))('ws')
const home = await mkdtemp(resolve(tmpdir(), 'eta-bridge-'))
const key = randomUUID()
const endpoint = '127.0.0.1'
let stopping = false, pending = false
const api = createServer(async (req, res) => {
  if (req.url.endsWith('/models')) {
    res.setHeader('content-type', 'application/json')
    return res.end(JSON.stringify({ object: 'list', data: ['deepseek-v4-flash', 'deepseek-v4-pro']
      .map(id => ({ id, object: 'model', owned_by: 'deepseek' })) }))
  }
  const messages = req.url.endsWith('/messages')
  if (!messages && !req.url.endsWith('/chat/completions')) return res.writeHead(404).end()
  let input = ''
  for await (const part of req) input += part
  const { model, stream } = JSON.parse(input)
  const base = { id: 'chatcmpl-test', created: 1, model }
  const message = { role: 'assistant', content: 'ETA_MODEL_OK' }
  const usage = { prompt_tokens: 8, completion_tokens: 4, total_tokens: 12 }
  if (stopping && input.includes('ETA_STOP')) { pending = true; return }
  if (messages) {
    const envelope = { id: 'msg_test', type: 'message', role: 'assistant', model, content: [],
      usage: { input_tokens: 8, output_tokens: 0 }, stop_reason: null, stop_sequence: null }
    if (!stream) {
      res.setHeader('content-type', 'application/json')
      return res.end(JSON.stringify({ ...envelope, content: [{ type: 'text', text: message.content }], stop_reason: 'end_turn' }))
    }
    res.writeHead(200, { 'content-type': 'text/event-stream' })
    const send = (type, fields) => res.write('event: ' + type + '\ndata: ' + JSON.stringify({ type, ...fields }) + '\n\n')
    send('message_start', { message: envelope })
    send('content_block_start', { index: 0, content_block: { type: 'text', text: '' } })
    send('content_block_delta', { index: 0, delta: { type: 'text_delta', text: message.content } })
    send('content_block_stop', { index: 0 })
    send('message_delta', { delta: { stop_reason: 'end_turn', stop_sequence: null }, usage: { output_tokens: 4 } })
    send('message_stop')
    return res.end()
  }
  if (!stream) {
    res.setHeader('content-type', 'application/json')
    return res.end(JSON.stringify({ ...base, object: 'chat.completion', usage,
      choices: [{ index: 0, message, finish_reason: 'stop' }] }))
  }
  res.writeHead(200, { 'content-type': 'text/event-stream' })
  const chunk = (delta, end) => res.write('data: ' + JSON.stringify({ ...base, object: 'chat.completion.chunk',
    choices: [{ index: 0, delta, finish_reason: end ? 'stop' : null }], ...(end ? { usage } : {}) }) + '\n\n')
  chunk(message, false)
  chunk({}, true)
  res.end('data: [DONE]\n\n')
})
api.listen(0, endpoint)
await once(api, 'listening')
const env = { PATH: process.env.PATH, HOME: home, DSH_HOME: home + '/.dsh',
  DEEPSEEK_BASE_URL: 'http://127.0.0.1:' + api.address().port + '/v1',
  DEEPSEEK_API_KEY: 'sk-test', DSH_BRIDGE_TOKEN: key, npm_config_ignore_scripts: 'true',
  CI: 'true', LANG: 'C.UTF-8' }
const dsh = (...args) => spawn(resolve(root, 'node_modules/.bin/dsh'), args,
  { env, cwd: home, stdio: args[0] === 'plugin' ? ['ignore', 'ignore', 'inherit'] : 'ignore', detached: true })
let server, ws
async function until(test, step, limit = 30000) {
  const end = Date.now() + limit
  while (!await test()) {
    if (server?.signalCode != null || server?.exitCode != null || Date.now() > end) throw Error('Did not reach ' + step)
    await sleep(100)
  }
}
try {
  const install = dsh('plugin', '--profile', 'web', 'add', resolve(import.meta.dirname, '..'))
  assert.equal((await once(install, 'exit'))[0], 0, 'install plugin')
  await writeFile(home + '/example.txt', 'bridge smoke')
  server = dsh('web')
  await until(async () => {
    try { return (await fetch('http://127.0.0.1:7788/v1/health')).ok }
    catch { return false }
  }, 'plugin ready', 120000)
  ws = new WebSocket('ws://127.0.0.1:7788/v1/ws', { headers: { Authorization: 'Bearer ' + key } })
  const events = []
  ws.on('message', message => events.push(JSON.parse(message)))
  await once(ws, 'open')
  async function call(op, fields = {}) {
    const id = randomUUID()
    ws.send(JSON.stringify({ op, id, ...fields }))
    const find = () => events.find(e => e.t === 'res' && e.id === id)
    await until(find, op)
    const res = find()
    if (!res.ok) throw Error(op + ' rejected (' + String(res.error?.code).slice(0, 40) + ')')
    console.log('ok', op)
    return res.data
  }
  const { features } = await call('hello')
  const session = await call('sessions.create', { cwd: home })
  assert.ok(session.sessionId)
  const run = (op, args) => call(op, { sessionId: session.sessionId, ...args })
  const event = test => events.some(e => e.sessionId === session.sessionId && test(e))
  await run('sessions.follow')
  await until(() => event(e => e.t === 'snapshot'), 'initial history')
  assert.ok((await run('workspace.list', { path: '' })).entries.some(f => f.name === 'example.txt'))
  assert.equal((await run('workspace.read', { path: 'example.txt' })).text.trim(), 'bridge smoke')
  const { options } = await call('permissions.catalog')
  assert.ok(options.some(o => o.value === 'read-only'))
  assert.equal((await run('permissions.set', { preset: 'read-only' })).currentValue, 'read-only')
  for (const active of [true, false]) assert.equal((await run('plan.set', { active })).kind, 'success')
  await run('sessions.prompt', { text: 'ETA_HELLO', requestId: randomUUID() })
  await until(() => event(e => e.t === 'item' && e.item.k === 'turn_end'), 'reply')
  assert.ok(event(e => e.item?.k === 'assistant' && e.item.blocks.some(b => b.text === 'ETA_MODEL_OK')), 'no model reply')
  assert.equal((await run('sessions.rename', { title: 'ETA sample' })).title, 'ETA sample')
  if (features.includes('fork')) {
    const branch = await run('sessions.fork')
    assert.ok(branch.sessionId && branch.sessionId !== session.sessionId)
    assert.ok((await call('sessions.archive', { sessionId: branch.sessionId })).archived)
  } else console.warn('::warning::Host does not advertise fork')
  stopping = true
  await run('sessions.prompt', { text: 'ETA_STOP', requestId: randomUUID() })
  await until(() => pending, 'pending completion')
  assert.ok((await run('sessions.cancel')).accepted)
  await until(() => event(e => e.item?.k === 'turn_end' && e.item.reason === 'aborted'), 'cancel')
  assert.ok((await run('sessions.archive')).archived)
} finally {
  ws?.terminate()
  if (server?.pid && server.exitCode === null) {
    const stopped = once(server, 'exit')
    process.kill(-server.pid, 'SIGTERM')
    await Promise.race([stopped, sleep(3000, undefined, { ref: false })])
    if (server.exitCode === null && server.signalCode === null) process.kill(-server.pid, 'SIGKILL')
  }
  api.close()
  api.closeAllConnections()
  await rm(home, { force: true, recursive: true })
}

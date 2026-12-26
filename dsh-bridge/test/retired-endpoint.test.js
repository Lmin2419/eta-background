import { test } from 'node:test'
import assert from 'node:assert/strict'
import { once } from 'node:events'
import { createServer } from 'node:net'
import { request } from 'node:http'
import { startServer } from '../lib/server.js'

const TOKEN = 'test-token-0123456789'
const path = '/v1/hdc'
const quiet = { info() {}, warn() {}, error() {} }

async function setup(t) {
  const bridge = { attach() { assert.fail('unknown endpoint opened a session') } }
  const handle = await startServer({ bridge, token: TOKEN, host: '127.0.0.1', port: 0, logger: quiet })
  t.after(() => handle.close())
  return (target, token = TOKEN, endpoint = path) => new Promise((resolve, reject) => {
    const query = target === null ? '' : '?to=' + encodeURIComponent(target)
    const req = request({
      host: '127.0.0.1', port: handle.port, path: endpoint + query, agent: false,
      headers: {
        Connection: 'Upgrade', Upgrade: 'websocket', 'Sec-WebSocket-Version': 13,
        'Sec-WebSocket-Key': Buffer.alloc(16).toString('base64'),
        ...(token ? { Authorization: 'Bearer ' + token } : {}),
      },
    })
    req.on('response', res => {
      const bytes = []
      res.on('data', data => bytes.push(data))
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, body: Buffer.concat(bytes) }))
    })
    req.on('upgrade', (_, socket) => { socket.destroy(); reject(new Error('upgrade must fail')) })
    req.on('error', reject)
    req.setTimeout(2000, () => req.destroy(new Error('upgrade timed out')))
    req.end()
  })
}

test('addresses inside and outside the LAN are indistinguishable from an unknown path', async t => {
  const dial = await setup(t)
  const unknown = await dial(null, TOKEN, '/v1/unknown')
  assert.equal(unknown.status, 404)
  for (const target of ['192.168.1.5:43210', '10.0.0.7', '172.31.2.3:5555', null, '', '127.0.0.1:43210',
    '8.8.8.8:43210', '172.32.0.1:5555', '169.254.1.1:5555', '192.168.1.5:80', '192.168.1.5:99999',
    '192.168.1.256:5555', '192.168.1.5:43210@evil', 'phone.local:43210', '::1']) {
    assert.deepEqual(await dial(target), unknown, String(target))
  }
})

test('no upstream socket is opened for binary exchange, even when a target is listening', async t => {
  const connections = []
  const server = createServer(socket => { connections.push(socket); socket.destroy() }).listen(0, '127.0.0.1')
  await once(server, 'listening')
  t.after(() => server.close())
  const dial = await setup(t)
  const response = await dial('127.0.0.1:' + server.address().port)
  assert.equal(response.status, 404)
  assert.equal(response.body.length, 0)
  assert.equal(connections.length, 0)
})

test('ordinary HTTP cannot be used to send binary or text data either', async t => {
  const handle = await startServer({ bridge: {}, token: TOKEN, host: '127.0.0.1', port: 0, logger: quiet })
  t.after(() => handle.close())
  for (const body of [undefined, 'GET / HTTP/1.1\r\n', Buffer.from('HW\0\0hello')]) {
    const response = await fetch('http://127.0.0.1:' + handle.port + path, {
      method: body ? 'POST' : 'GET', headers: { Authorization: 'Bearer ' + TOKEN }, body,
    })
    assert.equal(response.status, 404)
    assert.equal(await response.text(), 'not found')
  }
})

test('the retired path reveals no token status and cannot occupy a slot, while sessions require authorization', async t => {
  const dial = await setup(t)
  for (const token of ['', 'wrong', TOKEN]) {
    assert.equal((await dial('127.0.0.1:43210', token)).status, 404)
  }
  const responses = await Promise.all(Array.from({ length: 6 }, () => dial('127.0.0.1:43210')))
  assert.deepEqual(responses.map(r => r.status), Array(6).fill(404))
  assert.equal((await dial(null, 'wrong', '/v1/ws')).status, 401)
})

test('omitting the port cannot start discovery or return a port', async t => {
  const dial = await setup(t)
  const response = await dial('127.0.0.1')
  assert.equal(response.status, 404)
  assert.equal(response.headers['x-hdc-port'], undefined)
  assert.equal(response.headers.upgrade, undefined)
})
